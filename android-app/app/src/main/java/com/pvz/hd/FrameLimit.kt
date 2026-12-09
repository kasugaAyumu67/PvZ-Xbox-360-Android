package com.pvz.hd

import android.content.Context
import android.os.Build
import android.view.WindowManager

/**
 * The frame limit the game runs at (pvz_frame_limit). The game draws at most 100 frames a second (its simulation
 * steps are 10 ms), so 100 is the highest value that changes anything.
 *
 * On Android the game has no DXGI, so the display's own vertical blank cannot pace it: the pacing is always this
 * timer (startup_video.cpp, FrameClock). "Sincronización vertical" therefore means something different here: it asks
 * for the display's refresh rate, capped at 100, and the slider is disabled while it is on. Without it, the slider's
 * value is the limit. Passed to the game as --pvz_frame_limit by GameActivity.
 */
object FrameLimit {
    val OPTIONS = intArrayOf(60, 75, 90, 100)
    private const val PREFS = "pvz"
    private const val KEY = "frame_limit"
    private const val MAX = 100

    /** The value chosen with the slider (60 by default). */
    fun get(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY, OPTIONS[0])

    fun set(context: Context, fps: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY, fps).apply()
    }

    /** The limit the game gets: the display's refresh rate (60..100) with VSync on, the slider's value otherwise. */
    fun effective(context: Context): Int =
        if (GameOptions.vsyncOn(context)) displayRefresh(context).coerceIn(OPTIONS[0], MAX) else get(context)

    /** The refresh rate of the display the activity is on, rounded to whole hertz (60 when unknown). */
    fun displayRefresh(context: Context): Int {
        val hz: Float? = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                context.display?.refreshRate
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(WindowManager::class.java)?.defaultDisplay?.refreshRate
            }
        }.getOrNull()
        return Math.round(hz ?: 60f).takeIf { it >= 30 } ?: 60
    }
}
