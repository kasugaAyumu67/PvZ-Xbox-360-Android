package com.pvz.hd

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * Controles del juego. Today the screen is a touch screen, which controls the game as a mouse (TouchOverlay). The
 * button layout, the joystick, the editor for the touch buttons and the Bluetooth remapping come next; their rows are
 * shown disabled until they work.
 */
class ControlsActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(16), dp(24), dp(24))
        }
        column.addView(TextView(this).apply {
            text = getString(R.string.controls_title)
            textSize = 22f
            gravity = Gravity.CENTER
        }, wrap())
        column.addView(TextView(this).apply {
            text = getString(R.string.controls_hint)
            textSize = 12f
            gravity = Gravity.CENTER
        }, wrap(top = dp(8)))

        section(column, getString(R.string.controls_input))
        column.addView(activeRow(getString(R.string.controls_touch_mouse)), wrap(top = dp(8)))
        column.addView(disabledRow(getString(R.string.controls_touch_buttons)), wrap(top = dp(8)))
        column.addView(disabledRow(getString(R.string.controls_bluetooth)), wrap(top = dp(8)))

        section(column, getString(R.string.controls_touch_section))
        column.addView(disabledRow(getString(R.string.controls_dpad_or_stick)), wrap(top = dp(8)))
        column.addView(disabledRow(getString(R.string.controls_edit_touch)), wrap(top = dp(8)))

        section(column, getString(R.string.controls_gamepad_section))
        column.addView(disabledRow(getString(R.string.controls_remap)), wrap(top = dp(8)))

        setContentView(ScrollView(this).apply {
            isFillViewport = true
            addView(column, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        })
    }

    private fun activeRow(text: String) = Button(this).apply {
        this.text = text + " " + getString(R.string.controls_current)
        isEnabled = false
    }

    private fun disabledRow(text: String) = Button(this).apply {
        this.text = text + " " + getString(R.string.soon)
        isEnabled = false
    }

    private fun section(column: LinearLayout, title: String) {
        column.addView(TextView(this).apply {
            text = title
            textSize = 18f
        }, wrap(top = dp(24)))
    }

    private fun wrap(top: Int = 0) = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = top }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
