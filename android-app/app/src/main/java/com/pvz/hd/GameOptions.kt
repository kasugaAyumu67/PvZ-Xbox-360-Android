package com.pvz.hd

import android.content.Context

/**
 * The PC build's options, as the launcher offers them. Each choice is passed to the game as a command-line argument
 * (GameActivity.getArguments), the same way as the frame limit. A choice the player has not touched is not passed, so
 * the game's own value applies, including one the player changed inside the game. "Restablecer" clears them all.
 */
object GameOptions {
    private const val PREFS = "pvz"
    private const val PREFIX = "opt_"

    /** One option: the game's cvar, its values in order, and the label shown for each value. */
    class Choice(
        val key: String,
        val title: String,
        val values: List<String>,
        val labels: List<String>,
        val defaultValue: String,
        val restart: Boolean = false,
    ) {
        /** Position of [value] in [values]; an unknown or missing value counts as the default. */
        fun index(value: String?): Int = values.indexOf(value ?: defaultValue).coerceAtLeast(0)
    }

    // The PC build's "PC Settings" rows (game_settings.cpp), in the same order.
    val mouseMode = Choice(
        "pvz_cursor_mode", "Modo de ratón", listOf("pc", "console"), listOf("PC", "Consola"), "pc",
    )
    val vsync = Choice(
        "pvz_vsync", "Sincronización vertical", listOf("true", "false"), listOf("Activada", "Desactivada"), "true",
    )
    val pauseOnFocus = Choice(
        "pvz_pause_on_focus_loss", "Pausar al salir del juego", listOf("true", "false"), listOf("Sí", "No"), "true",
    )
    val skipIntro = Choice(
        "pvz_skip_intro", "Saltar la intro", listOf("false", "true"), listOf("No", "Sí"), "false",
    )
    val renderScale = Choice(
        "pvz_render_scale", "Resolución de render", listOf("1", "2", "3", "4", "auto"),
        listOf("1x (720p)", "2x", "3x", "4x", "Automática"), "1", restart = true,
    )
    val language = Choice(
        "pvz_language", "Idioma del juego", listOf("en", "de", "es", "fr", "it", "jp"),
        listOf("English", "Deutsch", "Español", "Français", "Italiano", "日本語"), "en", restart = true,
    )

    // The PC build's extras: the hidden page of mini-games (ChallengeScreen page 2, the PC's "limbo").
    val bonusGames = Choice(
        "pvz_test_bonus_unlocked", "Bonus Games (página limbo)", listOf("false", "true"), listOf("No", "Sí"), "false",
    )

    val gameChoices = listOf(mouseMode, vsync, pauseOnFocus, skipIntro, renderScale, language)
    val extraChoices = listOf(bonusGames)
    private val allChoices = gameChoices + extraChoices

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** The value the player chose, or null when the choice is left to the game. */
    fun stored(context: Context, choice: Choice): String? = prefs(context).getString(PREFIX + choice.key, null)

    /** Stores [value], or with null leaves the choice to the game. */
    fun set(context: Context, choice: Choice, value: String?) {
        val editor = prefs(context).edit()
        if (value == null) editor.remove(PREFIX + choice.key) else editor.putString(PREFIX + choice.key, value)
        editor.apply()
    }

    // The display choice is not a game cvar: GameActivity turns it into --present_letterbox.
    const val DISPLAY_LETTERBOX = "letterbox"
    const val DISPLAY_STRETCH = "stretch"

    /** [DISPLAY_LETTERBOX] (16:9 with borders, the default) or [DISPLAY_STRETCH] (the frame fills the screen). */
    fun displayMode(context: Context): String =
        prefs(context).getString(PREFIX + "display", DISPLAY_LETTERBOX) ?: DISPLAY_LETTERBOX

    fun setDisplayMode(context: Context, mode: String) {
        prefs(context).edit().putString(PREFIX + "display", mode).apply()
    }

    fun resetAll(context: Context) {
        val editor = prefs(context).edit()
        allChoices.forEach { editor.remove(PREFIX + it.key) }
        editor.remove(PREFIX + "display")
        editor.apply()
    }

    /** The command-line arguments for every choice the player has made. */
    fun arguments(context: Context): List<String> =
        allChoices.mapNotNull { choice -> stored(context, choice)?.let { "--${choice.key}=$it" } }
}
