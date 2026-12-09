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
 * Trucos. The PC build's own cheat codes (PC Settings → Cheats) are listed here with the Tree of Wisdom height each one
 * needs. The new cheats are listed too, but none of them works yet: they need changes in the game's code, so their rows
 * stay disabled until those land.
 */
class CheatsActivity : Activity() {
    /** A cheat code of the game, with the Tree of Wisdom height (in feet) it needs. */
    private class Original(val code: String, val feet: Int)

    private val originals = listOf(
        Original("mustache", 0), Original("trickedout", 0), Original("future", 0), Original("pinata", 1000),
        Original("dance", 500), Original("daisies", 100), Original("sukhbir", 0),
    )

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
        originals.forEach { cheat ->
            val text = if (cheat.feet > 0) getString(R.string.cheat_row_feet, cheat.code, cheat.feet) else cheat.code
            column.addView(disabledRow(text), wrap(top = dp(8)))
        }

        section(column, getString(R.string.cheats_new))
        val newCheats = listOf(
            R.string.cheat_unlock_all, R.string.cheat_unlock_minigames, R.string.cheat_tree_high,
            R.string.cheat_unlock_limbo, R.string.cheat_infinite_suns, R.string.cheat_infinite_money,
            R.string.cheat_unlock_achievements, R.string.cheat_zen_full,
        )
        newCheats.forEach { column.addView(disabledRow(getString(it)), wrap(top = dp(8))) }

        setContentView(ScrollView(this).apply {
            isFillViewport = true
            addView(column, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        })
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
