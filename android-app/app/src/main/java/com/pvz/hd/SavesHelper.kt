package com.pvz.hd

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import java.io.File
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Saves (the game's user folder, appRoot/user) as one zip. Export writes it to Downloads/PvZ_Saves, import reads a zip
 * the player picked and restores every file in it. The settings file (pvz.toml) and the logs are part of the user
 * folder too, so an import also brings back the game's settings from that device.
 */
object SavesHelper {
    const val FOLDER = "PvZ_Saves"

    fun userDir(context: Context): File = File(PvzPaths.appRoot(context), "user")

    /** Writes the save zip to Downloads/PvZ_Saves. Returns the file name, or null when there is nothing to export. */
    fun exportToDownloads(context: Context): String? {
        val source = userDir(context)
        val files = source.walkTopDown().filter { it.isFile }.toList()
        if (files.isEmpty()) return null
        val name = "pvz-saves-" + java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US)
            .format(java.util.Date()) + ".zip"
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, "application/zip")
            put(MediaStore.Downloads.RELATIVE_PATH, "Download/$FOLDER")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
        val written = runCatching {
            resolver.openOutputStream(uri)!!.use { output -> writeZip(source, files, output) }
            true
        }.getOrDefault(false)
        if (!written) {
            resolver.delete(uri, null, null)
            return null
        }
        resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
        return name
    }

    private fun writeZip(root: File, files: List<File>, output: OutputStream) {
        ZipOutputStream(output).use { zip ->
            for (file in files) {
                zip.putNextEntry(ZipEntry(file.relativeTo(root).invariantSeparatorsPath))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    /** The folder that holds the profile (584109FF), as the game writes it: user/584109FF/profile/User/<id>. */
    private const val PROFILE_FOLDER = "584109FF"

    /**
     * The folder that holds the profile, searched down to three levels: a zip made from the user folder has the profile
     * at the top, a zip that nests the user folder (for example runtime-data/level-1-10/user from the PC packages) has it
     * deeper. Returns null when the zip has no profile, so an unrelated zip can never replace the saves.
     */
    private fun profileRoot(staging: File, depth: Int = 0): File? {
        if (File(staging, PROFILE_FOLDER).isDirectory) return staging
        if (depth >= 3) return null
        val children = staging.listFiles { file -> file.isDirectory } ?: return null
        for (child in children.sortedBy { it.name }) {
            profileRoot(child, depth + 1)?.let { return it }
        }
        return null
    }

    /**
     * Restores a save zip as the whole user folder. Nothing is merged with what the device has: the zip is extracted
     * next to the user folder and then swapped in with one rename. A game save left on the device by another run
     * (a game_N.dat the zip does not have) would otherwise survive the import and show up in the wrong level. The
     * previous folder is kept as user-before-import, and it comes back if the swap fails, so the device never ends
     * with half of each. Entries that would leave the folder are skipped. Returns the number of files restored, or -1
     * when the file is not a zip with entries, and -2 when it is a zip without a profile.
     */
    fun importFrom(context: Context, uri: Uri): Int {
        // The game keeps its profile in memory and writes it back; importing over a running game is refused by the caller.
        if (GameSession.running) return -3
        val root = userDir(context)
        val parent = root.parentFile ?: return -1
        parent.mkdirs()
        val staging = File(parent, "user-import")
        val backup = File(parent, "user-before-import")
        staging.deleteRecursively()
        staging.mkdirs()
        val canonicalStaging = staging.canonicalPath + File.separator
        var restored = 0
        var entries = 0
        val read = runCatching {
            context.contentResolver.openInputStream(uri)!!.use { input ->
                ZipInputStream(input).use { zip ->
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        entries++
                        if (entry.isDirectory) continue
                        val target = File(staging, entry.name).canonicalFile
                        if (!target.path.startsWith(canonicalStaging)) continue
                        target.parentFile?.mkdirs()
                        target.outputStream().use { zip.copyTo(it) }
                        restored++
                    }
                }
            }
        }.isSuccess
        if (!read || entries == 0) {
            staging.deleteRecursively()
            return -1
        }
        // A zip without a profile is not a save file: refuse it before anything on the device is touched.
        val source = profileRoot(staging)
        if (source == null) {
            staging.deleteRecursively()
            return -2
        }
        val installed = runCatching {
            backup.deleteRecursively()
            if (root.exists() && !root.renameTo(backup)) error("cannot move the current saves aside")
            if (!source.renameTo(root)) error("cannot install the imported saves")
            true
        }.getOrDefault(false)
        if (!installed) {
            // Put the device's previous saves back before reporting the failure.
            runCatching { if (!root.exists() && backup.exists()) backup.renameTo(root) }
            staging.deleteRecursively()
            return -1
        }
        staging.deleteRecursively()
        return restored
    }

    /** True where MediaStore writes to Downloads without a storage permission (Android 10 and later). */
    fun supported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
}
