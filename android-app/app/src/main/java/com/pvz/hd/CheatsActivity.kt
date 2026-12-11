package com.pvz.hd

import android.app.Activity
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/**
 * Trucos. The PC build's seven codes (PC Settings → Cheats) and the new cheats. Each row is a switch: "Sí" starts the
 * cheat with the game, and it stays on for the whole session. The codes with a height need the Tree of Wisdom that
 * tall; they switch on when the tree gets there. The rows still marked pending need game data not mapped yet.
 */
class CheatsActivity : Activity() {
    /** A code of the PC build and the tree height (in feet) it needs. */
    private class Code(val choice: GameOptions.Choice, val name: String, val feet: Int = 0)

    private val codes = listOf(
        Code(GameOptions.cheatMustache, "mustache"),
        Code(GameOptions.cheatTrickedOut, "trickedout"),
        Code(GameOptions.cheatFuture, "future"),
        Code(GameOptions.cheatPinata, "pinata", 1000),
        Code(GameOptions.cheatDance, "dance", 500),
        Code(GameOptions.cheatDaisies, "daisies", 100),
        Code(GameOptions.cheatSukhbir, "sukhbir"),
    )

    /** The new cheats: the choice and the row's name. The limbo row is the Bonus Games option of Opciones y extras. */
    private val news = listOf(
        GameOptions.cheatTreeHigh to R.string.cheat_tree_high,
        GameOptions.cheatInfiniteSuns to R.string.cheat_infinite_suns,
        GameOptions.cheatInfiniteMoney to R.string.cheat_infinite_money,
        GameOptions.cheatUnlockMinigames to R.string.cheat_unlock_minigames,
        GameOptions.cheatUnlockAchievements to R.string.cheat_unlock_achievements,
        GameOptions.bonusGames to R.string.cheat_unlock_limbo,
    )

    /** The line that shows the pending level jump. */
    private var jumpLabel: TextView? = null

    /** Each switch and the function that writes its current text. */
    private val switches = mutableListOf<Pair<Button, () -> String>>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(16), dp(24), dp(24))
        }
        column.addView(TextView(this).apply {
            text = getString(R.string.cheats_title)
            textSize = 22f
            gravity = Gravity.CENTER
        }, wrap())
        column.addView(TextView(this).apply {
            text = getString(R.string.cheats_hint)
            textSize = 12f
            gravity = Gravity.CENTER
        }, wrap(top = dp(8)))

        section(column, getString(R.string.cheats_original))
        for (code in codes) {
            val text = {
                val state = stateOf(code.choice)
                if (code.feet > 0) getString(R.string.cheat_row_feet, code.name, state, code.feet)
                else getString(R.string.cheat_row, code.name, state)
            }
            addSwitch(column, code.choice, text)
        }

        section(column, getString(R.string.cheats_new))
        for ((choice, name) in news) {
            addSwitch(column, choice) { getString(R.string.cheat_row, getString(name), stateOf(choice)) }
        }

        section(column, getString(R.string.cheats_jump_title))
        column.addView(TextView(this).apply {
            text = getString(R.string.cheats_jump_hint)
            textSize = 12f
        }, wrap(top = dp(8)))
        val field = EditText(this).apply {
            hint = getString(R.string.cheats_jump_field)
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        column.addView(field, wrap(top = dp(8)))
        jumpLabel = TextView(this).apply { textSize = 14f }
        column.addView(jumpLabel, wrap(top = dp(8)))
        column.addView(Button(this).apply {
            text = getString(R.string.cheats_jump_go)
            setOnClickListener {
                val level = field.text.toString().toIntOrNull()
                if (level == null || level !in 1..50) {
                    toast(R.string.cheats_jump_invalid)
                    return@setOnClickListener
                }
                GameOptions.setJumpLevel(this@CheatsActivity, level)
                refresh()
                toast(R.string.cheats_jump_set)
            }
        }, wrap(top = dp(8)))
        column.addView(Button(this).apply {
            text = getString(R.string.cheats_jump_cancel)
            setOnClickListener {
                GameOptions.setJumpLevel(this@CheatsActivity, null)
                refresh()
            }
        }, wrap(top = dp(4)))

        section(column, getString(R.string.cheats_pending))
        listOf(R.string.cheat_unlock_all, R.string.cheat_zen_full).forEach { name ->
            column.addView(Button(this).apply {
                text = getString(name) + " " + getString(R.string.soon)
                isEnabled = false
            }, wrap(top = dp(8)))
        }

        column.addView(Button(this).apply {
            text = getString(R.string.cheats_off_all)
            setOnClickListener {
                GameOptions.resetCheats(this@CheatsActivity)
                refresh()
                toast(R.string.options_restart)
            }
        }, wrap(top = dp(24)))

        setContentView(ScrollView(this).apply {
            isFillViewport = true
            addView(column, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        })
        refresh()
    }

    private fun addSwitch(column: LinearLayout, choice: GameOptions.Choice, text: () -> String) {
        val button = Button(this).apply {
            setOnClickListener {
                val on = GameOptions.stored(this@CheatsActivity, choice) == "true"
                GameOptions.set(this@CheatsActivity, choice, if (on) "false" else "true")
                refresh()
                toast(R.string.options_restart)
            }
        }
        switches.add(button to text)
        column.addView(button, wrap(top = dp(8)))
    }

    private fun stateOf(choice: GameOptions.Choice): String =
        choice.labels[choice.index(GameOptions.stored(this, choice))]

    private fun refresh() {
        for ((button, text) in switches) button.text = text()
        jumpLabel?.text = jumpText()
    }

    /** The pending jump as the player reads it: the level and its world (1-1 is level 1, 2-1 is level 11). */
    private fun jumpText(): String {
        val level = GameOptions.jumpLevel(this) ?: return getString(R.string.cheats_jump_none)
        val world = "${(level - 1) / 10 + 1}-${(level - 1) % 10 + 1}"
        return getString(R.string.cheats_jump_pending, level, world)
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
