package com.pvz.hd

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/**
 * Controles del juego. Three ways to play, chosen here and applied when the game starts: the touch screen as a mouse,
 * touch buttons, or a Bluetooth gamepad. Then the cruceta or joystick, the touch buttons' editor, and the Bluetooth
 * remap (any button of the gamepad can drive any of the game's buttons).
 */
class ControlsActivity : Activity() {
    private val modeButtons = LinkedHashMap<String, Button>()
    private val modeLabels = mapOf(
        ControlsPrefs.MODE_TOUCH to R.string.controls_touch_mouse,
        ControlsPrefs.MODE_BUTTONS to R.string.controls_touch_buttons,
        ControlsPrefs.MODE_BLUETOOTH to R.string.controls_bluetooth,
    )
    private lateinit var stickButton: Button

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
        for (mode in listOf(ControlsPrefs.MODE_TOUCH, ControlsPrefs.MODE_BUTTONS, ControlsPrefs.MODE_BLUETOOTH)) {
            val button = Button(this).apply {
                setOnClickListener {
                    ControlsPrefs.setMode(this@ControlsActivity, mode)
                    refresh()
                }
            }
            modeButtons[mode] = button
            column.addView(button, wrap(top = dp(8)))
        }

        section(column, getString(R.string.controls_touch_section))
        stickButton = Button(this).apply {
            setOnClickListener {
                ControlsPrefs.setStick(this@ControlsActivity, !ControlsPrefs.stick(this@ControlsActivity))
                refresh()
            }
        }
        column.addView(stickButton, wrap(top = dp(8)))
        column.addView(Button(this).apply {
            text = getString(R.string.controls_edit_touch)
            setOnClickListener { startActivity(Intent(this@ControlsActivity, ControlsEditorActivity::class.java)) }
        }, wrap(top = dp(8)))
        column.addView(Button(this).apply {
            text = getString(R.string.controls_reset_layout)
            setOnClickListener {
                ControlsPrefs.resetLayout(this@ControlsActivity)
                toast(R.string.controls_reset_done)
            }
        }, wrap(top = dp(8)))

        section(column, getString(R.string.controls_gamepad_section))
        column.addView(TextView(this).apply {
            text = getString(R.string.controls_bt_hint)
            textSize = 12f
            gravity = Gravity.CENTER
        }, wrap(top = dp(8)))
        column.addView(Button(this).apply {
            text = getString(R.string.controls_remap)
            setOnClickListener { showRemap() }
        }, wrap(top = dp(8)))
        column.addView(Button(this).apply {
            text = getString(R.string.controls_remap_reset)
            setOnClickListener {
                ControlsPrefs.resetBindings(this@ControlsActivity)
                toast(R.string.controls_reset_done)
            }
        }, wrap(top = dp(8)))

        section(column, getString(R.string.controls_keyboard_section))
        column.addView(TextView(this).apply {
            text = getString(R.string.controls_keyboard_hint)
            textSize = 12f
            gravity = Gravity.CENTER
        }, wrap(top = dp(8)))
        column.addView(Button(this).apply {
            text = getString(R.string.controls_keyboard_change)
            setOnClickListener { showKeyboard() }
        }, wrap(top = dp(8)))
        column.addView(Button(this).apply {
            text = getString(R.string.controls_keyboard_reset)
            setOnClickListener {
                KeyboardPrefs.reset(this@ControlsActivity)
                toast(R.string.controls_reset_done)
            }
        }, wrap(top = dp(8)))

        setContentView(ScrollView(this).apply {
            isFillViewport = true
            addView(column, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        })
        refresh()
    }

    /** Marks the chosen mode with a filled circle and shows the cruceta or joystick. */
    private fun refresh() {
        val current = ControlsPrefs.mode(this)
        for ((mode, button) in modeButtons) {
            val mark = if (mode == current) "● " else "○ "
            button.text = mark + getString(modeLabels.getValue(mode))
        }
        val movement = if (ControlsPrefs.stick(this)) R.string.controls_joystick else R.string.controls_dpad
        stickButton.text = getString(R.string.controls_stick_row, getString(movement))
    }

    /** The list of the game's buttons with the Bluetooth button that drives each one. */
    private fun showRemap() {
        val actions = PadAction.values()
        val rows = actions.map {
            getString(R.string.controls_remap_row, it.label, ControlsPrefs.padButtonName(ControlsPrefs.bound(this, it)))
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(R.string.controls_remap_title)
            .setItems(rows) { _, which -> capture(actions[which]) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    /** Waits for the next gamepad button and makes it the one for [action]. Back or Cancel leaves it as it was. */
    private fun capture(action: PadAction) {
        lateinit var dialog: AlertDialog
        dialog = AlertDialog.Builder(this)
            .setTitle(getString(R.string.controls_remap_press, action.label))
            .setMessage(R.string.controls_remap_hint)
            .setNegativeButton(android.R.string.cancel, null)
            .create()
        dialog.setOnKeyListener { _, code, event ->
            if (event.action != KeyEvent.ACTION_DOWN) return@setOnKeyListener true
            if (code == KeyEvent.KEYCODE_BACK) return@setOnKeyListener false
            if (KeyEvent.isGamepadButton(code)) {
                ControlsPrefs.bind(this, action, code)
                dialog.dismiss()
                toast(R.string.controls_remap_done)
                showRemap()
            }
            true
        }
        dialog.show()
    }

    /** The game's keyboard keys (PC Settings → Keyboard) with the key each one uses now. */
    private fun showKeyboard() {
        val keys = KeyboardPrefs.keys
        val rows = keys.map { getString(R.string.controls_remap_row, it.label, KeyboardPrefs.name(this, it)) }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(R.string.controls_keyboard_title)
            .setItems(rows) { _, which -> captureKey(keys[which]) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    /** Waits for the next key the game can bind and makes it the key for [key]. Back or Cancel leaves it as it was. */
    private fun captureKey(key: KeyboardPrefs.Key) {
        lateinit var dialog: AlertDialog
        dialog = AlertDialog.Builder(this)
            .setTitle(getString(R.string.controls_keyboard_press, key.label))
            .setMessage(R.string.controls_keyboard_capture_hint)
            .setNegativeButton(android.R.string.cancel, null)
            .create()
        dialog.setOnKeyListener { _, code, event ->
            if (event.action != KeyEvent.ACTION_DOWN) return@setOnKeyListener true
            if (code == KeyEvent.KEYCODE_BACK) return@setOnKeyListener false
            val name = KeyboardPrefs.nameOf(code)
            if (name == null) {
                toast(R.string.controls_keyboard_bad)
                return@setOnKeyListener true
            }
            KeyboardPrefs.set(this, key, name)
            dialog.dismiss()
            toast(R.string.controls_remap_done)
            showKeyboard()
            true
        }
        dialog.show()
    }

    private fun toast(text: Int) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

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
