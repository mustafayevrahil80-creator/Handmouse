package com.mustafayev.streetdrive

import android.graphics.Color
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity

class GameActivity : ComponentActivity() {
    private lateinit var gameView: GLSurfaceView
    private lateinit var renderer: CityRenderer
    private lateinit var actionButton: Button
    private lateinit var status: TextView
    private var currentCharacter = "Mara"
    private var lookingAround = false
    private var lastLookX = 0f
    private var lastLookY = 0f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            )

        val root = FrameLayout(this)
        renderer = CityRenderer(
            onNearbyCarChanged = { label ->
                runOnUiThread {
                    if (::actionButton.isInitialized) {
                        actionButton.text = label ?: "GET IN"
                        actionButton.visibility = if (label == null) View.GONE else View.VISIBLE
                    }
                }
            },
            onCharacterChanged = { character ->
                runOnUiThread {
                    currentCharacter = character
                    if (::status.isInitialized) status.text = "$character  •  SUNSET DISTRICT"
                }
            }
        )
        gameView = GLSurfaceView(this).apply {
            setEGLContextClientVersion(2)
            preserveEGLContextOnPause = true
            setRenderer(renderer)
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        }
        root.addView(gameView, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))

        val overlay = FrameLayout(this)
        root.addView(overlay, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))
        addTopBar(overlay)
        addControls(overlay)
        overlay.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val inLookArea = event.x > view.width * 0.42f &&
                        event.y > dp(70) &&
                        event.y < view.height - dp(132)
                    if (inLookArea) {
                        lookingAround = true
                        lastLookX = event.x
                        lastLookY = event.y
                    }
                    inLookArea
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!lookingAround) return@setOnTouchListener false
                    val deltaX = event.x - lastLookX
                    val deltaY = event.y - lastLookY
                    lastLookX = event.x
                    lastLookY = event.y
                    renderer.dragCamera(deltaX, deltaY)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val wasLooking = lookingAround
                    lookingAround = false
                    wasLooking
                }
                else -> lookingAround
            }
        }
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        if (::gameView.isInitialized) gameView.onResume()
    }

    override fun onPause() {
        if (::gameView.isInitialized) gameView.onPause()
        renderer.forward = false
        renderer.backward = false
        renderer.turnLeft = false
        renderer.turnRight = false
        renderer.joystickX = 0f
        renderer.joystickY = 0f
        super.onPause()
    }

    private fun addTopBar(parent: FrameLayout) {
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(8))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.argb(150, 12, 19, 26))
                cornerRadius = dp(18).toFloat()
            }
        }
        status = TextView(this).apply {
            text = "$currentCharacter  •  SUNSET DISTRICT"
            textSize = 14f
            setTextColor(Color.WHITE)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        top.addView(status, LinearLayout.LayoutParams(0, dp(42), 1f))
        top.addView(gameButton("SWITCH") {
            renderer.requestedCharacterChange = true
        })
        actionButton = gameButton("GET IN") {
            renderer.requestedAction = true
        }.apply { visibility = View.GONE }
        top.addView(actionButton)
        parent.addView(top, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.CENTER_HORIZONTAL
        ).apply {
            topMargin = dp(12)
        })
    }

    private fun addControls(parent: FrameLayout) {
        val controlLayer = FrameLayout(this)
        parent.addView(controlLayer, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            dp(116),
            Gravity.BOTTOM
        ).apply {
            leftMargin = dp(16)
            rightMargin = dp(16)
            bottomMargin = dp(14)
        })

        controlLayer.addView(
            VirtualJoystick(this, onVectorChanged = { x, y ->
                renderer.joystickX = x
                renderer.joystickY = y
            }),
            FrameLayout.LayoutParams(dp(136), dp(116), Gravity.START or Gravity.BOTTOM)
        )

        val throttle = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        throttle.addView(holdButton("▲", "forward"), LinearLayout.LayoutParams(dp(70), dp(68)).apply {
            rightMargin = dp(8)
        })
        throttle.addView(holdButton("▼", "backward"), LinearLayout.LayoutParams(dp(70), dp(68)))
        controlLayer.addView(throttle, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.END or Gravity.BOTTOM
        ))
        val hint = TextView(this).apply {
            text = "JOYSTICK MOVE  •  SWIPE RIGHT TO LOOK"
            textSize = 10f
            setTextColor(Color.WHITE)
            setShadowLayer(3f, 0f, 1f, Color.BLACK)
        }
        controlLayer.addView(hint, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM
        ).apply {
            bottomMargin = dp(8)
        })
    }

    private fun holdButton(label: String, control: String) = gameButton(label) {}.apply {
        setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> setControl(control, true)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> setControl(control, false)
            }
            true
        }
    }

    private fun setControl(control: String, pressed: Boolean) {
        when (control) {
            "forward" -> renderer.forward = pressed
            "backward" -> renderer.backward = pressed
            "turnLeft" -> renderer.turnLeft = pressed
            "turnRight" -> renderer.turnRight = pressed
        }
    }

    private fun gameButton(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = true
        textSize = 12f
        setTextColor(Color.WHITE)
        background = android.graphics.drawable.GradientDrawable().apply {
            setColor(Color.argb(205, 20, 33, 42))
            cornerRadius = dp(16).toFloat()
            setStroke(dp(1), Color.argb(150, 190, 225, 214))
        }
        setPadding(dp(12), dp(4), dp(12), dp(4))
        setOnClickListener { action() }
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
