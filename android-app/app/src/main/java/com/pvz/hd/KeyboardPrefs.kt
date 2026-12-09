package com.pvz.hd

import android.content.Context
import android.view.KeyEvent

/**
 * The keyboard keys of the PC build (PC Settings → Keyboard, key_bindings.cpp): the shovel, the twelve packets' keys
 * (1 to 0) and the screenshot key. A physical keyboard, or a Bluetooth one, sends them. The game takes each as a name
 * (its defaults are "X", "1" ... "0" and "F12"), passed as --<cvar>=<name>.
 *
 * Only letters, digits and F1 to F12 can be chosen: those names are the ones the game's defaults use. A key that another
 * action already has takes this action's old key, so no two actions share one key (as the gamepad remap does).
 */
object KeyboardPrefs {
    private const val PREFS = "pvz"
    private const val PREFIX = "key_"

    /** One of the game's keys: its cvar, the label shown and the game's default name. */
    class Key(val cvar: String, val label: String, val default: String)

    val keys: List<Key> = listOf(
        Key("pvz_key_shovel", "Pala", "X"),
        Key("pvz_key_screenshot", "Captura de pantalla", "F12"),
    ) + (1..10).map { n -> Key("pvz_key_seed$n", "Semilla $n", if (n == 10) "0" else "$n") }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** The name the game uses for this key: the stored one, or the default. */
    fun name(context: Context, key: Key): String = prefs(context).getString(PREFIX + key.cvar, key.default) ?: key.default

    /** Makes [name] the key for [key]; a key that had [name] takes the old key of [key]. */
    fun set(context: Context, key: Key, name: String) {
        val old = name(context, key)
        val other = keys.firstOrNull { it != key && name(context, it) == name }
        val editor = prefs(context).edit().putString(PREFIX + key.cvar, name)
        if (other != null) editor.putString(PREFIX + other.cvar, old)
        editor.apply()
    }

    /** Back to the game's keys. */
    fun reset(context: Context) {
        val editor = prefs(context).edit()
        keys.forEach { editor.remove(PREFIX + it.cvar) }
        editor.apply()
    }

    /**
     * The game's name for a key the player pressed, or null when the game cannot bind it here. Letters (upper case),
     * digits and F1 to F12.
     */
    fun nameOf(keyCode: Int): String? {
        val name = KeyEvent.keyCodeToString(keyCode).removePrefix("KEYCODE_")
        return when {
            name.length == 1 && (name[0] in 'A'..'Z' || name[0] in '0'..'9') -> name
            Regex("F([1-9]|1[0-2])").matches(name) -> name
            else -> null
        }
    }

    /** --<cvar>=<name> for every key the player changed. The others stay on the game's defaults. */
    fun arguments(context: Context): List<String> = keys.mapNotNull { key ->
        prefs(context).getString(PREFIX + key.cvar, null)?.let { "--${key.cvar}=$it" }
    }
}
