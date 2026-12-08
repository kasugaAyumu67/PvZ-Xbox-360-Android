package com.pvz.hd

import android.util.Log

/**
 * Calls into libmain.so (native-android/android_input_pvz.cpp). The library also holds the game, which SDLActivity
 * starts; loading it here does not start anything.
 */
object NativeBridge {
    private const val TAG = "PvZ"

    private val loaded: Boolean by lazy {
        runCatching { System.loadLibrary("main") }
            .onFailure { Log.e(TAG, "libmain.so not loaded", it) }
            .isSuccess
    }

    /** Presses or releases a mouse button at the pointer's last position. Buttons are SDL numbers (right = 3). */
    fun mouseButton(button: Int, down: Boolean) {
        if (loaded) mouseButtonNative(button, down)
    }

    /** Presses or releases a key by SDL scancode (X = 27, Escape = 41). */
    fun key(scancode: Int, down: Boolean) {
        if (loaded) keyNative(scancode, down)
    }

    @JvmStatic private external fun mouseButtonNative(button: Int, down: Boolean)
    @JvmStatic private external fun keyNative(scancode: Int, down: Boolean)
}
