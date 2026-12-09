package com.pvz.hd

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Button
import android.widget.CheckBox
import android.widget.Toast
import android.widget.LinearLayout
import android.widget.TextView
import java.io.File
import java.io.InputStream
import java.io.OutputStream

/**
 * Launcher. The player picks their own package (the XBLA package or a disc image) with the system file picker;
 * the file is copied into the app's folder and the game imports it on first start (in-game, as on the PC build).
 * No game data ships with the app.
 */
class MainActivity : Activity() {
    private companion object {
        const val REQUEST_PACKAGE = 1
    }

    private lateinit var status: TextView
    private lateinit var play: Button
    private var packagePath: String? = null
    private var copying = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(32), dp(24), dp(32), dp(24))
        }
        column.addView(TextView(this).apply {
            text = getString(R.string.app_name)
            textSize = 26f
            gravity = Gravity.CENTER
        }, wrap())
        column.addView(TextView(this).apply {
            text = getString(R.string.intro)
            textSize = 14f
            gravity = Gravity.CENTER
        }, wrap(top = dp(16)))
        status = TextView(this).apply { gravity = Gravity.CENTER; textSize = 14f }
        column.addView(status, wrap(top = dp(16)))
        column.addView(Button(this).apply {
            text = getString(R.string.pick_package)
            setOnClickListener { pickPackage() }
        }, wrap(top = dp(16)))
        play = Button(this).apply {
            text = getString(R.string.play)
            setOnClickListener { startGame() }
        }
        column.addView(play, wrap(top = dp(8)))
        // The frame limit: the game's pvz_frame_limit, from the launcher (60 is the default; 100 is the most the game draws).
        val limitLabel = TextView(this).apply { gravity = Gravity.CENTER; textSize = 14f }
        column.addView(limitLabel, wrap(top = dp(24)))
        val options = FrameLimit.OPTIONS
        column.addView(SeekBar(this).apply {
            max = options.size - 1
            progress = options.indexOf(FrameLimit.get(this@MainActivity)).coerceAtLeast(0)
            limitLabel.text = getString(R.string.frame_limit, options[progress])
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) {
                    limitLabel.text = getString(R.string.frame_limit, options[value])
                }
                override fun onStartTrackingTouch(bar: SeekBar) = Unit
                override fun onStopTrackingTouch(bar: SeekBar) {
                    FrameLimit.set(this@MainActivity, options[bar.progress])
                }
            })
        }, wrap(top = dp(4)))
        column.addView(TextView(this).apply {
            text = getString(R.string.frame_limit_hint)
            textSize = 12f
            gravity = Gravity.CENTER
        }, wrap(top = dp(4)))
        column.addView(CheckBox(this).apply {
            text = getString(R.string.perf_log)
            isChecked = PerfLogger.enabled(this@MainActivity)
            setOnCheckedChangeListener { _, on -> PerfLogger.setEnabled(this@MainActivity, on) }
        }, wrap(top = dp(24)))
        column.addView(TextView(this).apply {
            text = getString(R.string.perf_log_hint)
            textSize = 12f
            gravity = Gravity.CENTER
        }, wrap(top = dp(4)))
        column.addView(Button(this).apply {
            text = getString(R.string.perf_export)
            setOnClickListener {
                val copied = PerfLogger.exportLogs(this@MainActivity)
                Toast.makeText(
                    this@MainActivity,
                    if (copied > 0) getString(R.string.perf_exported, copied) else getString(R.string.perf_export_failed),
                    Toast.LENGTH_LONG,
                ).show()
            }
        }, wrap(top = dp(8)))
        // Scrolls on short screens and in landscape: every control stays reachable.
        setContentView(ScrollView(this).apply {
            isFillViewport = true
            addView(column, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        })
        refresh()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PACKAGE || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        contentResolver.takePersistableUriPermissionIfPossible(uri)
        copyPackage(uri)
    }

    private fun pickPackage() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivityForResult(intent, REQUEST_PACKAGE)
    }

    private fun copyPackage(uri: Uri) {
        if (copying) return
        copying = true
        status.text = getString(R.string.status_copying)
        play.isEnabled = false
        Thread {
            val target = File(PvzPaths.importDir(this), "package.bin")
            val ok = runCatching {
                target.parentFile?.mkdirs()
                contentResolver.openInputStream(uri)!!.use { input -> copyTo(input, target) }
            }.isSuccess
            runOnUiThread {
                copying = false
                packagePath = if (ok) target.absolutePath else null
                if (!ok) target.delete()
                refresh(copyFailed = !ok)
            }
        }.start()
    }

    private fun copyTo(input: InputStream, target: File) {
        target.outputStream().use { output: OutputStream -> input.copyTo(output, 1 shl 20) }
    }

    private fun refresh(copyFailed: Boolean = false) {
        status.text = when {
            copyFailed -> getString(R.string.status_copy_failed)
            PvzPaths.isInstalled(this) -> getString(R.string.status_installed)
            packagePath != null -> getString(R.string.status_ready)
            else -> getString(R.string.status_empty)
        }
        play.isEnabled = !copying && (PvzPaths.isInstalled(this) || packagePath != null)
    }

    private fun startGame() {
        val intent = Intent(this, GameActivity::class.java)
        packagePath?.let { intent.putExtra(PvzPaths.EXTRA_PACKAGE, it) }
        startActivity(intent)
    }

    private fun wrap(top: Int = 0) = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = top }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}

/** Keeps read access to the picked file after the picker closes, when the provider allows it. */
private fun android.content.ContentResolver.takePersistableUriPermissionIfPossible(uri: Uri) {
    runCatching { takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
}
