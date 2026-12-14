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
import kotlin.math.hypot
import kotlin.math.roundToInt

class EyeAccessibilityService : AccessibilityService() {
    private var windowManager: WindowManager? = null
    private var pointer: PointerView? = null
    private var params: WindowManager.LayoutParams? = null
    private var pointerX = 0f
    private var pointerY = 0f
    private var targetPointerX = 0f
    private var targetPointerY = 0f
    private var lastClickAt = 0L
    private var pointerAnimationRunning = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private val animatePointer = object : Runnable {
        override fun run() {
            val layout = params
            val view = pointer
            if (layout == null || view == null || view.visibility != View.VISIBLE) {
                pointerAnimationRunning = false
                return
            }

            if (hypot(targetPointerX - pointerX, targetPointerY - pointerY) <= dp(2)) {
                pointerX = targetPointerX
                pointerY = targetPointerY
            } else {
                val smoothed = EyeControl.smoothPointer(
                    pointerX,
                    pointerY,
                    targetPointerX,
                    targetPointerY,
                    0f
                )
                pointerX = smoothed.first
                pointerY = smoothed.second
            }
            val nextX = pointerX.roundToInt()
            val nextY = pointerY.roundToInt()
            if (layout.x != nextX || layout.y != nextY) {
                layout.x = nextX
                layout.y = nextY
                windowManager?.updateViewLayout(view, layout)
            }

            if (hypot(targetPointerX - pointerX, targetPointerY - pointerY) > 0.75f) {
                mainHandler.postDelayed(this, POINTER_FRAME_DELAY_MS)
            } else {
                pointerAnimationRunning = false
            }
        }
    }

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
        pointerX = layout.x.toFloat() - dp(18)
        pointerY = layout.y.toFloat() - dp(18)
        targetPointerX = pointerX
        targetPointerY = pointerY
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        if (active === this) active = null
        mainHandler.removeCallbacks(animatePointer)
        pointerAnimationRunning = false
        pointer?.let { windowManager?.removeView(it) }
        pointer = null
        super.onDestroy()
    }

    private fun updateGaze(gazeX: Float, gazeY: Float, leftWink: Boolean) {
        val prefs = getSharedPreferences(EyeControl.PREFS, Context.MODE_PRIVATE)
        val calibrating = prefs.getBoolean("calibrating", false)
        val coefficients = if (calibrating) null else EyeControl.calibration(this)
        val screenWidth = resources.displayMetrics.widthPixels.toFloat()
        val screenHeight = resources.displayMetrics.heightPixels.toFloat()
        val screenX = coefficients?.let { it[0] * gazeX + it[1] * gazeY + it[2] }
            ?: ((gazeX - 0.20f) / 0.60f).coerceIn(0f, 1f) * screenWidth
        val screenY = coefficients?.let { it[3] * gazeX + it[4] * gazeY + it[5] }
            ?: ((gazeY - 0.20f) / 0.60f).coerceIn(0f, 1f) * screenHeight
        if (!screenX.isFinite() || !screenY.isFinite()) return
        mainHandler.post {
            val maxX = resources.displayMetrics.widthPixels - dp(36)
            val maxY = resources.displayMetrics.heightPixels - dp(36)
            val layout = params
            val view = pointer
            if (layout != null && view != null) {
                val targetX = (screenX - dp(18)).coerceIn(0f, maxX.toFloat())
                val targetY = (screenY - dp(18)).coerceIn(0f, maxY.toFloat())
                targetPointerX = targetX
                targetPointerY = targetY
                view.visibility = View.VISIBLE
                if (!pointerAnimationRunning) {
                    pointerAnimationRunning = true
                    mainHandler.post(animatePointer)
                }
            }
            if (coefficients != null && !calibrating && leftWink &&
                SystemClock.elapsedRealtime() - lastClickAt > 700L
            ) {
                lastClickAt = SystemClock.elapsedRealtime()
                pointer?.flash()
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
        private val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(110, 34, 211, 238)
            style = Paint.Style.STROKE
            strokeWidth = 2f * resources.displayMetrics.density
        }
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(6, 182, 212) }
        private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(236, 254, 255)
            style = Paint.Style.STROKE
            strokeWidth = 2f * resources.displayMetrics.density
        }
        private val pupil = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(17, 24, 39) }
        private val glint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        private var flashUntil = 0L

        fun flash() {
            flashUntil = SystemClock.uptimeMillis() + CLICK_FLASH_MS
            invalidate()
            postInvalidateDelayed(CLICK_FLASH_MS)
        }

        override fun onDraw(canvas: Canvas) {
            val centerX = width / 2f
            val centerY = height / 2f
            val radius = width * 0.34f
            halo.strokeWidth = width * 0.06f
            canvas.drawCircle(centerX, centerY, width * 0.44f, halo)
            fill.color = if (SystemClock.uptimeMillis() < flashUntil) {
                Color.rgb(251, 191, 36)
            } else {
                Color.rgb(6, 182, 212)
            }
            canvas.drawCircle(centerX, centerY, radius, fill)
            canvas.drawCircle(centerX, centerY, radius, outline)
            canvas.drawCircle(centerX, centerY, radius * 0.42f, pupil)
            canvas.drawCircle(centerX - radius * 0.22f, centerY - radius * 0.24f, radius * 0.11f, glint)
        }
    }

    companion object {
        private const val POINTER_FRAME_DELAY_MS = 16L
        private const val CLICK_FLASH_MS = 180L

        @Volatile
        private var active: EyeAccessibilityService? = null

        fun updateGaze(gazeX: Float, gazeY: Float, leftWink: Boolean) {
            active?.updateGaze(gazeX, gazeY, leftWink)
        }

        fun hidePointer() {
            active?.mainHandler?.post {
                active?.let { service ->
                    service.mainHandler.removeCallbacks(service.animatePointer)
                    service.pointerAnimationRunning = false
                    service.pointer?.visibility = View.INVISIBLE
                }
            }
        }
    }
}
