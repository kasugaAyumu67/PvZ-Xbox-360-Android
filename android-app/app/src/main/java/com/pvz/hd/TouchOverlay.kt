package com.pvz.hd

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View

/**
 * The touch layer over the game. The screen is the mouse:
 *  - a finger down is a left click where it touches;
 *  - a finger that moves drags the pointer;
 *  - lifting it releases the click.
 *
 * Four buttons on the right edge take their own touches:
 *  - A: the controller's A button (the title screen's "Press A to Start").
 *  - Clic der.: right mouse button, held while pressed (dig up with the shovel, cancel).
 *  - Pala: the shovel key (X). Pausa: Escape.
 *
 * This view takes every touch, so SDL does not also emulate its own mouse from the same taps.
 */
class TouchOverlay(context: Context) : View(context) {
    private enum class Action { A, RIGHT_CLICK, SHOVEL, PAUSE }

    private class Button(val action: Action, val label: String) {
        val rect = RectF()
        var pointer = NO_POINTER
    }

    private val buttons = listOf(
        Button(Action.A, "A"),
        Button(Action.RIGHT_CLICK, "Clic der."),
        Button(Action.SHOVEL, "Pala"),
        Button(Action.PAUSE, "Pausa"),
    )

    private val density = resources.displayMetrics.density
    private val size = 60 * density
    private val gap = 8 * density
    private val margin = 10 * density

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(120, 0, 0, 0) }
    private val fillPressed = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(190, 255, 255, 255) }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        textSize = 13 * density
    }
    private val textPressed = Paint(text).apply { color = Color.BLACK }

    private var mousePointer = NO_POINTER
    private var mouseX = 0f
    private var mouseY = 0f
    private var padBits = 0

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        // A stack down the right edge, bottom first.
        var bottom = h - margin
        for (button in buttons.reversed()) {
            button.rect.set(w - margin - size, bottom - size, w - margin, bottom)
            bottom -= size + gap
        }
    }

    override fun onDraw(canvas: Canvas) {
        for (button in buttons) {
            val held = button.pointer != NO_POINTER
            canvas.drawRoundRect(button.rect, 14 * density, 14 * density, if (held) fillPressed else fill)
            val y = button.rect.centerY() - (text.descent() + text.ascent()) / 2
            canvas.drawText(button.label, button.rect.centerX(), y, if (held) textPressed else text)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val index = event.actionIndex
                val pointer = event.getPointerId(index)
                val x = event.getX(index)
                val y = event.getY(index)
                val button = buttonAt(x, y)
                if (button != null) {
                    if (button.pointer == NO_POINTER) {
                        button.pointer = pointer
                        press(button)
                        invalidate()
                    }
                } else if (mousePointer == NO_POINTER) {
                    mousePointer = pointer
                    moveTo(x, y)
                    NativeBridge.mouseButton(LEFT, true, x, y)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                val index = if (mousePointer == NO_POINTER) -1 else event.findPointerIndex(mousePointer)
                if (index >= 0) moveTo(event.getX(index), event.getY(index))
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val index = event.actionIndex
                val pointer = event.getPointerId(index)
                if (pointer == mousePointer) {
                    NativeBridge.mouseButton(LEFT, false, mouseX, mouseY)
                    mousePointer = NO_POINTER
                }
                buttons.firstOrNull { it.pointer == pointer }?.let { release(it) }
            }
            MotionEvent.ACTION_CANCEL -> {
                if (mousePointer != NO_POINTER) {
                    NativeBridge.mouseButton(LEFT, false, mouseX, mouseY)
                    mousePointer = NO_POINTER
                }
                buttons.filter { it.pointer != NO_POINTER }.forEach { release(it) }
            }
        }
        return true
    }

    private fun moveTo(x: Float, y: Float) {
        mouseX = x
        mouseY = y
        NativeBridge.mouseMove(x, y)
    }

    private fun buttonAt(x: Float, y: Float): Button? = buttons.firstOrNull { it.rect.contains(x, y) }

    private fun press(button: Button) {
        when (button.action) {
            Action.A -> setPad(A_BIT, true)
            Action.RIGHT_CLICK -> NativeBridge.mouseButton(RIGHT, true, mouseX, mouseY)
            Action.SHOVEL -> tap(SDL_SCANCODE_X)
            Action.PAUSE -> tap(SDL_SCANCODE_ESCAPE)
        }
    }

    private fun release(button: Button) {
        when (button.action) {
            Action.A -> setPad(A_BIT, false)
            Action.RIGHT_CLICK -> NativeBridge.mouseButton(RIGHT, false, mouseX, mouseY)
            else -> Unit
        }
        button.pointer = NO_POINTER
        invalidate()
    }

    private fun setPad(bit: Int, down: Boolean) {
        padBits = if (down) padBits or bit else padBits and bit.inv()
        NativeBridge.pad(padBits)
    }

    private fun tap(scancode: Int) {
        NativeBridge.key(scancode, true)
        NativeBridge.key(scancode, false)
    }

    private companion object {
        const val NO_POINTER = -1
        const val LEFT = 1
        const val RIGHT = 3
        const val A_BIT = 0x1000
        // SDL3 scancodes: X and Escape.
        const val SDL_SCANCODE_X = 27
        const val SDL_SCANCODE_ESCAPE = 41
    }
}
