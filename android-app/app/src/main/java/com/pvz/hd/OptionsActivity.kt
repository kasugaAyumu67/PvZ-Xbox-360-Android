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
        GameOptions.performanceChoices.forEach { addChoice(column, it) }

        section(column, getString(R.string.options_game))
        GameOptions.gameChoices.forEach { addChoice(column, it) }

        section(column, getString(R.string.options_extras))
        GameOptions.extraChoices.forEach { addChoice(column, it) }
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

    /** The display: 16:9 with borders, or the frame stretched to the screen. The unstretched full screen comes later. */
    private fun addDisplay(column: LinearLayout) {
        val button = Button(this)
        fun show() {
            val label = if (GameOptions.displayMode(this) == GameOptions.DISPLAY_STRETCH)
                getString(R.string.display_stretch) else getString(R.string.display_letterbox)
            button.text = getString(R.string.display_row, label)
        }
        button.setOnClickListener {
            val next = if (GameOptions.displayMode(this) == GameOptions.DISPLAY_STRETCH)
                GameOptions.DISPLAY_LETTERBOX else GameOptions.DISPLAY_STRETCH
            GameOptions.setDisplayMode(this, next)
            show()
            Toast.makeText(this, R.string.options_restart, Toast.LENGTH_SHORT).show()
        }
        show()
        column.addView(button, wrap(top = dp(8)))
        column.addView(Button(this).apply {
            text = getString(R.string.display_unstretched_soon)
            isEnabled = false
        }, wrap(top = dp(8)))
    }

    /** A button that cycles through the choice's values. Unset choices show "(del juego)". */
    private fun addChoice(column: LinearLayout, choice: GameOptions.Choice) {
        val button = Button(this)
        fun show() {
            val stored = GameOptions.stored(this, choice)
            val label = choice.labels[choice.index(stored)]
            button.text = choice.title + ": " + label + if (stored == null) " " + getString(R.string.from_game) else ""
        }
        button.setOnClickListener {
            val current = GameOptions.stored(this, choice)
            val next = (choice.index(current) + 1) % choice.values.size
            GameOptions.set(this, choice, choice.values[next])
            show()
            if (choice.restart) Toast.makeText(this, R.string.options_restart, Toast.LENGTH_SHORT).show()
        }
        show()
        column.addView(button, wrap(top = dp(8)))
    }

    /** The launcher's frame limit (FrameLimit), as a slider. */
    private fun addFrameLimit(column: LinearLayout) {
        val limitLabel = TextView(this).apply { gravity = Gravity.CENTER; textSize = 14f }
        column.addView(limitLabel, wrap(top = dp(8)))
        val options = FrameLimit.OPTIONS
        column.addView(SeekBar(this).apply {
            max = options.size - 1
            progress = options.indexOf(FrameLimit.get(this@OptionsActivity)).coerceAtLeast(0)
            limitLabel.text = getString(R.string.frame_limit, options[progress])
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) {
                    limitLabel.text = getString(R.string.frame_limit, options[value])
                }
                override fun onStartTrackingTouch(bar: SeekBar) = Unit
                override fun onStopTrackingTouch(bar: SeekBar) {
                    FrameLimit.set(this@OptionsActivity, options[bar.progress])
                }
            })
        }, wrap(top = dp(4)))
        column.addView(TextView(this).apply {
            text = getString(R.string.frame_limit_hint)
            textSize = 12f
            gravity = Gravity.CENTER
        }, wrap(top = dp(4)))
    }

    private fun wrap(top: Int = 0) = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = top }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
