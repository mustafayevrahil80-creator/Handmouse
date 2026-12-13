package com.mustafayev.streetdrive

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View

internal class VirtualJoystick(
    context: Context,
    attrs: AttributeSet? = null,
    private val onVectorChanged: (x: Float, y: Float) -> Unit
) : View(context, attrs) {
    private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(135, 14, 24, 31)
    }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(210, 218, 237, 234)
        style = Paint.Style.STROKE
        strokeWidth = dp(2f)
    }
    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(230, 69, 130, 113)
    }
    private var stickX = 0f
    private var stickY = 0f
    private var activePointer = MotionEvent.INVALID_POINTER_ID

    init {
        contentDescription = "Movement joystick. Drag in a direction to move."
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val centerX = width / 2f
        val centerY = height / 2f
        val radius = minOf(width, height) * 0.44f
        val thumbRadius = minOf(width, height) * 0.22f
        canvas.drawCircle(centerX, centerY, radius, basePaint)
        canvas.drawCircle(centerX, centerY, radius, ringPaint)
        canvas.drawCircle(
            centerX + stickX * radius,
            centerY + stickY * radius,
            thumbRadius,
            thumbPaint
        )
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                activePointer = event.getPointerId(0)
                updateVector(event.getX(0), event.getY(0))
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val pointerIndex = event.findPointerIndex(activePointer)
                if (pointerIndex >= 0) updateVector(event.getX(pointerIndex), event.getY(pointerIndex))
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                activePointer = MotionEvent.INVALID_POINTER_ID
                stickX = 0f
                stickY = 0f
                onVectorChanged(0f, 0f)
                invalidate()
                performClick()
                return true
            }
            MotionEvent.ACTION_POINTER_UP -> {
                val liftedPointer = event.getPointerId(event.actionIndex)
                if (liftedPointer == activePointer) {
                    activePointer = MotionEvent.INVALID_POINTER_ID
                    stickX = 0f
                    stickY = 0f
                    onVectorChanged(0f, 0f)
                    invalidate()
                }
                return true
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun updateVector(touchX: Float, touchY: Float) {
        val radius = minOf(width, height) * 0.44f
        val (x, y) = GameRules.normalizeStick(
            touchX - width / 2f,
            touchY - height / 2f,
            radius
        )
        stickX = x
        stickY = y
        onVectorChanged(x, y)
        invalidate()
    }

    private fun dp(value: Float) = value * resources.displayMetrics.density
}
