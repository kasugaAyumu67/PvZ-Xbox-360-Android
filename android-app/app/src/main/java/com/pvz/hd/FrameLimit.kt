package com.pvz.hd

import android.content.Context

/**
 * The frame limit the game runs at without VSync (pvz_frame_limit). The game draws at most 100 frames a second
 * (its simulation steps are 10 ms), so 100 is the highest value that changes anything. Higher limits draw the same
 * frames again. Passed to the game as --pvz_frame_limit.
 */
object FrameLimit {
    val OPTIONS = intArrayOf(60, 75, 90, 100)
    private const val PREFS = "pvz"
    private const val KEY = "frame_limit"

    fun get(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY, OPTIONS[0])

    fun set(context: Context, fps: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY, fps).apply()
    }
}
