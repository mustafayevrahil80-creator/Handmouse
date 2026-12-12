package com.handmouse.hand

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.SystemClock
import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.ImageProcessingOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class HandCameraService : LifecycleService() {
    private lateinit var analyzerExecutor: ExecutorService
    private var landmarker: HandLandmarker? = null
    private var cameraProvider: ProcessCameraProvider? = null
    private var pinching = false
    private var lastAnalyzedAt = 0L
    private var lastStatusAt = 0L
    private var activeResolution = "unknown"

    override fun onCreate() {
        super.onCreate()
        analyzerExecutor = Executors.newSingleThreadExecutor()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: android.content.Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        startCamera()
        return START_STICKY
    }

    private fun startCamera() {
        try {
            val options = HandLandmarker.HandLandmarkerOptions.builder()
                .setBaseOptions(BaseOptions.builder().setModelAssetPath(MODEL_FILE).build())
                .setRunningMode(RunningMode.VIDEO)
                .setNumHands(1)
                .build()
            landmarker = HandLandmarker.createFromOptions(this, options)
            val providerFuture = ProcessCameraProvider.getInstance(this)
            providerFuture.addListener({
                try {
                    cameraProvider = providerFuture.get()
                    val resolutionSelector = ResolutionSelector.Builder()
                        .setResolutionStrategy(
                            ResolutionStrategy(
                                Size(1280, 720),
                                ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                            )
                        )
                        .build()
                    val analysis = ImageAnalysis.Builder()
                        .setResolutionSelector(resolutionSelector)
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                    analysis.setAnalyzer(analyzerExecutor, ::analyze)
                    cameraProvider?.unbindAll()
                    cameraProvider?.bindToLifecycle(this, CameraSelector.DEFAULT_FRONT_CAMERA, analysis)
                    setStatus("Show one open hand to the front camera.")
                } catch (error: Exception) {
                    setStatus("Could not start the front camera: ${error.message ?: "camera unavailable"}")
                    stopSelf()
                }
            }, androidx.core.content.ContextCompat.getMainExecutor(this))
        } catch (error: Exception) {
            setStatus("Could not load hand tracking: ${error.message ?: "model unavailable"}")
            stopSelf()
        }
    }

    private fun analyze(proxy: ImageProxy) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastAnalyzedAt < MIN_FRAME_INTERVAL_MS) {
            proxy.close()
            return
        }
        lastAnalyzedAt = now
        activeResolution = "${proxy.width}×${proxy.height}"
        try {
            val bitmap = proxy.toBitmap()
            try {
                val image = BitmapImageBuilder(bitmap).build()
                try {
                    analyzeImage(proxy, image, now)
                } finally {
                    image.close()
                }
            } finally {
                bitmap.recycle()
            }
        } catch (error: Exception) {
            setStatus("Hand tracking paused: ${error.message ?: "frame processing failed"}")
        } finally {
            proxy.close()
        }
    }

    private fun analyzeImage(
        proxy: ImageProxy,
        image: com.google.mediapipe.framework.image.MPImage,
        timestamp: Long
    ) {
        val result = landmarker?.detectForVideo(
            image,
            ImageProcessingOptions.builder()
                .setRotationDegrees(proxy.imageInfo.rotationDegrees)
                .build(),
            timestamp
        ) ?: return
        val landmarks = result.landmarks().firstOrNull()
        if (landmarks == null || landmarks.size < LANDMARK_COUNT) {
            pinching = false
            HandAccessibilityService.hidePointer()
            if (timestamp - lastStatusAt > STATUS_INTERVAL_MS) {
                lastStatusAt = timestamp
                setStatus("No hand detected at $activeResolution. Show an open hand to the camera.")
            }
            return
        }

        fun point(index: Int) = HandPoint(landmarks[index].x(), landmarks[index].y())
        val isPointing = HandControl.isIndexPointing(
            wrist = point(WRIST),
            indexMcp = point(INDEX_MCP),
            indexTip = point(INDEX_TIP),
            middleMcp = point(MIDDLE_MCP),
            middleTip = point(MIDDLE_TIP),
            ringMcp = point(RING_MCP),
            ringTip = point(RING_TIP),
            pinkyMcp = point(PINKY_MCP),
            pinkyTip = point(PINKY_TIP)
        )
        if (!isPointing) {
            pinching = false
            HandAccessibilityService.hidePointer()
            if (timestamp - lastStatusAt > STATUS_INTERVAL_MS) {
                lastStatusAt = timestamp
                setStatus("Show only your index finger to control the pointer.")
            }
            return
        }

        val palmIndices = intArrayOf(INDEX_MCP, MIDDLE_MCP, RING_MCP, PINKY_MCP)
        val palmCenter = HandPoint(
            palmIndices.sumOf { point(it).x.toDouble() }.toFloat() / palmIndices.size,
            palmIndices.sumOf { point(it).y.toDouble() }.toFloat() / palmIndices.size
        )
        val screenPoint = HandControl.mapToScreen(palmCenter)
        val pinchRatio = HandControl.pinchRatio(point(THUMB_TIP), point(INDEX_TIP), point(WRIST), point(MIDDLE_MCP))
        val wasPinching = pinching
        if (!pinching && HandControl.isPinching(pinchRatio)) {
            pinching = true
        } else if (pinching && pinchRatio > PINCH_RELEASE_THRESHOLD) {
            pinching = false
        }
        val clicked = pinching && !wasPinching
        HandAccessibilityService.updatePointer(screenPoint.x, screenPoint.y, clicked)

        if (timestamp - lastStatusAt > STATUS_INTERVAL_MS) {
            lastStatusAt = timestamp
            setStatus(
                if (pinching) "Pinch detected: left click. Release to click again. Camera: $activeResolution."
                else "Hand tracked at $activeResolution. Move your hand; pinch thumb and index finger to click."
            )
        }
    }

    private fun setStatus(message: String) {
        val prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getString(STATUS, null) == message) return
        prefs.edit().putString(STATUS, message).apply()
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Hand tracking", NotificationManager.IMPORTANCE_LOW)
        )
    }

    private fun buildNotification(): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Hand Mouse is tracking")
            .setContentText("Move your hand to move the pointer; pinch to click.")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setOngoing(true)
            .build()

    override fun onDestroy() {
        cameraProvider?.unbindAll()
        landmarker?.close()
        if (::analyzerExecutor.isInitialized) analyzerExecutor.shutdown()
        setStatus("Hand tracking stopped.")
        super.onDestroy()
    }

    companion object {
        private const val MODEL_FILE = "hand_landmarker.task"
        private const val PREFS = "hand_mouse"
        private const val STATUS = "status"
        private const val CHANNEL_ID = "hand_tracking"
        private const val NOTIFICATION_ID = 25
        private const val LANDMARK_COUNT = 21
        private const val WRIST = 0
        private const val THUMB_TIP = 4
        private const val INDEX_TIP = 8
        private const val MIDDLE_TIP = 12
        private const val RING_TIP = 16
        private const val PINKY_TIP = 20
        private const val INDEX_MCP = 5
        private const val MIDDLE_MCP = 9
        private const val RING_MCP = 13
        private const val PINKY_MCP = 17
        private const val PINCH_RELEASE_THRESHOLD = 0.48f
        private const val MIN_FRAME_INTERVAL_MS = 66L
        private const val STATUS_INTERVAL_MS = 1000L
    }
}
