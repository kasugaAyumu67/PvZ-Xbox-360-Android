package com.pvz.hd

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/**
 * Guardados. Export writes the saves to Downloads/PvZ_Saves as one zip; import restores a zip the player picked, after
 * asking, because it replaces the saves on this device.
 */
class SavesActivity : Activity() {
    private companion object {
        const val REQUEST_IMPORT = 2
        const val RESTART_DELAY_MS = 2500L
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(16), dp(24), dp(24))
        }
        column.addView(TextView(this).apply {
            text = getString(R.string.saves_title)
            textSize = 22f
            gravity = Gravity.CENTER
        }, wrap())
        column.addView(TextView(this).apply {
            text = getString(R.string.saves_hint)
            textSize = 12f
            gravity = Gravity.CENTER
        }, wrap(top = dp(8)))

        column.addView(Button(this).apply {
            text = getString(R.string.saves_export)
            setOnClickListener { exportSaves() }
        }, wrap(top = dp(24)))
        column.addView(Button(this).apply {
            text = getString(R.string.saves_import)
            setOnClickListener { pickSaves() }
        }, wrap(top = dp(8)))

        setContentView(ScrollView(this).apply {
            isFillViewport = true
            addView(column, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        })
    }

    private fun exportSaves() {
        if (!SavesHelper.supported()) {
            Toast.makeText(this, R.string.saves_needs_android10, Toast.LENGTH_LONG).show()
            return
        }
        val name = SavesHelper.exportToDownloads(this)
        val message = if (name != null) getString(R.string.saves_export_done, SavesHelper.FOLDER, name)
            else getString(R.string.saves_export_empty)
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun pickSaves() {
        if (!SavesHelper.supported()) {
            Toast.makeText(this, R.string.saves_needs_android10, Toast.LENGTH_LONG).show()
            return
        }
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        startActivityForResult(intent, REQUEST_IMPORT)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_IMPORT || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        if (GameSession.running) {
            Toast.makeText(this, R.string.saves_import_busy, Toast.LENGTH_LONG).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.saves_import_title)
            .setMessage(R.string.saves_import_confirm)
            .setPositiveButton(R.string.saves_import_yes) { _, _ -> importSaves(uri) }
            .setNegativeButton(R.string.saves_import_no, null)
            .show()
    }

    private fun importSaves(uri: Uri) {
        // The game may have started since the question was asked: check again before touching the saves.
        if (GameSession.running) {
            Toast.makeText(this, R.string.saves_import_busy, Toast.LENGTH_LONG).show()
            return
        }
        val restored = SavesHelper.importFrom(this, uri)
        if (restored == -3) {
            Toast.makeText(this, R.string.saves_import_busy, Toast.LENGTH_LONG).show()
            return
        }
        if (restored == -2) {
            Toast.makeText(this, R.string.saves_import_no_profile, Toast.LENGTH_LONG).show()
            return
        }
        if (restored > 0) {
            // The process restarts after the import, so the next game start reads the imported saves from disk and
            // nothing kept in memory (the profile, open save files) can write the old progress back over them.
            Toast.makeText(this, getString(R.string.saves_import_done, restored), Toast.LENGTH_LONG).show()
            Handler(Looper.getMainLooper()).postDelayed({
                finishAffinity()
                Process.killProcess(Process.myPid())
            }, RESTART_DELAY_MS)
            return
        }
        val message = if (restored == 0) getString(R.string.saves_import_empty)
            else getString(R.string.saves_import_failed)
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun wrap(top: Int = 0) = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = top }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
