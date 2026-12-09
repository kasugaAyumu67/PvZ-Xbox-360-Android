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

    /**
     * Restores a save zip into the user folder. Entries that would leave the folder are skipped. Returns the number of
     * files restored, or -1 when the file is not a zip.
     */
    fun importFrom(context: Context, uri: Uri): Int {
        val root = userDir(context).apply { mkdirs() }
        val canonicalRoot = root.canonicalPath + File.separator
        var restored = 0
        var entries = 0
        val opened = runCatching {
            context.contentResolver.openInputStream(uri)!!.use { input ->
                ZipInputStream(input).use { zip ->
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        entries++
                        if (entry.isDirectory) continue
                        val target = File(root, entry.name).canonicalFile
                        if (!target.path.startsWith(canonicalRoot)) continue
                        target.parentFile?.mkdirs()
                        target.outputStream().use { zip.copyTo(it) }
                        restored++
                    }
                }
            }
        }
        // Not a zip (or a broken one) has no entries: that is a failed import, not an empty save file.
        return if (opened.isSuccess && entries > 0) restored else -1
    }

    /** True where MediaStore writes to Downloads without a storage permission (Android 10 and later). */
    fun supported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
}
