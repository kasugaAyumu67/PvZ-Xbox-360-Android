package com.pvz.hd

import android.content.Context
import java.io.File

/** Where the app keeps its files. The game reads REX_APP_FOLDER (set by GameActivity); see PvzApp in pvz_app.h. */
object PvzPaths {
    /** Intent extra: path of the copied package the game should import. */
    const val EXTRA_PACKAGE = "com.pvz.hd.package"

    /** App root: game (assets/), saves and settings (user/), caches (cache/). */
    fun appRoot(context: Context): File = File(context.filesDir, "pvz")

    /** The game folder: default.xex and main.pak, en.pak after the import. */
    fun gameDir(context: Context): File = File(appRoot(context), "assets")

    /** Where the launcher copies the package the player picked. */
    fun importDir(context: Context): File = File(appRoot(context), "import")

    fun isInstalled(context: Context): Boolean = File(gameDir(context), "default.xex").isFile
}
