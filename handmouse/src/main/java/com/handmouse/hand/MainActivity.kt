package com.handmouse.hand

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
                status.text = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .getString(STATUS, "Ready. Enable accessibility, then start hand tracking.")
                handler.postDelayed(this, 750L)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(15, 23, 42)
        window.navigationBarColor = Color.rgb(15, 23, 42)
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
            setBackgroundColor(Color.rgb(248, 250, 252))
        }
        val scroll = ScrollView(this).apply { addView(content) }
        content.addView(TextView(this).apply {
            text = "Hand Mouse"
            textSize = 30f
            setTextColor(Color.rgb(15, 23, 42))
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        content.addView(TextView(this).apply {
            text = "Show only your index finger to control the pointer. Move it left, right, up, or down. Pinch your thumb and index finger together to left-click."
            textSize = 17f
            setTextColor(Color.rgb(71, 85, 105))
            setPadding(0, dp(12), 0, dp(20))
        })
        status = TextView(this).apply {
            textSize = 15f
            setTextColor(Color.rgb(30, 41, 59))
            setPadding(dp(14), dp(14), dp(14), dp(14))
            setBackgroundColor(Color.rgb(226, 232, 240))
        }
        content.addView(status, matchWrap())
        addButton(content, "1. Enable pointer and click access") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        addButton(content, "2. Start hand tracking") { startTracking() }
        addButton(content, "Stop hand tracking") {
            stopService(Intent(this, HandCameraService::class.java))
            HandAccessibilityService.hidePointer()
        }
        content.addView(TextView(this).apply {
            text = "Position your phone so your hand is visible to the front camera. Point with your index finger and curl the other three fingers; the pointer hides when you open your hand. Pinching your thumb and index finger triggers one click; release before pinching again. Hand landmarks are processed on this phone."
            textSize = 14f
            setTextColor(Color.rgb(100, 116, 139))
            setPadding(0, dp(18), 0, 0)
        })
        return scroll
    }

    private fun startTracking() {
        if (!isAccessibilityEnabled()) {
            Toast.makeText(this, "Enable Hand Mouse in Accessibility settings, then return here.", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            return
        }
        if (checkSelfPermission(Manifest.permission.CAMERA) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.CAMERA), REQUEST_CAMERA)
            return
        }
        try {
            ContextCompat.startForegroundService(this, Intent(this, HandCameraService::class.java))
            setStatus("Starting the front camera and hand tracker…")
        } catch (error: Exception) {
            Toast.makeText(this, "Could not start hand tracking: ${error.message}", Toast.LENGTH_LONG).show()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, results)
        if (requestCode == REQUEST_CAMERA) {
            if (results.firstOrNull() == android.content.pm.PackageManager.PERMISSION_GRANTED) startTracking()
            else Toast.makeText(this, "Camera access is needed to track your hand.", Toast.LENGTH_LONG).show()
        }
    }

    private fun isAccessibilityEnabled(): Boolean {
        val manager = getSystemService(ACCESSIBILITY_SERVICE) as AccessibilityManager
        val expected = ComponentName(this, HandAccessibilityService::class.java)
        return manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .any {
                it.resolveInfo.serviceInfo.packageName == expected.packageName &&
                    it.resolveInfo.serviceInfo.name == expected.className
            }
    }

    private fun addButton(parent: LinearLayout, label: String, action: () -> Unit) {
        parent.addView(Button(this).apply {
            text = label
            setOnClickListener { action() }
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(10) })
    }

    private fun setStatus(message: String) {
        getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(STATUS, message).apply()
    }

    private fun matchWrap() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    )

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val PREFS = "hand_mouse"
        private const val STATUS = "status"
        private const val REQUEST_CAMERA = 51
    }
}
