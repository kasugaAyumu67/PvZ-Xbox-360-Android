package com.pvz.hd

import android.content.Context
import android.view.KeyEvent

/**
 * A button of the touch layout and of the Bluetooth remap. [xinput] is the bit the game reads (its pad state), and
 * [defaultKey] is the Android keycode a standard gamepad sends for it.
 */
enum class PadAction(val label: String, val defaultKey: Int, val xinput: Int) {
    A("A", KeyEvent.KEYCODE_BUTTON_A, 0x1000),
    B("B", KeyEvent.KEYCODE_BUTTON_B, 0x2000),
    X("X", KeyEvent.KEYCODE_BUTTON_X, 0x4000),
    Y("Y", KeyEvent.KEYCODE_BUTTON_Y, 0x8000),
    LB("LB", KeyEvent.KEYCODE_BUTTON_L1, 0x0100),
    RB("RB", KeyEvent.KEYCODE_BUTTON_R1, 0x0200),
    START("Start", KeyEvent.KEYCODE_BUTTON_START, 0x0010),
}

/**
 * The pieces of the touch layout, with their default place (fractions of the usable screen) and base size in dp.
 * MOVE is the cruceta or the joystick, depending on [ControlsPrefs.stick]. The names of the buttons are the
 * [PadAction] names, so a control maps to its action by name.
 */
enum class PadControl(val label: String, val baseDp: Int, val defaultX: Float, val defaultY: Float) {
    MOVE("", 132, 0.14f, 0.62f),
    Y("Y", 64, 0.89f, 0.28f),
    X("X", 64, 0.82f, 0.52f),
    B("B", 64, 0.95f, 0.52f),
    A("A", 64, 0.89f, 0.76f),
    LB("LB", 64, 0.08f, 0.12f),
    RB("RB", 64, 0.92f, 0.12f),
    START("Start", 56, 0.50f, 0.90f),
}

/**
 * The controls the player chose: how the game is played (touch as a mouse, touch buttons or a Bluetooth gamepad),
 * the cruceta or joystick, the place, size and opacity of each touch control, and which Bluetooth button does what.
 * Stored with the other launcher settings; the mode is read when the game starts.
 */
object ControlsPrefs {
    const val MODE_TOUCH = "touch"
    const val MODE_BUTTONS = "buttons"
    const val MODE_BLUETOOTH = "bluetooth"

    private const val PREFS = "pvz"

    /** Centre of a control (fractions of the usable area), its size (1 = the base size) and its opacity (0..1). */
    data class Layout(val x: Float, val y: Float, val scale: Float, val alpha: Float)

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun mode(context: Context): String = prefs(context).getString("ctrl_mode", MODE_TOUCH) ?: MODE_TOUCH

    fun setMode(context: Context, mode: String) {
        prefs(context).edit().putString("ctrl_mode", mode).apply()
    }

    /** True for the joystick, false for the cruceta. */
    fun stick(context: Context): Boolean = prefs(context).getBoolean("ctrl_stick", false)

    fun setStick(context: Context, joystick: Boolean) {
        prefs(context).edit().putBoolean("ctrl_stick", joystick).apply()
    }

    fun layout(context: Context, control: PadControl): Layout {
        val p = prefs(context)
        val k = control.name.lowercase()
        return Layout(
            x = p.getFloat("pad_${k}_x", control.defaultX),
            y = p.getFloat("pad_${k}_y", control.defaultY),
            scale = p.getFloat("pad_${k}_scale", 1f),
            alpha = p.getFloat("pad_${k}_alpha", 0.5f),
        )
    }

    fun setLayout(context: Context, control: PadControl, layout: Layout) {
        val k = control.name.lowercase()
        prefs(context).edit()
            .putFloat("pad_${k}_x", layout.x)
            .putFloat("pad_${k}_y", layout.y)
            .putFloat("pad_${k}_scale", layout.scale)
            .putFloat("pad_${k}_alpha", layout.alpha)
            .apply()
    }

    /** Back to the default place, size and opacity of every touch control. */
    fun resetLayout(context: Context) {
        val editor = prefs(context).edit()
        for (control in PadControl.values()) {
            val k = control.name.lowercase()
            listOf("x", "y", "scale", "alpha").forEach { editor.remove("pad_${k}_$it") }
        }
        editor.apply()
    }

    /** The Android keycode the player's Bluetooth button for [action] sends. */
    fun bound(context: Context, action: PadAction): Int = prefs(context).getInt("bind_${action.name}", action.defaultKey)

    /**
     * Makes [keyCode] the button for [action]. A button can drive one action only: if another action had [keyCode], it
     * takes the old button of [action], so the buttons stay a permutation and none does two things.
     */
    fun bind(context: Context, action: PadAction, keyCode: Int) {
        val old = bound(context, action)
        val other = PadAction.values().firstOrNull { it != action && bound(context, it) == keyCode }
        val editor = prefs(context).edit().putInt("bind_${action.name}", keyCode)
        if (other != null) editor.putInt("bind_${other.name}", old)
        editor.apply()
    }

    fun resetBindings(context: Context) {
        val editor = prefs(context).edit()
        PadAction.values().forEach { editor.remove("bind_${it.name}") }
        editor.apply()
    }

    /**
     * The key event the game should see. A Bluetooth button bound to an action arrives as that action's standard
     * button; any other key passes unchanged.
     */
    fun translate(context: Context, event: KeyEvent): KeyEvent {
        val physical = event.keyCode
        val action = PadAction.values().firstOrNull { bound(context, it) == physical } ?: return event
        if (action.defaultKey == physical) return event
        return KeyEvent(
            event.downTime, event.eventTime, event.action, action.defaultKey, event.repeatCount, event.metaState,
            event.deviceId, event.scanCode, event.flags, event.source,
        )
    }

    /** A short name for a gamepad keycode, as the player knows the button. */
    fun padButtonName(keyCode: Int): String = when (keyCode) {
        KeyEvent.KEYCODE_BUTTON_A -> "A"
        KeyEvent.KEYCODE_BUTTON_B -> "B"
        KeyEvent.KEYCODE_BUTTON_X -> "X"
        KeyEvent.KEYCODE_BUTTON_Y -> "Y"
        KeyEvent.KEYCODE_BUTTON_L1 -> "LB"
        KeyEvent.KEYCODE_BUTTON_R1 -> "RB"
        KeyEvent.KEYCODE_BUTTON_START -> "Start"
        KeyEvent.KEYCODE_BUTTON_SELECT -> "Select"
        KeyEvent.KEYCODE_BUTTON_MODE -> "Guía"
        KeyEvent.KEYCODE_BUTTON_THUMBL -> "Stick izq."
        KeyEvent.KEYCODE_BUTTON_THUMBR -> "Stick der."
        KeyEvent.KEYCODE_BUTTON_L2 -> "LT"
        KeyEvent.KEYCODE_BUTTON_R2 -> "RT"
        else -> KeyEvent.keyCodeToString(keyCode).removePrefix("KEYCODE_")
    }
}
