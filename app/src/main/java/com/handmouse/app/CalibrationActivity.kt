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
import kotlin.math.hypot

class CalibrationActivity : Activity() {
    private val targets = listOf(
        0.10f to 0.12f, 0.50f to 0.12f, 0.90f to 0.12f,
        0.10f to 0.45f, 0.50f to 0.45f, 0.90f to 0.45f,
        0.10f to 0.78f, 0.50f to 0.78f, 0.90f to 0.78f
    )
    private val points = mutableListOf<CalibrationPoint>()
    private val gazeSamples = mutableListOf<Pair<Float, Float>>()
    private lateinit var root: FrameLayout
    private lateinit var marker: TargetMarker
    private lateinit var prompt: TextView
    private var targetIndex = 0
    private var lastSampleTime = 0L
    private var settleUntil = 0L
    private val handler = Handler(Looper.getMainLooper())
    private val sampleTarget = Runnable { sampleGaze() }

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
            textSize = 20f
            gravity = Gravity.CENTER
            text = "Follow the dot with your eyes"
        }
        val instructions = TextView(this).apply {
            setTextColor(Color.LTGRAY)
            textSize = 15f
            gravity = Gravity.CENTER
            text = "Hold your gaze steady. Each point is sampled automatically. Keep your face still."
        }
        root.addView(prompt, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, dp(72), Gravity.TOP
        ))
        root.addView(marker, FrameLayout.LayoutParams(dp(48), dp(48)))
        root.addView(instructions, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        ).apply {
            leftMargin = dp(20)
            rightMargin = dp(20)
            bottomMargin = dp(24)
        })
        setContentView(root)
        root.post {
            placeTarget()
            beginSampling()
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(sampleTarget)
        getSharedPreferences(EyeControl.PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("calibrating", false)
            .apply()
        super.onDestroy()
    }

    private fun sampleGaze() {
        val prefs = getSharedPreferences(EyeControl.PREFS, Context.MODE_PRIVATE)
        val timestamp = prefs.getLong(EyeControl.GAZE_TIME, 0L)
        val age = SystemClock.elapsedRealtime() - timestamp
        if (age > 1000L) {
            prompt.text = "Waiting for the camera to see your face..."
            handler.postDelayed(sampleTarget, SAMPLE_INTERVAL_MS)
            return
        }
        if (SystemClock.elapsedRealtime() < settleUntil) {
            prompt.text = "Dot ${targetIndex + 1} of ${targets.size}: look at it and hold steady."
            handler.postDelayed(sampleTarget, SAMPLE_INTERVAL_MS)
            return
        }
        if (timestamp > lastSampleTime) {
            val x = prefs.getFloat(EyeControl.GAZE_X, Float.NaN)
            val y = prefs.getFloat(EyeControl.GAZE_Y, Float.NaN)
            if (x.isFinite() && y.isFinite()) {
                gazeSamples += x to y
                lastSampleTime = timestamp
            }
        }
        prompt.text = "Dot ${targetIndex + 1} of ${targets.size}: steady samples ${gazeSamples.size}/$SAMPLES_PER_TARGET"
        if (gazeSamples.size < SAMPLES_PER_TARGET) {
            handler.postDelayed(sampleTarget, SAMPLE_INTERVAL_MS)
            return
        }
        val gaze = EyeControl.stableGaze(gazeSamples)
        if (gaze == null) {
            gazeSamples.clear()
            settleUntil = SystemClock.elapsedRealtime() + RETRY_SETTLE_MS
            prompt.text = "Your gaze moved. Keep looking at the dot while it retries."
            handler.postDelayed(sampleTarget, SAMPLE_INTERVAL_MS)
            return
        }

        val location = IntArray(2)
        root.getLocationOnScreen(location)
        val target = targets[targetIndex]
        points += CalibrationPoint(
            gaze.first,
            gaze.second,
            (location[0] + root.width * target.first).toFloat(),
            (location[1] + root.height * target.second).toFloat()
        )
        targetIndex++
        if (targetIndex == targets.size) {
            val coefficients = EyeControl.fitCalibration(points)
            val maxError = hypot(
                resources.displayMetrics.widthPixels.toFloat(),
                resources.displayMetrics.heightPixels.toFloat()
            ) * MAX_CALIBRATION_ERROR_RATIO
            if (coefficients == null || EyeControl.calibrationRmse(points, coefficients) > maxError) {
                Toast.makeText(this, "Calibration was not consistent. Please try again with your face centered and steady.", Toast.LENGTH_LONG).show()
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
            beginSampling()
        }
    }

    private fun placeTarget() {
        if (!::root.isInitialized || root.width == 0) return
        val (x, y) = targets[targetIndex]
        marker.x = root.width * x - marker.width / 2f
        marker.y = root.height * y - marker.height / 2f
    }

    private fun beginSampling() {
        gazeSamples.clear()
        lastSampleTime = 0L
        settleUntil = SystemClock.elapsedRealtime() + SETTLE_TIME_MS
        handler.removeCallbacks(sampleTarget)
        handler.postDelayed(sampleTarget, SAMPLE_INTERVAL_MS)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private class TargetMarker(context: Context) : View(context) {
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(255, 213, 79)
            style = Paint.Style.STROKE
            strokeWidth = 4f * resources.displayMetrics.density
        }
        private val center = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        override fun onDraw(canvas: Canvas) {
            val centerX = width / 2f
            val centerY = height / 2f
            canvas.drawCircle(centerX, centerY, width * 0.38f, ring)
            canvas.drawCircle(centerX, centerY, width * 0.09f, center)
        }
    }

    companion object {
        private const val SAMPLES_PER_TARGET = 10
        private const val SAMPLE_INTERVAL_MS = 100L
        private const val SETTLE_TIME_MS = 700L
        private const val RETRY_SETTLE_MS = 500L
        private const val MAX_CALIBRATION_ERROR_RATIO = 0.18f
    }
}
