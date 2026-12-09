package com.pvz.hd

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView

/**
 * Editor of the touch buttons. The buttons are drawn where they will be in the game: a finger picks one and drags it.
 * The panel at the bottom sets its size (50 % to 200 %) and opacity (20 % to 100 %). Every change is saved at once, so
 * leaving with the back button keeps it too.
 */
class ControlsEditorActivity : Activity() {
    private lateinit var overlay: GamepadOverlay
    private lateinit var title: TextView
    private lateinit var sizeBar: SeekBar
    private lateinit var alphaBar: SeekBar

    // The control the sliders are showing. Kept here, so the editor only uses the overlay's public members.
    private var current: PadControl? = null

    // Set while the sliders follow the selection, so moving them does not write a change back.
    private var following = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        overlay = GamepadOverlay(this, editable = true)
        overlay.onSelected = { control -> follow(control) }

        title = TextView(this).apply {
            textSize = 14f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }
        sizeBar = SeekBar(this).apply { max = SIZE_STEPS }
        alphaBar = SeekBar(this).apply { max = ALPHA_STEPS }
        sizeBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                if (following) return
                current?.let { overlay.restyle(it, scale = 0.5f + progress / 100f) }
            }
            override fun onStartTrackingTouch(bar: SeekBar) = Unit
            override fun onStopTrackingTouch(bar: SeekBar) = Unit
        })
        alphaBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                if (following) return
                current?.let { overlay.restyle(it, alpha = 0.2f + progress / 100f) }
            }
            override fun onStartTrackingTouch(bar: SeekBar) = Unit
            override fun onStopTrackingTouch(bar: SeekBar) = Unit
        })

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xCC000000.toInt())
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        panel.addView(title, wrap())
        panel.addView(TextView(this).apply {
            text = getString(R.string.editor_size)
            setTextColor(Color.WHITE)
            textSize = 12f
        }, wrap(top = dp(4)))
        panel.addView(sizeBar, wrap())
        panel.addView(TextView(this).apply {
            text = getString(R.string.editor_opacity)
            setTextColor(Color.WHITE)
            textSize = 12f
        }, wrap(top = dp(4)))
        panel.addView(alphaBar, wrap())

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }
        row.addView(Button(this).apply {
            text = getString(R.string.editor_reset)
            setOnClickListener {
                ControlsPrefs.resetLayout(this@ControlsEditorActivity)
                recreate()
            }
        })
        row.addView(Button(this).apply {
            text = getString(R.string.editor_done)
            setOnClickListener { finish() }
        }, wrap(top = 0))
        panel.addView(row, wrap(top = dp(4)))

        val root = FrameLayout(this)
        root.addView(overlay, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.addView(panel, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        setContentView(root)

        title.text = getString(R.string.editor_hint)
    }

    /** Shows the chosen control's size and opacity on the sliders. */
    private fun follow(control: PadControl) {
        current = control
        following = true
        val layout = overlay.layoutOf(control)
        title.text = getString(R.string.editor_selected, control.label.ifEmpty { getString(R.string.editor_move) })
        sizeBar.progress = ((layout.scale - 0.5f) * 100).toInt().coerceIn(0, SIZE_STEPS)
        alphaBar.progress = ((layout.alpha - 0.2f) * 100).toInt().coerceIn(0, ALPHA_STEPS)
        following = false
    }

    private fun wrap(top: Int = 0) = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = top }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private companion object {
        const val SIZE_STEPS = 150
        const val ALPHA_STEPS = 80
    }
}
