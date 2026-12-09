package com.pvz.hd

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Debug
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.provider.MediaStore
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Writes one line per second to logs/android-perf-<time>.log while the game runs:
 *  - CPU use of the whole app, in percent of one core, and the busiest threads by name (the game thread, the GPU
 *    thread and the audio thread show up under their names);
 *  - the clock of each CPU core, the battery temperature, the thermal state and the app's memory (PSS).
 *
 * Turn it on in the launcher ("Registrar rendimiento"). The game's own frame-stall profiler (pvz_hitch_profile)
 * is switched on with it, and writes into the same folder. The GPU itself is not readable from an app: the
 * frame-stall profiler and the thread list are the signs of a GPU wait (a render thread that is busy or idle).
 */
class PerfLogger(private val context: Context, private val file: File) {
    private val thread = HandlerThread("pvz-perf").apply { start() }
    private val handler = Handler(thread.looper)
    private val cores = Runtime.getRuntime().availableProcessors()
    private val startedAt = System.currentTimeMillis()
    private val startedUptime = android.os.SystemClock.uptimeMillis()
    private var lastUptime = 0L
    private var lastWake = 0L
    private var lastProcessTicks = -1L
    private val lastThreadTicks = HashMap<Int, Long>()
    private var running = false

    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            val started = android.os.SystemClock.uptimeMillis()
            // A gap between two wake-ups is measured on the wake-ups themselves, so a sample that fails still counts
            // as a sample period: the failure is then written to the log, not lost.
            if (lastWake != 0L && started - lastWake > STALL_MS) {
                val at = (started - startedUptime) / 1000.0
                runCatching {
                    file.appendText(String.format(Locale.US, "PARADA t=%.1fs duracion=%.1fs\n", at, (started - lastWake) / 1000.0))
                }
            }
            lastWake = started
            runCatching { sample() }.onFailure { error ->
                Log.w(TAG, "perf sample failed", error)
                runCatching {
                    file.appendText("ERROR t=${(System.currentTimeMillis() - startedAt) / 1000}s ${error.javaClass.simpleName}: ${error.message}\n")
                }
            }
            handler.postDelayed(this, INTERVAL_MS)
        }
    }

    fun start() {
        running = true
        runCatching { writeHeader() }.onFailure { Log.w(TAG, "perf header failed", it) }
        handler.post(tick)
    }

    fun stop() {
        running = false
        handler.removeCallbacksAndMessages(null)
        thread.quitSafely()
    }

    private fun writeHeader() {
        file.parentFile?.mkdirs()
        file.writeText(buildString {
            appendLine("# PvZ Android: registro de rendimiento (una línea por segundo)")
            appendLine("# fecha=${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(startedAt))}")
            appendLine("# dispositivo=${Build.MANUFACTURER} ${Build.MODEL} hardware=${Build.HARDWARE} android=${Build.VERSION.RELEASE}")
            appendLine("# nucleos=$cores")
            appendLine("# limite_fps=${FrameLimit.effective(context)} (pvz_frame_limit, vsync ${if (GameOptions.vsyncOn(context)) "on = refresco de la pantalla" else "off"}); audio: lineas \"PvZ audio 1 s\" en los logs del juego")
            appendLine("# cpu = % de un núcleo del proceso; top = hilos con más CPU en ese segundo (nombre y %)")
            appendLine("# therm = estado térmico (0 normal, 1 luz, 2 moderado, 3 severo, 4 crítico, 5 emergencia, 6 apagado)")
        })
    }

    private fun sample() {
        val now = android.os.SystemClock.uptimeMillis()
        val dtMs = (now - lastUptime).coerceAtLeast(1L)
        val firstSample = lastUptime == 0L
        lastUptime = now

        // Process CPU: utime + stime (clock ticks, 100 per second on Android).
        val processTicks = parseTicks(File("/proc/self/stat").readText()) ?: 0L
        val processPct = if (lastProcessTicks >= 0) percent(processTicks - lastProcessTicks, dtMs) else 0.0
        lastProcessTicks = processTicks

        // Busiest threads, by name.
        val threadRows = File("/proc/self/task").listFiles().orEmpty().mapNotNull { dir ->
            val tid = dir.name.toIntOrNull() ?: return@mapNotNull null
            val ticks = parseTicks(runCatching { File(dir, "stat").readText() }.getOrDefault("")) ?: return@mapNotNull null
            val previous = lastThreadTicks.put(tid, ticks) ?: return@mapNotNull null
            val name = runCatching { File(dir, "comm").readText().trim() }.getOrDefault("?")
            Pair(name, percent(ticks - previous, dtMs))
        }.filter { it.second >= 0.5 }.sortedByDescending { it.second }.take(6)
        val top = threadRows.joinToString(" ") { String.format(Locale.US, "%s:%.0f%%", it.first, it.second) }

        if (firstSample) return   // the first pass only sets the baselines

        val freqs = (0 until cores).joinToString(",", "[", "]") { i ->
            runCatching { File("/sys/devices/system/cpu/cpu$i/cpufreq/scaling_cur_freq").readText().trim().toLong() / 1000 }
                .fold(onSuccess = { it.toString() }, onFailure = { "-" })
        }
        val thermal = if (Build.VERSION.SDK_INT >= 29) {
            (context.getSystemService(Context.POWER_SERVICE) as PowerManager).currentThermalStatus
        } else -1
        val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val batteryC = (battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10.0
        val memory = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }
        val elapsedS = (System.currentTimeMillis() - startedAt) / 1000.0

        val line = String.format(
            Locale.US,
            "t=%.0fs cpu=%.0f%% therm=%d bateria=%.1fC pss=%dMB mhz=%s top=[%s]",
            elapsedS, processPct, thermal, batteryC, memory.totalPss / 1024, freqs, top,
        )
        file.appendText(line + "\n")
    }

    companion object {
        private const val TAG = "PvZ"
        private const val INTERVAL_MS = 1000L
        private const val PREFS = "pvz"
        private const val KEY_ENABLED = "perf_log"
        private const val KEEP_FILES = 5
        private const val STALL_MS = 1500L
        private const val EXPORT_MAX = 8

        fun enabled(context: Context): Boolean =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, false)

        fun setEnabled(context: Context, on: Boolean) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ENABLED, on).apply()
        }

        /** A new log file in the app's logs folder; only the newest few are kept. */
        fun newFile(context: Context): File {
            val folder = File(PvzPaths.appRoot(context), "logs").apply { mkdirs() }
            folder.listFiles { f -> f.name.startsWith("android-perf-") }
                ?.sortedByDescending { it.name }
                ?.drop(KEEP_FILES - 1)
                ?.forEach { it.delete() }
            val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
            return File(folder, "android-perf-$stamp.log")
        }

        /** The newest log in the app's folder, or null. */
        fun newestLog(context: Context): File? =
            File(PvzPaths.appRoot(context), "logs").listFiles { f -> f.name.startsWith("android-perf-") }
                ?.maxByOrNull { it.name }

        /**
         * Copies the newest logs to Download/PvZ: the performance logs and the game's own logs (the audio lines are
         * in the game's log). Works on a release APK: MediaStore lets an app write its own files to Downloads without
         * any permission (Android 10+). Returns how many files were copied.
         */
        fun exportLogs(context: Context): Int {
            val folder = File(PvzPaths.appRoot(context), "logs")
            val files = folder.listFiles { f -> f.isFile && (f.name.endsWith(".log") || f.name.endsWith(".txt")) }
                .orEmpty().sortedByDescending { it.lastModified() }.take(EXPORT_MAX)
            return files.count { copyToDownloads(context, it) }
        }

        private fun copyToDownloads(context: Context, source: File): Boolean {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, source.name)
                put(MediaStore.Downloads.MIME_TYPE, "text/plain")
                put(MediaStore.Downloads.RELATIVE_PATH, "Download/PvZ")
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return false
            return runCatching {
                context.contentResolver.openOutputStream(uri)!!.use { out ->
                    source.inputStream().use { it.copyTo(out) }
                }
                true
            }.getOrDefault(false)
        }

        /** Ticks from a /proc stat line: fields 14 and 15 (utime, stime), counted after the command name. */
        private fun parseTicks(stat: String): Long? {
            val fields = stat.substringAfterLast(')', "").trim().split(' ')
            if (fields.size < 13) return null
            val user = fields[11].toLongOrNull() ?: return null
            val system = fields[12].toLongOrNull() ?: return null
            return user + system
        }

        /** CPU ticks over wall time, as percent of one core (100 ticks per second). */
        private fun percent(ticks: Long, wallMs: Long): Double = ticks * 1000.0 / 100.0 / wallMs * 100.0
    }
}
