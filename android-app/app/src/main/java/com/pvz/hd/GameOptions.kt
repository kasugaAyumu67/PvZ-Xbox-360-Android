package com.pvz.hd

import android.content.Context

/**
 * The launcher's settings, as the game takes them. Each choice is passed to the game as a command-line argument
 * (GameActivity.getArguments). A choice the player has not touched is not passed, so the game's own value applies,
 * including one the player changed inside the game. "Restablecer" clears the options; the cheats have their own
 * screen (CheatsActivity) and are cleared there.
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

    // The PC build's "PC Settings" rows (game_settings.cpp).
    val mouseMode = Choice(
        "pvz_cursor_mode", "Modo de ratón", listOf("pc", "console"), listOf("PC", "Consola"), "pc",
    )
    val pauseOnFocus = Choice(
        "pvz_pause_on_focus_loss", "Pausar al salir del juego", listOf("true", "false"), listOf("Sí", "No"), "true",
    )
    val skipIntro = Choice(
        "pvz_skip_intro", "Saltar la intro", listOf("false", "true"), listOf("No", "Sí"), "false",
    )
    val language = Choice(
        "pvz_language", "Idioma del juego", listOf("en", "de", "es", "fr", "it", "jp"),
        listOf("English", "Deutsch", "Español", "Français", "Italiano", "日本語"), "en", restart = true,
    )

    // Rendimiento: what the device spends on the picture and the sound. Each one applies at the next start.
    // On Android this is not a game cvar (the game has no DXGI sync): it sets the frame limit to the display's refresh
    // rate and disables the slider (FrameLimit.effective). Off by default, so the phone keeps the slider's 60 FPS.
    val vsync = Choice(
        "pvz_vsync", "Sincronización vertical (ritmo de la pantalla)", listOf("true", "false"),
        listOf("Activada", "Desactivada"), "false",
    )
    val renderScale = Choice(
        "pvz_render_scale", "Resolución de render", listOf("1", "2", "3", "4", "auto"),
        listOf("1x (720p)", "2x", "3x", "4x", "Automática"), "1", restart = true,
    )
    val audioDriver = Choice(
        "pvz_android_aaudio", "Driver de audio", listOf("true", "false"),
        listOf("AAudio directo (recomendado)", "SDL (respaldo)"), "true", restart = true,
    )
    val audioLowLatency = Choice(
        "pvz_audio_android_low_latency", "Audio de baja latencia", listOf("false", "true"), listOf("No", "Sí"), "false",
        restart = true,
    )

    // The hidden page of mini-games (ChallengeScreen page 2, the PC's "limbo"). The limbo cheat sets the same choice.
    val bonusGames = Choice(
        "pvz_test_bonus_unlocked", "Bonus Games (página limbo)", listOf("false", "true"), listOf("No", "Sí"), "false",
    )

    // Trucos. Each one is a cheat of its own; "Sí" starts it in the game. See CheatsActivity.
    private fun cheat(key: String, title: String) = Choice(key, title, listOf("false", "true"), listOf("No", "Sí"), "false")

    val cheatMustache = cheat("pvz_cheat_mustache", "mustache")
    val cheatTrickedOut = cheat("pvz_cheat_trickedout", "trickedout")
    val cheatFuture = cheat("pvz_cheat_future", "future")
    val cheatPinata = cheat("pvz_cheat_pinata", "pinata")
    val cheatDance = cheat("pvz_cheat_dance", "dance")
    val cheatDaisies = cheat("pvz_cheat_daisies", "daisies")
    val cheatSukhbir = cheat("pvz_cheat_sukhbir", "sukhbir")
    val cheatTreeHigh = cheat("pvz_cheat_tree_high", "Árbol muy alto")
    val cheatInfiniteSuns = cheat("pvz_cheat_infinite_suns", "Soles infinitos")
    val cheatInfiniteMoney = cheat("pvz_cheat_infinite_money", "Dinero infinito")
    val cheatUnlockMinigames = cheat("pvz_cheat_unlock_minigames", "Minijuegos desbloqueados")
    val cheatUnlockAchievements = cheat("pvz_cheat_unlock_achievements", "Logros desbloqueados")

    val gameChoices = listOf(mouseMode, pauseOnFocus, skipIntro, language)
    val performanceChoices = listOf(vsync, renderScale, audioDriver, audioLowLatency)
    val extraChoices = listOf(bonusGames)
    val originalCheats = listOf(
        cheatMustache, cheatTrickedOut, cheatFuture, cheatPinata, cheatDance, cheatDaisies, cheatSukhbir,
    )
    val newCheats = listOf(cheatTreeHigh, cheatInfiniteSuns, cheatInfiniteMoney, cheatUnlockMinigames, cheatUnlockAchievements)

    private val optionChoices = gameChoices + performanceChoices + extraChoices
    private val allChoices = optionChoices + originalCheats + newCheats

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** The value the player chose, or null when the choice is left to the game. */
    fun stored(context: Context, choice: Choice): String? = prefs(context).getString(PREFIX + choice.key, null)

    /** Stores [value], or with null leaves the choice to the game. */
    fun set(context: Context, choice: Choice, value: String?) {
        val editor = prefs(context).edit()
        if (value == null) editor.remove(PREFIX + choice.key) else editor.putString(PREFIX + choice.key, value)
        editor.apply()
    }

    // The display choice is not a game cvar: GameActivity turns it into --present_letterbox and --present_edge_fill.
    const val DISPLAY_LETTERBOX = "letterbox"
    const val DISPLAY_UNSTRETCHED = "unstretched"
    const val DISPLAY_STRETCH = "stretch"

    /** The modes in the order the Opciones button cycles them. */
    val displayModes = listOf(DISPLAY_LETTERBOX, DISPLAY_UNSTRETCHED, DISPLAY_STRETCH)

    /**
     * [DISPLAY_LETTERBOX] (16:9 with black bars, the default), [DISPLAY_UNSTRETCHED] (16:9 undistorted, the bars filled
     * with the picture's edge) or [DISPLAY_STRETCH] (the frame fills the screen). An unknown stored value counts as the
     * default, so a damaged preference can never break the game start.
     */
    fun displayMode(context: Context): String =
        prefs(context).getString(PREFIX + "display", DISPLAY_LETTERBOX)?.takeIf { it in displayModes } ?: DISPLAY_LETTERBOX

    fun setDisplayMode(context: Context, mode: String) {
        prefs(context).edit().putString(PREFIX + "display", mode).apply()
    }

    // Saltar a un nivel (prueba). The level is stored until the next start of the game, which consumes it. It sets the
    // Adventure progress only (pvz_test_start=progress=N): the menu then starts Adventure as a normal game, with the
    // game's own level start, and the level is not forced. A later start does not repeat it.
    private const val JUMP = PREFIX + "jump_level"

    /** The Adventure level (1..50) the player chose to open at the next start, or null. */
    fun jumpLevel(context: Context): Int? = prefs(context).getInt(JUMP, 0).takeIf { it in 1..50 }

    /** Stores the level to open at the next start, or with null cancels it. */
    fun setJumpLevel(context: Context, level: Int?) {
        val editor = prefs(context).edit()
        if (level == null) editor.remove(JUMP) else editor.putInt(JUMP, level)
        editor.apply()
    }

    /** The game argument for the pending jump, consumed so that it applies to this one start only. */
    fun takeJumpLevelArgument(context: Context): String? {
        val level = jumpLevel(context) ?: return null
        setJumpLevel(context, null)
        return "--pvz_test_start=progress=$level"
    }

    /** Clears the options of the Opciones screen (not the cheats). */
    fun resetAll(context: Context) {
        val editor = prefs(context).edit()
        optionChoices.forEach { editor.remove(PREFIX + it.key) }
        editor.remove(PREFIX + "display")
        editor.apply()
    }

    /** Clears every cheat. They take effect at the next start of the game. */
    fun resetCheats(context: Context) {
        val editor = prefs(context).edit()
        (originalCheats + newCheats).forEach { editor.remove(PREFIX + it.key) }
        editor.apply()
    }

    /** True when the player turned VSync (the display's refresh as the frame limit) on. */
    fun vsyncOn(context: Context): Boolean = (stored(context, vsync) ?: vsync.defaultValue) == "true"

    /**
     * The command-line arguments for every choice the player has made, options and cheats alike. VSync is left out: it
     * is not a game cvar on Android, its effect is the frame limit (FrameLimit.effective).
     */
    fun arguments(context: Context): List<String> =
        allChoices.filter { it !== vsync }.mapNotNull { choice -> stored(context, choice)?.let { "--${choice.key}=$it" } }
}
