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

    /** The pointer is at (x, y) in window pixels. */
    fun mouseMove(x: Float, y: Float) {
        if (loaded) mouseMoveNative(x, y)
    }

    /** A mouse button (SDL numbers: left = 1, right = 3) pressed or released at (x, y) in window pixels. */
    fun mouseButton(button: Int, down: Boolean, x: Float, y: Float) {
        if (loaded) mouseButtonNative(button, down, x, y)
    }

    /** Presses or releases a key by SDL scancode (X = 27, Escape = 41). */
    fun key(scancode: Int, down: Boolean) {
        if (loaded) keyNative(scancode, down)
    }

    /** The virtual controller's buttons as XInput bits (0x1000 is A, 0x2000 B, 0x4000 X, 0x8000 Y, 0x0100 LB, 0x0200 RB, 0x0010 Start, 0x0001-0x0008 the cruceta). */
    fun pad(buttons: Int) {
        if (loaded) padNative(buttons)
    }

    /** The virtual pad's left stick, -32767..32767 on each axis (0, 0 is centred). */
    fun padAxis(x: Int, y: Int) {
        if (loaded) padAxisNative(x, y)
    }

    @JvmStatic private external fun mouseMoveNative(x: Float, y: Float)
    @JvmStatic private external fun mouseButtonNative(button: Int, down: Boolean, x: Float, y: Float)
    @JvmStatic private external fun keyNative(scancode: Int, down: Boolean)
    @JvmStatic private external fun padNative(buttons: Int)
    @JvmStatic private external fun padAxisNative(x: Int, y: Int)
}
