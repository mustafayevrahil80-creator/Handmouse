package com.handmouse.app

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast

class CalibrationActivity : Activity() {
    private val targets = listOf(
        0.10f to 0.12f, 0.90f to 0.12f, 0.10f to 0.78f, 0.90f to 0.78f, 0.50f to 0.44f
    )
    private val points = mutableListOf<CalibrationPoint>()
    private lateinit var root: FrameLayout
    private lateinit var marker: TargetMarker
    private lateinit var prompt: TextView
    private lateinit var capture: Button
    private var targetIndex = 0
    private val handler = Handler(Looper.getMainLooper())
    private val autoCapture = Runnable { capturePoint() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        getSharedPreferences(EyeControl.PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("calibrating", true)
            .apply()
        EyeAccessibilityService.hidePointer()
        root = FrameLayout(this).apply { setBackgroundColor(Color.rgb(17, 24, 39)) }
        marker = TargetMarker(this)
        prompt = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 18f
            gravity = Gravity.CENTER
            text = "Look at the dot, then tap Capture"
        }
        capture = Button(this).apply {
            text = "Capture now"
            setOnClickListener { capturePoint() }
        }
        root.addView(prompt, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, dp(72), Gravity.TOP
        ))
        root.addView(marker, FrameLayout.LayoutParams(dp(48), dp(48)))
        root.addView(capture, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        ).apply { bottomMargin = dp(16) })
        setContentView(root)
        root.post {
            placeTarget()
            scheduleCapture()
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(autoCapture)
        getSharedPreferences(EyeControl.PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("calibrating", false)
            .apply()
        super.onDestroy()
    }

    private fun capturePoint() {
        val prefs = getSharedPreferences(EyeControl.PREFS, Context.MODE_PRIVATE)
        val age = SystemClock.elapsedRealtime() - prefs.getLong(EyeControl.GAZE_TIME, 0L)
        if (age > 1500L) {
            prompt.text = "Looking for your face. Keep the camera on and face visible."
            handler.postDelayed(autoCapture, 700L)
            return
        }
        val location = IntArray(2)
        root.getLocationOnScreen(location)
        val target = targets[targetIndex]
        points += CalibrationPoint(
            prefs.getFloat(EyeControl.GAZE_X, Float.NaN),
            prefs.getFloat(EyeControl.GAZE_Y, Float.NaN),
            (location[0] + root.width * target.first).toFloat(),
            (location[1] + root.height * target.second).toFloat()
        )
        targetIndex++
        if (targetIndex == targets.size) {
            val coefficients = EyeControl.fitCalibration(points)
            if (coefficients == null) {
                Toast.makeText(this, "Calibration failed. Try again with the phone steady and your face centered.", Toast.LENGTH_LONG).show()
                finish()
                return
            }
            val editor = prefs.edit().putBoolean("calibrated", true)
            listOf("x0", "x1", "x2", "y0", "y1", "y2").forEachIndexed { index, key ->
                editor.putFloat(key, coefficients[index])
            }
            editor.apply()
            Toast.makeText(this, "Calibration saved. Double-wink your left eye to tap.", Toast.LENGTH_LONG).show()
            finish()
        } else {
            placeTarget()
            scheduleCapture()
        }
    }

    private fun placeTarget() {
        if (!::root.isInitialized || root.width == 0) return
        val (x, y) = targets[targetIndex]
        marker.x = root.width * x - marker.width / 2f
        marker.y = root.height * y - marker.height / 2f
        prompt.text = "Look at dot ${targetIndex + 1} of ${targets.size} and hold. It captures automatically."
    }

    private fun scheduleCapture() {
        handler.removeCallbacks(autoCapture)
        handler.postDelayed(autoCapture, 2000L)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private class TargetMarker(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(129, 140, 248)
            style = Paint.Style.STROKE
            strokeWidth = 5f * resources.displayMetrics.density
        }
        override fun onDraw(canvas: Canvas) {
            val centerX = width / 2f
            val centerY = height / 2f
            canvas.drawCircle(centerX, centerY, width * 0.34f, paint)
            paint.style = Paint.Style.FILL
            canvas.drawCircle(centerX, centerY, width * 0.10f, paint)
        }
    }
}
