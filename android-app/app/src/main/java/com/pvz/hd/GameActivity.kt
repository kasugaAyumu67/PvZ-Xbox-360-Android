package com.pvz.hd

import android.content.pm.ActivityInfo
import android.os.Build
import android.os.Bundle
import android.system.ErrnoException
import android.system.Os
import android.util.Log
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.FrameLayout
import org.libsdl.app.SDLActivity

/**
 * The game runs in SDLActivity: SDL creates the window and the Vulkan surface, and the game (libmain.so, which
 * holds SDL_main) runs inside it. This activity passes the folders to the game, keeps the screen on and adds the
 * touch buttons over SDL's view.
 */
class GameActivity : SDLActivity() {
    private val tag = "PvZ"

    override fun onCreate(savedInstanceState: Bundle?) {
        val appRoot = PvzPaths.appRoot(this).apply { mkdirs() }
        try {
            // The game reads its folders from here (pvz_app.h, OnConfigurePaths).
            Os.setenv("REX_APP_FOLDER", appRoot.absolutePath, true)
            // App processes have no HOME; the SDK looks for its data folder there.
            Os.setenv("HOME", filesDir.absolutePath, false)
            // SDL's event wait pushes a poll sentinel on every pass, which keeps one core busy (measured in the
            // Earthworm Jim and Rayman Origins ports).
            Os.setenv("SDL_POLL_SENTINEL", "0", true)
            // The package the launcher copied, for the in-game importer (ChooseGamePackageFile).
            intent.getStringExtra(PvzPaths.EXTRA_PACKAGE)?.let { Os.setenv("PVZ_PACKAGE_PATH", it, true) }
        } catch (e: ErrnoException) {
            Log.w(tag, "environment for the game not set", e)
        }
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        super.onCreate(savedInstanceState)
        hideSystemBars()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        addContentView(
            TouchOverlay(this),
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
    }

    // SDLActivity shows the system bars again when the window changes state: hide them every time.
    override fun onResume() {
        super.onResume()
        hideSystemBars()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    /** Libraries in load order: the C++ runtime, SDL3, the ReXGlue runtime, then the game (SDL_main). */
    override fun getLibraries(): Array<String> = arrayOf("c++_shared", "SDL3", "rexruntime", "main")

    /** The game is 16:9 (1280x720): the bars on tall or wide screens are where the buttons can sit. */
    override fun getArguments(): Array<String> = arrayOf("--present_letterbox=true")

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
}
