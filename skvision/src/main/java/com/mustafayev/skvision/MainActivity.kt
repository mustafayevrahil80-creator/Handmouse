package com.mustafayev.skvision

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import android.text.InputFilter
import android.text.InputType
import org.json.JSONObject

class MainActivity : Activity() {
    private lateinit var codeInput: EditText
    private lateinit var status: TextView
    private lateinit var webView: WebView
    private lateinit var connectButton: Button

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(5, 7, 12)
        window.navigationBarColor = Color.rgb(5, 7, 12)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(14))
            setBackgroundColor(Color.rgb(5, 7, 12))
        }
        setContentView(content)

        content.addView(TextView(this).apply {
            text = "SK Vision Cast"
            textSize = 28f
            setTextColor(Color.rgb(244, 247, 255))
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }, wrap())
        content.addView(TextView(this).apply {
            text = "Enter the 4-digit code shown on the casting device."
            textSize = 15f
            setTextColor(Color.rgb(170, 180, 204))
            setPadding(0, dp(6), 0, dp(14))
        }, wrap())

        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        content.addView(controls, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        codeInput = EditText(this).apply {
            hint = "0000"
            setTextColor(Color.rgb(94, 224, 255))
            setHintTextColor(Color.rgb(80, 104, 120))
            textSize = 30f
            gravity = Gravity.CENTER
            inputType = InputType.TYPE_CLASS_NUMBER
            filters = arrayOf(InputFilter.LengthFilter(4))
            maxLines = 1
            setPadding(dp(8), dp(4), dp(8), dp(4))
            contentDescription = "Four digit cast code"
        }
        controls.addView(codeInput, LinearLayout.LayoutParams(0, dp(54), 1f))

        connectButton = Button(this).apply {
            text = "Connect"
            isEnabled = false
            setOnClickListener { connect() }
        }
        controls.addView(connectButton, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            dp(52)
        ).apply { marginStart = dp(10) })

        status = TextView(this).apply {
            text = "Loading secure connection…"
            textSize = 14f
            setTextColor(Color.rgb(159, 233, 255))
            setPadding(0, dp(10), 0, dp(10))
            contentDescription = "Casting connection status"
        }
        content.addView(status, wrap())

        webView = WebView(this).apply {
            setBackgroundColor(Color.BLACK)
            settings.javaScriptEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.allowFileAccess = true
            settings.allowContentAccess = false
            settings.allowFileAccessFromFileURLs = false
            settings.allowUniversalAccessFromFileURLs = false
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String) {
                    if (url == "file:///android_asset/receiver.html") {
                        connectButton.isEnabled = true
                    }
                }

                override fun shouldOverrideUrlLoading(
                    view: WebView,
                    url: String
                ): Boolean = !url.startsWith("file:///android_asset/")
            }
            addJavascriptInterface(CastBridge(), "CastBridge")
        }
        content.addView(webView, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            0,
            1f
        ))
        webView.loadUrl("file:///android_asset/receiver.html")
    }

    override fun onDestroy() {
        if (::webView.isInitialized) {
            webView.removeJavascriptInterface("CastBridge")
            webView.stopLoading()
            webView.destroy()
        }
        super.onDestroy()
    }

    private fun connect() {
        val code = codeInput.text.toString()
        if (!code.matches(Regex("\\d{4}"))) {
            Toast.makeText(this, "Enter the 4-digit code from the host.", Toast.LENGTH_SHORT).show()
            return
        }
        status.text = "Connecting to host…"
        webView.evaluateJavascript(
            "window.castReceiver && window.castReceiver.connect(${JSONObject.quote(code)})",
            null
        )
    }

    private inner class CastBridge {
        @JavascriptInterface
        fun onStatus(message: String) {
            runOnUiThread {
                if (::status.isInitialized) status.text = message
            }
        }
    }

    private fun wrap() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    )

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
