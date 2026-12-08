package com.pvz.hd

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View

/**
 * Three buttons on the right edge of the screen, over the game:
 *  - Clic der.: right mouse button, held while pressed (dig up with the shovel, cancel a held item).
 *  - Pala: the shovel key (X), a tap.
 *  - Pausa: the Escape key, a tap.
 *
 * Only touches that land on a button are taken. Everything else falls through to SDL, whose touch-to-mouse
 * emulation turns taps on the lawn into left clicks, which is how the mouse-driven game is played.
 */
class TouchOverlay(context: Context) : View(context) {
    private enum class Action { RIGHT_CLICK, SHOVEL, PAUSE }

    private class Button(val action: Action, val label: String) {
        val rect = RectF()
        var pointer = NO_POINTER
    }

    private val buttons = listOf(
        Button(Action.RIGHT_CLICK, "Clic der."),
        Button(Action.SHOVEL, "Pala"),
        Button(Action.PAUSE, "Pausa"),
    )

    private val density = resources.displayMetrics.density
    private val size = 64 * density
    private val gap = 10 * density
    private val margin = 12 * density

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(120, 0, 0, 0) }
    private val fillPressed = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(190, 255, 255, 255) }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        textSize = 13 * density
    }
    private val textPressed = Paint(text).apply { color = Color.BLACK }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        // Stacked down the right edge, bottom first.
        var bottom = h - margin
        for (button in buttons.reversed()) {
            button.rect.set(w - margin - size, bottom - size, w - margin, bottom)
            bottom -= size + gap
        }
    }

    override fun onDraw(canvas: Canvas) {
        for (button in buttons) {
            val held = button.pointer != NO_POINTER
            canvas.drawRoundRect(button.rect, 16 * density, 16 * density, if (held) fillPressed else fill)
            val y = button.rect.centerY() - (text.descent() + text.ascent()) / 2
            canvas.drawText(button.label, button.rect.centerX(), y, if (held) textPressed else text)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val index = event.actionIndex
                val button = buttonAt(event.getX(index), event.getY(index)) ?: return false
                if (button.pointer != NO_POINTER) return false
                button.pointer = event.getPointerId(index)
                press(button)
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val pointer = event.getPointerId(event.actionIndex)
                val button = buttons.firstOrNull { it.pointer == pointer } ?: return false
                release(button)
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                buttons.filter { it.pointer != NO_POINTER }.forEach { release(it) }
                return true
            }
            MotionEvent.ACTION_MOVE -> return buttons.any { it.pointer != NO_POINTER }
        }
        return false
    }

    private fun buttonAt(x: Float, y: Float): Button? = buttons.firstOrNull { it.rect.contains(x, y) }

    private fun press(button: Button) {
        when (button.action) {
            Action.RIGHT_CLICK -> NativeBridge.mouseButton(SDL_BUTTON_RIGHT, true)
            Action.SHOVEL -> tap(SDL_SCANCODE_X)
            Action.PAUSE -> tap(SDL_SCANCODE_ESCAPE)
        }
    }

    private fun release(button: Button) {
        if (button.action == Action.RIGHT_CLICK) NativeBridge.mouseButton(SDL_BUTTON_RIGHT, false)
        button.pointer = NO_POINTER
        invalidate()
    }

    private fun tap(scancode: Int) {
        NativeBridge.key(scancode, true)
        NativeBridge.key(scancode, false)
    }

    private companion object {
        const val NO_POINTER = -1
        // SDL3 values: SDL_BUTTON_RIGHT, SDL_SCANCODE_X, SDL_SCANCODE_ESCAPE.
        const val SDL_BUTTON_RIGHT = 3
        const val SDL_SCANCODE_X = 27
        const val SDL_SCANCODE_ESCAPE = 41
    }
}
