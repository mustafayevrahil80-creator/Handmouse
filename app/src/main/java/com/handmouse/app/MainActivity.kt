package com.handmouse.app

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.ViewGroup
import android.view.accessibility.AccessibilityManager
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat

class MainActivity : android.app.Activity() {
    private lateinit var status: TextView
    private val handler = Handler(Looper.getMainLooper())
    private val refreshStatus = object : Runnable {
        override fun run() {
            if (::status.isInitialized) {
                val saved = getSharedPreferences(EyeControl.PREFS, Context.MODE_PRIVATE)
                status.text = saved.getString(EyeControl.STATUS, "Ready. Enable accessibility, then start eye tracking.")
                handler.postDelayed(this, 1000)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(17, 24, 39)
        window.navigationBarColor = Color.rgb(17, 24, 39)
        setContentView(createContent())
    }

    override fun onResume() {
        super.onResume()
        handler.removeCallbacks(refreshStatus)
        handler.post(refreshStatus)
    }

    override fun onPause() {
        handler.removeCallbacks(refreshStatus)
        super.onPause()
    }

    private fun createContent(): android.view.View {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(28), dp(24), dp(28))
            setBackgroundColor(Color.rgb(249, 250, 251))
        }
        val scroll = ScrollView(this).apply { addView(content) }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        header.addView(ImageView(this).apply {
            setImageResource(com.handmouse.app.R.drawable.ic_eye_mouse)
            contentDescription = "Eye Mouse logo"
        }, LinearLayout.LayoutParams(dp(56), dp(56)).apply {
            rightMargin = dp(14)
        })
        header.addView(TextView(this).apply {
            text = "Eye Mouse"
            textSize = 30f
            setTextColor(Color.rgb(17, 24, 39))
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        content.addView(header)
        content.addView(TextView(this).apply {
            text = "Look around to move the on-screen circle. Calibrate on nine dots for a pointer tuned to your eyes. Double-wink your left eye to tap. Accuracy depends on your camera, lighting, and keeping your head centered."
            textSize = 16f
            setTextColor(Color.rgb(75, 85, 99))
            setPadding(0, dp(12), 0, dp(20))
        })
        status = TextView(this).apply {
            textSize = 15f
            setTextColor(Color.rgb(31, 41, 55))
            setPadding(dp(14), dp(14), dp(14), dp(14))
            setBackgroundColor(Color.rgb(229, 231, 235))
        }
        content.addView(status, matchWrap())

        addButton(content, "1. Enable pointer and click access") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        addButton(content, "2. Start eye tracking") { startTracking() }
        addButton(content, "Calibrate gaze (9 points)") {
            if (isTracking() && isAccessibilityEnabled()) {
                startActivity(Intent(this, CalibrationActivity::class.java))
            } else {
                Toast.makeText(this, "Start tracking and enable accessibility first.", Toast.LENGTH_LONG).show()
            }
        }
        addButton(content, "Stop eye tracking") {
            stopService(Intent(this, CameraService::class.java))
            EyeAccessibilityService.hidePointer()
        }
        content.addView(TextView(this).apply {
            text = "Privacy: face landmarks are processed on this phone. No camera images or gaze history are uploaded or saved. Eye Mouse uses an Android accessibility service only to draw its pointer and perform taps."
            textSize = 14f
            setTextColor(Color.rgb(107, 114, 128))
            setPadding(0, dp(18), 0, 0)
        })
        return scroll
    }

    private fun startTracking() {
        if (!isAccessibilityEnabled()) {
            Toast.makeText(this, "Enable Eye Mouse in Accessibility settings, then return here.", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            return
        }
        if (checkSelfPermission(Manifest.permission.CAMERA) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.CAMERA), REQUEST_CAMERA)
            return
        }
        try {
            ContextCompat.startForegroundService(this, Intent(this, CameraService::class.java))
            getSharedPreferences(EyeControl.PREFS, Context.MODE_PRIVATE).edit()
                .putString(EyeControl.STATUS, "Starting camera and eye tracker…").apply()
        } catch (error: Exception) {
            Toast.makeText(this, "Could not start eye tracking: ${error.message}", Toast.LENGTH_LONG).show()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, results)
        if (requestCode == REQUEST_CAMERA) {
            if (results.firstOrNull() == android.content.pm.PackageManager.PERMISSION_GRANTED) startTracking()
            else Toast.makeText(this, "Camera access is needed to track eye movement.", Toast.LENGTH_LONG).show()
        }
    }

    private fun isTracking() =
        getSharedPreferences(EyeControl.PREFS, Context.MODE_PRIVATE).getLong(EyeControl.GAZE_TIME, 0L) >
            android.os.SystemClock.elapsedRealtime() - 3000L

    private fun isAccessibilityEnabled(): Boolean {
        val manager = getSystemService(ACCESSIBILITY_SERVICE) as AccessibilityManager
        val expected = ComponentName(this, EyeAccessibilityService::class.java)
        return manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .any { it.resolveInfo.serviceInfo.packageName == expected.packageName &&
                it.resolveInfo.serviceInfo.name == expected.className }
    }

    private fun addButton(parent: LinearLayout, label: String, action: () -> Unit) {
        parent.addView(Button(this).apply {
            text = label
            setOnClickListener { action() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(10)
        })
    }

    private fun matchWrap() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    )

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val REQUEST_CAMERA = 41
    }
}
