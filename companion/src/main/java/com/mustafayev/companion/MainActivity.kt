package com.mustafayev.companion

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.RectF
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.view.PreviewView
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.exifinterface.media.ExifInterface
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetector
import com.google.mlkit.vision.face.FaceDetectorOptions
import java.io.IOException
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {
    private lateinit var root: LinearLayout
    private lateinit var content: FrameLayout
    private lateinit var detector: FaceDetector
    private lateinit var cameraExecutor: ExecutorService
    private var selectedBitmap: Bitmap? = null
    private var selectedFaceBounds: RectF? = null
    private var cameraProvider: ProcessCameraProvider? = null
    private var cameraDots: FaceDotsView? = null
    private var cameraStatus: TextView? = null
    private var cameraPreview: PreviewView? = null
    private var avatarPortrait: TalkingPortraitView? = null
    private var chatInput: EditText? = null
    private var chatHistoryView: LinearLayout? = null
    private var chatStatus: TextView? = null
    private var apiKey = ""
    private var model = "gpt-4o-mini"
    private var endpoint = "https://api.openai.com/v1/chat/completions"
    private var textToSpeech: TextToSpeech? = null
    private var ttsReady = false
    private var refreshTtsOnResume = false
    private val chatMessages = mutableListOf<ChatMessage>()
    private val preferences by lazy { getSharedPreferences("companion_settings", MODE_PRIVATE) }

    private val photoPicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) confirmPhotoConsent(uri)
    }

    private val cameraPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) startCamera()
            else cameraStatus?.text = "Camera permission is needed for live face tracking."
        }

    private val speechInput = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                chatInput?.setText(spoken)
                sendMessage(spoken)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        endpoint = preferences.getString(KEY_ENDPOINT, endpoint) ?: endpoint
        model = preferences.getString(KEY_MODEL, model) ?: model
        cameraExecutor = Executors.newSingleThreadExecutor()
        detector = FaceDetection.getClient(
            FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .setContourMode(FaceDetectorOptions.CONTOUR_MODE_ALL)
                .build()
        )
        initializeTextToSpeech()
        buildShell()
        showPhotoTab()
    }

    override fun onResume() {
        super.onResume()
        if (refreshTtsOnResume) {
            refreshTtsOnResume = false
            textToSpeech?.shutdown()
            initializeTextToSpeech()
        }
    }

    override fun onStop() {
        stopCamera()
        super.onStop()
    }

    override fun onDestroy() {
        stopCamera()
        detector.close()
        cameraExecutor.shutdown()
        textToSpeech?.shutdown()
        apiKey = ""
        super.onDestroy()
    }

    private fun buildShell() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(246, 247, 251))
        }
        setContentView(root)
        content = FrameLayout(this)
        root.addView(content, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        val navigation = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(8), dp(6), dp(8), dp(6))
            setBackgroundColor(Color.WHITE)
        }
        listOf(
            "Photo" to ::showPhotoTab,
            "Camera" to ::showCameraTab,
            "AI Chat" to ::showChatTab
        ).forEach { (label, action) ->
            navigation.addView(button(label, action), LinearLayout.LayoutParams(0, dp(52), 1f))
        }
        root.addView(navigation)
    }

    private fun showPhotoTab() {
        stopCamera()
        avatarPortrait = null
        content.removeAllViews()
        val page = pageColumn()
        content.addView(page)
        page.addView(title("Photo landmarks"))
        page.addView(body("Choose a photo you own or have permission to use. Face detection stays on this phone."))
        val frame = FrameLayout(this).apply {
            setBackgroundColor(Color.rgb(226, 231, 240))
        }
        page.addView(frame, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ).apply {
            topMargin = dp(14)
            bottomMargin = dp(12)
        })
        val image = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.rgb(226, 231, 240))
            selectedBitmap?.let(::setImageBitmap)
        }
        frame.addView(image, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        val dots = FaceDotsView(this)
        frame.addView(dots, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        selectedBitmap?.let { bitmap ->
            val points = currentPhotoPoints
            dots.setLandmarks(points, bitmap.width.toFloat(), bitmap.height.toFloat())
        }
        if (selectedBitmap == null) {
            frame.addView(TextView(this).apply {
                text = "No photo selected"
                gravity = Gravity.CENTER
                setTextColor(Color.DKGRAY)
                textSize = 18f
            }, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            ))
        }
        page.addView(button("Choose a photo") { photoPicker.launch("image/*") })
        page.addView(body(
            "Dots mark facial landmarks. Chat can add a labeled mouth effect with a generic voice; " +
                "it is not the person's real voice or an endorsement."
        ))
    }

    private var currentPhotoPoints: List<Pair<Float, Float>> = emptyList()

    private fun confirmPhotoConsent(uri: android.net.Uri) {
        AlertDialog.Builder(this)
            .setTitle("Photo permission")
            .setMessage(
                "Only continue if this is your photo or you have permission to use it. " +
                    "The app may overlay a labeled synthetic mouth animation with a generic device voice; " +
                    "it does not copy the pictured person's voice."
            )
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Continue") { _, _ -> loadAndDetectPhoto(uri) }
            .show()
    }

    private fun loadAndDetectPhoto(uri: android.net.Uri) {
        cameraExecutor.execute {
            try {
                val bitmap = contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream)
                }
                    ?: throw IOException("Could not read the selected photo.")
                val oriented = orientBitmap(uri, bitmap)
                runOnUiThread {
                    selectedBitmap = oriented
                    selectedFaceBounds = null
                    currentPhotoPoints = emptyList()
                    showPhotoTab()
                    Toast.makeText(this, "Detecting face landmarks…", Toast.LENGTH_SHORT).show()
                }
                detector.process(InputImage.fromBitmap(oriented, 0))
                    .addOnSuccessListener { faces ->
                        currentPhotoPoints = faces.flatMap(::landmarkPoints)
                        selectedFaceBounds = faces.firstOrNull()?.boundingBox?.let(::RectF)
                        runOnUiThread {
                            if (selectedBitmap === oriented) {
                                showPhotoTab()
                                val message = if (currentPhotoPoints.isEmpty()) {
                                    "No face landmarks found. Try a clear, front-facing photo."
                                } else {
                                    "Found ${currentPhotoPoints.size} face landmarks."
                                }
                                Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                    .addOnFailureListener { error ->
                        runOnUiThread {
                            Toast.makeText(this, "Face detection failed: ${error.message}", Toast.LENGTH_LONG).show()
                        }
                    }
            } catch (error: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "Could not open photo: ${error.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun orientBitmap(uri: android.net.Uri, bitmap: Bitmap): Bitmap {
        val orientation = contentResolver.openInputStream(uri)?.use {
            ExifInterface(it).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        } ?: ExifInterface.ORIENTATION_NORMAL
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
        }
        if (matrix.isIdentity) return bitmap
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun showCameraTab() {
        stopCamera()
        avatarPortrait = null
        content.removeAllViews()
        val page = pageColumn()
        content.addView(page)
        page.addView(title("Live face tracking"))
        page.addView(body("Front-camera face landmarks are processed on-device. Nothing is recorded or sent to chat."))
        val frame = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        page.addView(frame, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ).apply {
            topMargin = dp(14)
            bottomMargin = dp(10)
        })
        cameraPreview = PreviewView(this).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
        frame.addView(cameraPreview, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        cameraDots = FaceDotsView(this)
        frame.addView(cameraDots, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        cameraStatus = body("Tap Start to enable the camera.")
        page.addView(cameraStatus)
        val controls = LinearLayout(this).apply { gravity = Gravity.CENTER }
        controls.addView(button("Start front camera") {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
            ) {
                startCamera()
            } else {
                cameraPermission.launch(Manifest.permission.CAMERA)
            }
        })
        controls.addView(button("Stop") {
            cameraProvider?.unbindAll()
            cameraProvider = null
            cameraDots?.setLandmarks(emptyList(), 0f, 0f)
            cameraStatus?.text = "Camera stopped."
        })
        page.addView(controls)
    }

    private fun startCamera() {
        val previewView = cameraPreview ?: return
        cameraStatus?.text = "Starting front camera…"
        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener({
            try {
                val provider = providerFuture.get()
                if (cameraPreview !== previewView || isFinishing || isDestroyed) return@addListener
                cameraProvider = provider
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analysis.setAnalyzer(cameraExecutor) { proxy ->
                    val mediaImage = proxy.image
                    if (mediaImage == null) {
                        proxy.close()
                    } else {
                        val rotation = proxy.imageInfo.rotationDegrees
                        val sourceWidth = if (rotation == 90 || rotation == 270) {
                            proxy.height.toFloat()
                        } else {
                            proxy.width.toFloat()
                        }
                        val sourceHeight = if (rotation == 90 || rotation == 270) {
                            proxy.width.toFloat()
                        } else {
                            proxy.height.toFloat()
                        }
                        val task = detector.process(InputImage.fromMediaImage(mediaImage, rotation))
                        task.addOnSuccessListener { faces ->
                            val points = faces.flatMap(::landmarkPoints)
                            runOnUiThread {
                                if (cameraPreview === previewView) {
                                    cameraDots?.setLandmarks(
                                        points, sourceWidth, sourceHeight,
                                        centerCrop = true, mirrorX = true
                                    )
                                    cameraStatus?.text = if (points.isEmpty()) {
                                        "Looking for a face…"
                                    } else {
                                        "Tracking ${faces.size} face."
                                    }
                                }
                            }
                        }
                        task.addOnFailureListener { error ->
                            runOnUiThread {
                                cameraStatus?.text = "Face tracking failed: ${error.message}"
                            }
                        }
                        task.addOnCompleteListener { proxy.close() }
                    }
                }
                provider.unbindAll()
                provider.bindToLifecycle(
                    this, CameraSelector.DEFAULT_FRONT_CAMERA, preview, analysis
                )
                cameraStatus?.text = "Camera is on. Face points stay on this device."
            } catch (error: Exception) {
                cameraStatus?.text = "Could not start camera: ${error.message}"
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun stopCamera() {
        cameraProvider?.unbindAll()
        cameraProvider = null
        cameraPreview = null
        cameraDots = null
        cameraStatus = null
    }

    private fun showChatTab() {
        stopCamera()
        avatarPortrait = null
        content.removeAllViews()
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(8))
        }
        content.addView(page)
        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(title("AI Companion"), LinearLayout.LayoutParams(0, dp(48), 1f))
        header.addView(button("Settings") { showChatSettings() })
        page.addView(header)
        page.addView(body("Synthetic companion. The photo is not the person speaking."))
        val portraitBitmap = selectedBitmap
        val portraitBounds = selectedFaceBounds
        if (portraitBitmap != null && portraitBounds != null) {
            val portraitFrame = FrameLayout(this).apply {
                setBackgroundColor(Color.rgb(226, 231, 240))
            }
            val portrait = TalkingPortraitView(this).apply {
                setPortrait(portraitBitmap, portraitBounds)
            }
            avatarPortrait = portrait
            portraitFrame.addView(portrait, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            ))
            portraitFrame.addView(TextView(this).apply {
                text = "AI-GENERATED MOUTH ANIMATION"
                textSize = 10f
                setTextColor(Color.WHITE)
                setPadding(dp(8), dp(5), dp(8), dp(5))
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(Color.argb(190, 25, 31, 45))
                    cornerRadius = dp(8).toFloat()
                }
            }, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.START
            ).apply {
                setMargins(dp(8), dp(8), dp(8), dp(8))
            })
            page.addView(portraitFrame, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(190)
            ).apply { topMargin = dp(8) })
            page.addView(body("A simple mouth animation on a still photo—not a live or realistic video."))
        }
        val scroll = ScrollView(this)
        chatHistoryView = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(10), 0, dp(10))
        }
        scroll.addView(chatHistoryView)
        page.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        chatMessages.forEach(::addChatBubble)
        chatStatus = body(if (apiKey.isBlank()) {
            "Offline voice mode is ready; replies are basic, not generative AI. Add your own provider key in Settings for open-ended AI."
        } else {
            "AI provider connected. Photos and camera frames are not sent to chat."
        })
        page.addView(chatStatus)
        val composer = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
        }
        chatInput = EditText(this).apply {
            hint = "Message your AI companion"
            maxLines = 4
            setTextColor(Color.rgb(25, 30, 42))
            setHintTextColor(Color.GRAY)
        }
        composer.addView(chatInput, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        composer.addView(button("Mic") { startSpeechInput() })
        composer.addView(button("Send") { sendMessage(chatInput?.text?.toString().orEmpty()) })
        page.addView(composer)
    }

    private fun showChatSettings() {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), 0)
        }
        val endpointInput = EditText(this).apply {
            hint = "HTTPS chat-completions endpoint"
            setSingleLine()
            setText(endpoint)
        }
        val modelInput = EditText(this).apply {
            hint = "Model name"
            setSingleLine()
            setText(model)
        }
        val keyInput = EditText(this).apply {
            hint = "API key (not stored)"
            setSingleLine()
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            setText(apiKey)
        }
        layout.addView(endpointInput)
        layout.addView(modelInput)
        layout.addView(keyInput)
        AlertDialog.Builder(this)
            .setTitle("AI provider")
            .setMessage(
                "AI provider is optional: without a key, basic offline voice mode works. For open-ended AI, use a compatible HTTPS chat API; provider charges may apply. The key stays in memory and is cleared when you close the app. " +
                    "Voice input is handled by your installed speech-recognition service."
            )
            .setView(layout)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save") { _, _ ->
                try {
                    endpoint = ChatClient.validateEndpoint(endpointInput.text.toString())
                    model = modelInput.text.toString().trim()
                    require(model.isNotBlank()) { "Enter a model name." }
                    apiKey = keyInput.text.toString().trim()
                    preferences.edit()
                        .putString(KEY_ENDPOINT, endpoint)
                        .putString(KEY_MODEL, model)
                        .apply()
                    showChatTab()
                } catch (error: IllegalArgumentException) {
                    Toast.makeText(this, error.message, Toast.LENGTH_LONG).show()
                    showChatSettings()
                }
            }
            .show()
    }

    private fun sendMessage(text: String) {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) return
        val input = chatInput
        input?.setText("")
        chatMessages += ChatMessage("user", cleanText)
        addChatBubble(chatMessages.last())
        chatStatus?.text = if (apiKey.isBlank()) "Offline reply — limited conversation." else "Thinking…"
        if (apiKey.isBlank()) {
            cameraExecutor.execute {
                val response = OfflineReplies.answer(cleanText)
                runOnUiThread {
                    chatMessages += ChatMessage("assistant", response)
                    addChatBubble(chatMessages.last())
                    chatStatus?.text = "Offline reply. This is a basic responder, not generative AI."
                    speakReply(response)
                }
            }
            return
        }
        val history = chatMessages.toList()
        val currentEndpoint = endpoint
        val currentModel = model
        val currentKey = apiKey
        cameraExecutor.execute {
            try {
                val response = ChatClient.reply(currentEndpoint, currentKey, currentModel, history)
                runOnUiThread {
                    chatMessages += ChatMessage("assistant", response)
                    addChatBubble(chatMessages.last())
                    chatStatus?.text = "AI reply. Tap the reply to hear it spoken again."
                    speakReply(response)
                }
            } catch (error: Exception) {
                runOnUiThread {
                    chatStatus?.text = "Chat failed: ${error.message ?: "Check your provider settings and connection."}"
                }
            }
        }
    }

    private fun addChatBubble(message: ChatMessage) {
        val target = chatHistoryView ?: return
        val isUser = message.role == "user"
        val bubble = TextView(this).apply {
            text = (if (isUser) "You" else "AI") + "\n" + message.content +
                if (isUser) "" else "\n\nTap to speak"
            textSize = 15f
            setTextColor(if (isUser) Color.WHITE else Color.rgb(27, 35, 51))
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(if (isUser) Color.rgb(52, 94, 195) else Color.WHITE)
                cornerRadius = dp(18).toFloat()
            }
            if (!isUser) {
                setOnClickListener { speakReply(message.content) }
            }
        }
        target.addView(bubble, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dp(6)
            bottomMargin = dp(6)
            marginStart = if (isUser) dp(42) else 0
            marginEnd = if (isUser) 0 else dp(42)
        })
    }

    private fun startSpeechInput() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to your AI companion")
        }
        try {
            speechInput.launch(intent)
        } catch (_: android.content.ActivityNotFoundException) {
            chatStatus?.text = "Speech input isn't available on this device. You can type instead."
        }
    }

    private fun speakReply(text: String) {
        if (!ttsReady) {
            chatStatus?.text = "Android speech is not set up. Tap here to install or choose a voice."
            chatStatus?.setOnClickListener { showSpeechSetup() }
            showSpeechSetup()
            return
        }
        val result = textToSpeech?.speak(
            text,
            TextToSpeech.QUEUE_FLUSH,
            null,
            "companion-reply"
        )
        if (result == TextToSpeech.ERROR) {
            ttsReady = false
            avatarPortrait?.setSpeaking(false)
            chatStatus?.text = "Speech output failed. Tap here to set up Android text-to-speech."
            chatStatus?.setOnClickListener { showSpeechSetup() }
            showSpeechSetup()
        }
    }

    private fun initializeTextToSpeech() {
        ttsReady = false
        textToSpeech = TextToSpeech(this) { status ->
            runOnUiThread {
                val speech = textToSpeech ?: return@runOnUiThread
                if (status == TextToSpeech.SUCCESS) {
                    val localLanguage = speech.setLanguage(Locale.getDefault())
                    val languageStatus = if (
                        localLanguage == TextToSpeech.LANG_MISSING_DATA ||
                        localLanguage == TextToSpeech.LANG_NOT_SUPPORTED
                    ) {
                        speech.setLanguage(Locale.US)
                    } else {
                        localLanguage
                    }
                    ttsReady = languageStatus != TextToSpeech.LANG_MISSING_DATA &&
                        languageStatus != TextToSpeech.LANG_NOT_SUPPORTED
                    if (!ttsReady) {
                        chatStatus?.text = "No speech voice is installed. Tap here to set one up."
                        chatStatus?.setOnClickListener { showSpeechSetup() }
                    }
                } else {
                    chatStatus?.text = "Android speech engine failed to start. Tap here for setup options."
                    chatStatus?.setOnClickListener { showSpeechSetup() }
                }
            }
        }.also { speech ->
            speech.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    runOnUiThread { avatarPortrait?.setSpeaking(true) }
                }

                override fun onDone(utteranceId: String?) {
                    runOnUiThread { avatarPortrait?.setSpeaking(false) }
                }

                override fun onError(utteranceId: String?) {
                    runOnUiThread {
                        ttsReady = false
                        avatarPortrait?.setSpeaking(false)
                        chatStatus?.text = "Speech failed. Tap here to check installed voices."
                        chatStatus?.setOnClickListener { showSpeechSetup() }
                    }
                }
            })
        }
    }

    private fun showSpeechSetup() {
        AlertDialog.Builder(this)
            .setTitle("Set up speech")
            .setMessage(
                "Voice playback uses Android's text-to-speech engine. Install voice data or choose an engine in Android settings, then return and try again."
            )
            .setNegativeButton("Cancel", null)
            .setNeutralButton("Install voice data") { _, _ ->
                openSpeechSettings(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)
            }
            .setPositiveButton("Speech settings") { _, _ ->
                openSpeechSettings(Settings.ACTION_TEXT_TO_SPEECH_SETTINGS)
            }
            .show()
    }

    private fun openSpeechSettings(action: String) {
        try {
            startActivity(Intent(action))
            refreshTtsOnResume = true
        } catch (_: android.content.ActivityNotFoundException) {
            Toast.makeText(this, "No speech setup screen is available. Install a TTS engine from Play Store settings.", Toast.LENGTH_LONG).show()
        }
    }

    private fun landmarkPoints(face: Face): List<Pair<Float, Float>> =
        face.allContours.flatMap { contour ->
            contour.points.map { point -> point.x to point.y }
        }

    private fun pageColumn() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(16), dp(16), dp(10))
    }

    private fun title(value: String) = TextView(this).apply {
        text = value
        textSize = 25f
        setTextColor(Color.rgb(25, 31, 45))
        typeface = android.graphics.Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER_VERTICAL
    }

    private fun body(value: String) = TextView(this).apply {
        text = value
        textSize = 14f
        setTextColor(Color.rgb(88, 98, 116))
        setPadding(0, dp(5), 0, dp(5))
    }

    private fun button(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        setOnClickListener { action() }
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val KEY_ENDPOINT = "endpoint"
        private const val KEY_MODEL = "model"
    }
}
