package com.handmouse.app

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
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import kotlin.math.roundToInt

class EyeAccessibilityService : AccessibilityService() {
    private var windowManager: WindowManager? = null
    private var pointer: PointerView? = null
    private var params: WindowManager.LayoutParams? = null
    private var pointerX = 0f
    private var pointerY = 0f
    private var lastClickAt = 0L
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

    private fun updateGaze(gazeX: Float, gazeY: Float, leftWink: Boolean) {
        val prefs = getSharedPreferences(EyeControl.PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean("calibrating", false)) return
        val coefficients = EyeControl.calibration(this)
        if (coefficients == null) return
        val screenX = coefficients[0] * gazeX + coefficients[1] * gazeY + coefficients[2]
        val screenY = coefficients[3] * gazeX + coefficients[4] * gazeY + coefficients[5]
        if (!screenX.isFinite() || !screenY.isFinite()) return
        mainHandler.post {
            val maxX = resources.displayMetrics.widthPixels - dp(36)
            val maxY = resources.displayMetrics.heightPixels - dp(36)
            val layout = params
            val view = pointer
            if (layout != null && view != null) {
                val targetX = (screenX - dp(18)).coerceIn(0f, maxX.toFloat())
                val targetY = (screenY - dp(18)).coerceIn(0f, maxY.toFloat())
                pointerX = pointerX * 0.72f + targetX * 0.28f
                pointerY = pointerY * 0.72f + targetY * 0.28f
                layout.x = pointerX.roundToInt()
                layout.y = pointerY.roundToInt()
                view.visibility = View.VISIBLE
                windowManager?.updateViewLayout(view, layout)
            }
            if (leftWink && SystemClock.elapsedRealtime() - lastClickAt > 700L) {
                lastClickAt = SystemClock.elapsedRealtime()
                clickAt(pointerX + dp(18), pointerY + dp(18))
            }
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
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(79, 70, 229) }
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
        @Volatile
        private var active: EyeAccessibilityService? = null

        fun updateGaze(gazeX: Float, gazeY: Float, leftWink: Boolean) {
            active?.updateGaze(gazeX, gazeY, leftWink)
        }

        fun hidePointer() {
            active?.mainHandler?.post { active?.pointer?.visibility = View.INVISIBLE }
        }
    }
}
