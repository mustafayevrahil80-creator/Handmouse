package com.handmouse.hand

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import kotlin.math.roundToInt

class HandAccessibilityService : AccessibilityService() {
    private var windowManager: WindowManager? = null
    private var pointer: PointerView? = null
    private var params: WindowManager.LayoutParams? = null
    private var pointerX = 0f
    private var pointerY = 0f
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onServiceConnected() {
        super.onServiceConnected()
        active = this
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val view = PointerView(this)
        val layout = WindowManager.LayoutParams(
            dp(36),
            dp(36),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = resources.displayMetrics.widthPixels / 2
            y = resources.displayMetrics.heightPixels / 2
        }
        pointer = view
        view.visibility = View.INVISIBLE
        params = layout
        windowManager?.addView(view, layout)
        pointerX = layout.x.toFloat()
        pointerY = layout.y.toFloat()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    override fun onDestroy() {
        if (active === this) active = null
        pointer?.let { windowManager?.removeView(it) }
        pointer = null
        super.onDestroy()
    }

    private fun movePointer(normalizedX: Float, normalizedY: Float, click: Boolean) {
        if (!normalizedX.isFinite() || !normalizedY.isFinite()) return
        mainHandler.post {
            val layout = params ?: return@post
            val view = pointer ?: return@post
            val maxX = (resources.displayMetrics.widthPixels - dp(36)).coerceAtLeast(0)
            val maxY = (resources.displayMetrics.heightPixels - dp(36)).coerceAtLeast(0)
            val targetX = normalizedX * maxX
            val targetY = normalizedY * maxY
            pointerX += (targetX - pointerX) * POINTER_SMOOTHING
            pointerY += (targetY - pointerY) * POINTER_SMOOTHING
            layout.x = pointerX.roundToInt()
            layout.y = pointerY.roundToInt()
            view.visibility = View.VISIBLE
            windowManager?.updateViewLayout(view, layout)
            if (click) clickAt(pointerX + dp(18), pointerY + dp(18))
        }
    }

    private fun clickAt(x: Float, y: Float) {
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 60))
            .build()
        dispatchGesture(gesture, null, null)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private class PointerView(context: Context) : View(context) {
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(2, 132, 199) }
        private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = 3f * resources.displayMetrics.density
        }

        override fun onDraw(canvas: Canvas) {
            val radius = width / 2f - outline.strokeWidth
            canvas.drawCircle(width / 2f, height / 2f, radius, fill)
            canvas.drawCircle(width / 2f, height / 2f, radius, outline)
        }
    }

    companion object {
        private const val POINTER_SMOOTHING = 0.38f

        @Volatile
        private var active: HandAccessibilityService? = null

        fun updatePointer(x: Float, y: Float, click: Boolean) {
            active?.movePointer(x, y, click)
        }

        fun hidePointer() {
            active?.mainHandler?.post { active?.pointer?.visibility = View.INVISIBLE }
        }
    }
}
