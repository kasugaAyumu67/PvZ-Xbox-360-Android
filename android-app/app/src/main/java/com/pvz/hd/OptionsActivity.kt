package com.pvz.hd

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

/**
 * Opciones y extras: the display mode, the performance settings (frame limit, VSync, resolution, audio), the PC build's
 * game settings and the extras. Each button cycles through its values; the game gets the choices at its next start.
 */
class OptionsActivity : Activity() {
    // The frame limit's slider and its label: VSync on disables the slider and shows the limit the game will use.
    private var limitBar: SeekBar? = null
    private var limitLabel: TextView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(16), dp(24), dp(24))
        }
        column.addView(TextView(this).apply {
            text = getString(R.string.options_title)
            textSize = 22f
            gravity = Gravity.CENTER
        }, wrap())
        column.addView(TextView(this).apply {
            text = getString(R.string.options_hint)
            textSize = 12f
            gravity = Gravity.CENTER
        }, wrap(top = dp(8)))

        section(column, getString(R.string.options_display))
        addDisplay(column)

        section(column, getString(R.string.options_performance))
        addFrameLimit(column)
        GameOptions.performanceChoices.forEach { addChoice(column, it) { refreshLimit() } }

        section(column, getString(R.string.options_game))
        GameOptions.gameChoices.forEach { addChoice(column, it) { } }

        section(column, getString(R.string.options_extras))
        GameOptions.extraChoices.forEach { addChoice(column, it, showSource = false) { } }
        column.addView(TextView(this).apply {
            text = getString(R.string.options_bonus_hint)
            textSize = 12f
            gravity = Gravity.CENTER
        }, wrap(top = dp(4)))

        column.addView(Button(this).apply {
            text = getString(R.string.options_reset)
            setOnClickListener {
                GameOptions.resetAll(this@OptionsActivity)
                recreate()
            }
        }, wrap(top = dp(24)))

        // Scrolls on short screens and in landscape: every control stays reachable.
        setContentView(ScrollView(this).apply {
            isFillViewport = true
            addView(column, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        })
    }

    private fun section(column: LinearLayout, title: String) {
        column.addView(TextView(this).apply {
            text = title
            textSize = 18f
        }, wrap(top = dp(24)))
    }

    /** The display: 16:9 with black bars, 16:9 with the bars filled from the picture's edge, or the frame stretched. */
    private fun addDisplay(column: LinearLayout) {
        val button = Button(this)
        fun show() {
            val label = when (GameOptions.displayMode(this)) {
                GameOptions.DISPLAY_UNSTRETCHED -> getString(R.string.display_unstretched)
                GameOptions.DISPLAY_STRETCH -> getString(R.string.display_stretch)
                else -> getString(R.string.display_letterbox)
            }
            button.text = getString(R.string.display_row, label)
        }
        button.setOnClickListener {
            val modes = GameOptions.displayModes
            val next = modes[(modes.indexOf(GameOptions.displayMode(this)) + 1) % modes.size]
            GameOptions.setDisplayMode(this, next)
            show()
            Toast.makeText(this, R.string.options_restart, Toast.LENGTH_SHORT).show()
        }
        show()
        column.addView(button, wrap(top = dp(8)))
    }

    /**
     * A button that cycles through the choice's values. Unset choices show "(del juego)" unless [showSource] is false
     * (the Extras rows do not show it).
     */
    private fun addChoice(
        column: LinearLayout,
        choice: GameOptions.Choice,
        showSource: Boolean = true,
        onChanged: () -> Unit,
    ) {
        val button = Button(this)
        fun show() {
            val stored = GameOptions.stored(this, choice)
            val label = choice.labels[choice.index(stored)]
            val source = if (showSource && stored == null) " " + getString(R.string.from_game) else ""
            button.text = choice.title + ": " + label + source
        }
        button.setOnClickListener {
            val current = GameOptions.stored(this, choice)
            val next = (choice.index(current) + 1) % choice.values.size
            GameOptions.set(this, choice, choice.values[next])
            show()
            onChanged()
            if (choice.restart) Toast.makeText(this, R.string.options_restart, Toast.LENGTH_SHORT).show()
        }
        show()
        column.addView(button, wrap(top = dp(8)))
    }

    /** The launcher's frame limit (FrameLimit), as a slider. */
    private fun addFrameLimit(column: LinearLayout) {
        val label = TextView(this).apply { gravity = Gravity.CENTER; textSize = 14f }
        limitLabel = label
        column.addView(label, wrap(top = dp(8)))
        val options = FrameLimit.OPTIONS
        val bar = SeekBar(this).apply {
            max = options.size - 1
            progress = options.indexOf(FrameLimit.get(this@OptionsActivity)).coerceAtLeast(0)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) {
                    label.text = getString(R.string.frame_limit, options[value])
                }
                override fun onStartTrackingTouch(bar: SeekBar) = Unit
                override fun onStopTrackingTouch(bar: SeekBar) {
                    FrameLimit.set(this@OptionsActivity, options[bar.progress])
                }
            })
        }
        limitBar = bar
        column.addView(bar, wrap(top = dp(4)))
        column.addView(TextView(this).apply {
            text = getString(R.string.frame_limit_hint)
            textSize = 12f
            gravity = Gravity.CENTER
        }, wrap(top = dp(4)))
        refreshLimit()
    }

    /** With VSync on the slider is disabled and shows the limit the game will take from the display's refresh rate. */
    private fun refreshLimit() {
        val label = limitLabel ?: return
        val bar = limitBar ?: return
        if (GameOptions.vsyncOn(this)) {
            bar.isEnabled = false
            bar.alpha = 0.4f
            label.text = getString(R.string.frame_limit_vsync, FrameLimit.effective(this))
        } else {
            bar.isEnabled = true
            bar.alpha = 1f
            label.text = getString(R.string.frame_limit, FrameLimit.get(this))
        }
    }

    private fun wrap(top: Int = 0) = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = top }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
