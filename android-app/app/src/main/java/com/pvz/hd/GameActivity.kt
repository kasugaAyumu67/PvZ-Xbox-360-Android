package com.pvz.hd

import android.content.pm.ActivityInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.system.ErrnoException
import android.system.Os
import android.util.Log
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.FrameLayout
import org.libsdl.app.SDLActivity

/**
 * The game runs in SDLActivity: SDL creates the window and the Vulkan surface, and the game (libmain.so, which
 * holds SDL_main) runs inside it. This activity passes the folders to the game, keeps the screen on, adds the touch
 * controls the player chose over SDL's view (the mouse layer, or the touch buttons), remaps the Bluetooth buttons
 * and writes the performance log when the launcher asked for it.
 */
class GameActivity : SDLActivity() {
    private val tag = "PvZ"
    private val main = Handler(Looper.getMainLooper())
    private var perfOn = false
    private var perfLogger: PerfLogger? = null

    // SDL creates its window after this activity starts and can show the status and navigation bars again
    // (the screen showed them on a Mali phone). Hiding them is therefore repeated: at once, on focus, and once
    // a second while the game is in front.
    private val hideBars = object : Runnable {
        override fun run() {
            hideSystemBars()
            main.postDelayed(this, HIDE_EVERY_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Read before super.onCreate: SDLActivity asks for the game's arguments inside it.
        perfOn = PerfLogger.enabled(this)
        val appRoot = PvzPaths.appRoot(this).apply { mkdirs() }
        try {
            // The game reads its folders from here (pvz_app.h, OnConfigurePaths).
            Os.setenv("REX_APP_FOLDER", appRoot.absolutePath, true)
            // App processes have no HOME; the SDK looks for its data folder there.
            Os.setenv("HOME", filesDir.absolutePath, false)
            // SDL's event wait pushes a poll sentinel on every pass, which keeps one core busy (measured in the
            // Earthworm Jim and Rayman Origins ports).
            Os.setenv("SDL_POLL_SENTINEL", "0", true)
            // SDL asks Android for its own orientation when it creates the window (SDLActivity.setOrientationBis). Our
            // window is resizable and with no hint SDL requests FULL_USER, which lets the phone turn to portrait and
            // overrides the manifest. This hint names the two landscape directions, so SDL requests landscape only.
            Os.setenv("SDL_ORIENTATIONS", "LandscapeLeft LandscapeRight", true)
            // The package the launcher copied, for the in-game importer (ChooseGamePackageFile).
            intent.getStringExtra(PvzPaths.EXTRA_PACKAGE)?.let { Os.setenv("PVZ_PACKAGE_PATH", it, true) }
        } catch (e: ErrnoException) {
            Log.w(tag, "environment for the game not set", e)
        }
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        // Lifecycle trace (logcat tag PvZ): saved state means Android recreated the activity after a stop.
        Log.i(tag, "lifecycle: onCreate saved=${savedInstanceState != null}")
        super.onCreate(savedInstanceState)
        hideSystemBars()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        // The controls the player chose in Controles del juego. Bluetooth only: no touch layer at all.
        when (ControlsPrefs.mode(this)) {
            ControlsPrefs.MODE_TOUCH -> addContentView(TouchOverlay(this), fullScreen())
            ControlsPrefs.MODE_BUTTONS -> addContentView(GamepadOverlay(this, editable = false), fullScreen())
        }

        if (perfOn) {
            perfLogger = PerfLogger(this, PerfLogger.newFile(this)).also { it.start() }
            Log.i(tag, "performance log on")
        }
    }

    override fun onStart() {
        Log.i(tag, "lifecycle: onStart")
        super.onStart()
    }

    override fun onStop() {
        Log.i(tag, "lifecycle: onStop finishing=$isFinishing")
        super.onStop()
    }

    override fun onResume() {
        Log.i(tag, "lifecycle: onResume")
        super.onResume()
        // SDL may request its own orientation again when the window comes back; keep the game in landscape.
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        hideSystemBars()
        main.removeCallbacks(hideBars)
        main.post(hideBars)
    }

    override fun onPause() {
        main.removeCallbacks(hideBars)
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            hideSystemBars()
            main.removeCallbacks(hideBars)
            main.post(hideBars)
        }
    }

    override fun onDestroy() {
        Log.i(tag, "lifecycle: onDestroy finishing=$isFinishing")
        main.removeCallbacks(hideBars)
        perfLogger?.stop()
        perfLogger = null
        super.onDestroy()
    }

    /** A Bluetooth button the player bound to another one reaches the game as that one (ControlsPrefs.translate). */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        super.dispatchKeyEvent(ControlsPrefs.translate(this, event))

    private fun fullScreen() =
        FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)

    /** Libraries in load order: the C++ runtime, SDL3, the ReXGlue runtime, then the game (SDL_main). */
    override fun getLibraries(): Array<String> = arrayOf("c++_shared", "SDL3", "rexruntime", "main")

    /**
     * --present_letterbox keeps the 16:9 frame undistorted. --pvz_frame_limit is the frame limit the player gets
     * (FrameLimit.effective: the slider, or the display's refresh with VSync). The options and the keyboard keys the
     * player set follow (GameOptions, KeyboardPrefs). With the performance log on, the game's frame-stall profiler, its
     * audio timing lines and its frame pacing report are switched on too.
     */
    override fun getArguments(): Array<String> {
        val mode = GameOptions.displayMode(this)
        val args = mutableListOf("--present_letterbox=${mode != GameOptions.DISPLAY_STRETCH}",
            "--pvz_frame_limit=${FrameLimit.effective(this)}")
        // The unstretched mode fills the bars with the picture's edge (SDK patch 0016, present_edge_fill).
        if (mode == GameOptions.DISPLAY_UNSTRETCHED) args += "--present_edge_fill=true"
        args += GameOptions.arguments(this)
        GameOptions.takeJumpLevelArgument(this)?.let { args += it }
        args += KeyboardPrefs.arguments(this)
        if (perfOn) args += listOf("--pvz_hitch_profile=true", "--pvz_audio_trace=true")
        return args.toTypedArray()
    }

    private fun hideSystemBars() {
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.apply {
                hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN)
        }
    }

    private companion object {
        const val HIDE_EVERY_MS = 1000L
    }
}
