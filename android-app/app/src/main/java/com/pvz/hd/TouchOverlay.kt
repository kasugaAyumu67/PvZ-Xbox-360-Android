package com.pvz.hd

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets

/**
 * The touch layer over the game. The screen is the mouse:
 *  - a finger down is a left click where it touches;
 *  - a finger that moves drags the pointer;
 *  - lifting it releases the click.
 *
 * A column of buttons sits on the right edge, inside the safe area (camera cut-outs and transient bars).
 * It can be folded away with the small handle beside it, so it does not cover the lawn; it also fades after a
 * few seconds without touches. Buttons:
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
    private val size = 64 * density
    private val gap = 8 * density
    private val margin = 10 * density
    private val radius = 14 * density
    private val handleWidth = 26 * density
    private val handleHeight = 72 * density
    private val handle = RectF()
    private var handlePointer = NO_POINTER
    private var expanded = true

    // Insets from the cut-out and the navigation bar (zero when the bars are hidden and the screen has no notch).
    private var insetRight = 0f
    private var insetBottom = 0f

    private val fillBase = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
    private val fillPressedBase = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        textSize = 12 * density
    }
    private val textPressed = Paint(text).apply { color = Color.BLACK }
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
    private val handleText = Paint(text).apply { textSize = 18 * density }

    /** The tray is fully visible after a touch, and drops to this alpha after an idle spell. */
    private var trayAlpha = 1f
    private val mainHandler = Handler(Looper.getMainLooper())
    private val dimLater = Runnable { trayAlpha = IDLE_ALPHA; invalidate() }

    private var mousePointer = NO_POINTER
    private var mouseX = 0f
    private var mouseY = 0f
    private var padBits = 0

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        readInsets()
        layoutControls()
    }

    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        insetRight = 0f
        insetBottom = 0f
        applyInsets(insets)
        layoutControls()
        return insets
    }

    private fun readInsets() {
        rootWindowInsets?.let { applyInsets(it) }
    }

    private fun applyInsets(insets: WindowInsets) {
        insets.displayCutout?.let {
            insetRight = maxOf(insetRight, it.safeInsetRight.toFloat())
            insetBottom = maxOf(insetBottom, it.safeInsetBottom.toFloat())
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // The navigation bar only takes room while it is shown (transient bars after a swipe).
            val nav = insets.getInsets(WindowInsets.Type.navigationBars())
            insetRight = maxOf(insetRight, nav.right.toFloat())
            insetBottom = maxOf(insetBottom, nav.bottom.toFloat())
        }
    }

    /** The buttons stack from the bottom up, on the right, inside the insets. The handle sits beside them. */
    private fun layoutControls() {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val right = w - insetRight - margin
        var bottom = h - insetBottom - margin
        for (button in buttons.reversed()) {
            button.rect.set(right - size, bottom - size, right, bottom)
            bottom -= size + gap
        }
        val midY = h / 2f
        val anchor = if (expanded) right - size - gap else right
        handle.set(anchor - handleWidth, midY - handleHeight / 2, anchor, midY + handleHeight / 2)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        if (expanded) {
            for (button in buttons) {
                val held = button.pointer != NO_POINTER
                val base = if (held) fillPressedBase else fillBase
                base.alpha = (if (held) 200 else 120).scaledBy(trayAlpha)
                canvas.drawRoundRect(button.rect, radius, radius, base)
                val paint = if (held) textPressed else text
                paint.alpha = (255).scaledBy(trayAlpha)
                val y = button.rect.centerY() - (paint.descent() + paint.ascent()) / 2
                canvas.drawText(button.label, button.rect.centerX(), y, paint)
            }
        }
        handlePaint.alpha = (120).scaledBy(trayAlpha)
        canvas.drawRoundRect(handle, handleWidth / 2, handleWidth / 2, handlePaint)
        // A chevron: points at the direction the tray moves.
        val glyph = if (expanded) "\u203A" else "\u2039"
        handleText.alpha = (255).scaledBy(trayAlpha)
        val y = handle.centerY() - (handleText.descent() + handleText.ascent()) / 2
        canvas.drawText(glyph, handle.centerX(), y, handleText)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                wakeTray()
                val index = event.actionIndex
                val pointer = event.getPointerId(index)
                val x = event.getX(index)
                val y = event.getY(index)
                if (handle.contains(x, y)) {
                    if (handlePointer == NO_POINTER) {
                        handlePointer = pointer
                        toggleTray()
                    }
                    return true
                }
                val button = if (expanded) buttonAt(x, y) else null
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
                if (pointer == handlePointer) handlePointer = NO_POINTER
                if (pointer == mousePointer) {
                    NativeBridge.mouseButton(LEFT, false, mouseX, mouseY)
                    mousePointer = NO_POINTER
                }
                buttons.firstOrNull { it.pointer == pointer }?.let { release(it) }
            }
            MotionEvent.ACTION_CANCEL -> {
                handlePointer = NO_POINTER
                if (mousePointer != NO_POINTER) {
                    NativeBridge.mouseButton(LEFT, false, mouseX, mouseY)
                    mousePointer = NO_POINTER
                }
                buttons.filter { it.pointer != NO_POINTER }.forEach { release(it) }
            }
        }
        return true
    }

    /** Folds or unfolds the buttons. Folding releases any button that is held. */
    private fun toggleTray() {
        expanded = !expanded
        if (!expanded) buttons.filter { it.pointer != NO_POINTER }.forEach { release(it) }
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        layoutControls()
    }

    private fun wakeTray() {
        mainHandler.removeCallbacks(dimLater)
        mainHandler.postDelayed(dimLater, IDLE_MS)
        if (trayAlpha != 1f) {
            trayAlpha = 1f
            invalidate()
        }
    }

    private fun moveTo(x: Float, y: Float) {
        mouseX = x
        mouseY = y
        NativeBridge.mouseMove(x, y)
    }

    private fun buttonAt(x: Float, y: Float): Button? = buttons.firstOrNull { it.rect.contains(x, y) }

    private fun press(button: Button) {
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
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

    private fun Int.scaledBy(factor: Float): Int = (this * factor).toInt().coerceIn(0, 255)

    private companion object {
        const val NO_POINTER = -1
        const val LEFT = 1
        const val RIGHT = 3
        const val A_BIT = 0x1000
        // SDL3 scancodes: X and Escape.
        const val SDL_SCANCODE_X = 27
        const val SDL_SCANCODE_ESCAPE = 41
        const val IDLE_MS = 3000L
        const val IDLE_ALPHA = 0.4f
    }
}
