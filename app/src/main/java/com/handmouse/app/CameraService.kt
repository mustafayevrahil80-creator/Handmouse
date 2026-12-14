package com.handmouse.app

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
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.ImageProcessingOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.abs

class CameraService : LifecycleService() {
    private lateinit var analyzerExecutor: ExecutorService
    private var landmarker: FaceLandmarker? = null
    private var cameraProvider: ProcessCameraProvider? = null
    private var previousLeftClosed = false
    private var previousRightClosed = false
    private var winkCount = 0
    private var firstWinkAt = 0L
    private var lastFrameAt = 0L
    private var lastAnalyzedAt = 0L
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
            val options = FaceLandmarker.FaceLandmarkerOptions.builder()
                .setBaseOptions(BaseOptions.builder().setModelAssetPath(MODEL_FILE).build())
                .setRunningMode(RunningMode.VIDEO)
                .setNumFaces(1)
                .setOutputFaceBlendshapes(true)
                .build()
            landmarker = FaceLandmarker.createFromOptions(this, options)
            val providerFuture = ProcessCameraProvider.getInstance(this)
            providerFuture.addListener({
                try {
                    cameraProvider = providerFuture.get()
                    val resolutionSelector = ResolutionSelector.Builder()
                        .setResolutionStrategy(
                            ResolutionStrategy(
                                Size(3840, 2160),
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
                    setStatus("Eye tracking is on. Look at the screen to move the pointer.")
                } catch (error: Exception) {
                    setStatus("Could not start the front camera: ${error.message ?: "camera unavailable"}")
                    stopSelf()
                }
            }, ContextCompatExecutor.main(this))
        } catch (error: Exception) {
            setStatus("Could not load eye tracking: ${error.message ?: "model unavailable"}")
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
                    analyzeImage(proxy, image)
                } finally {
                    image.close()
                }
            } finally {
                bitmap.recycle()
            }
        } catch (error: Exception) {
            setStatus("Eye tracking paused: ${error.message ?: "frame processing failed"}")
        } finally {
            proxy.close()
        }
    }

    private fun analyzeImage(proxy: ImageProxy, image: com.google.mediapipe.framework.image.MPImage) {
        try {
            val now = SystemClock.elapsedRealtime()
            val result = landmarker?.detectForVideo(
                image,
                ImageProcessingOptions.builder()
                    .setRotationDegrees(proxy.imageInfo.rotationDegrees)
                    .build(),
                now
            ) ?: return
            val landmarks = result.faceLandmarks().firstOrNull()
            if (landmarks == null || landmarks.size < 478) {
                setStatus("Front camera $activeResolution. No face found; center your face in good light.")
                previousLeftClosed = false
                previousRightClosed = false
                winkCount = 0
                return
            }
            val categories = result.faceBlendshapes().orElse(emptyList()).firstOrNull().orEmpty()
            val leftBlink = categories.firstOrNull { it.categoryName() == "eyeBlinkLeft" }?.score() ?: 0f
            val rightBlink = categories.firstOrNull { it.categoryName() == "eyeBlinkRight" }?.score() ?: 0f
            val leftClosed = leftBlink > 0.62f
            val rightClosed = rightBlink > 0.62f
            var click = false

            if (leftClosed && !previousLeftClosed && !rightClosed) {
                if (now - firstWinkAt > WINK_WINDOW_MS) winkCount = 0
                if (winkCount == 0) firstWinkAt = now
                winkCount++
                if (winkCount >= 2 && now - firstWinkAt <= WINK_WINDOW_MS) {
                    click = true
                    winkCount = 0
                }
            }
            if (leftClosed && rightClosed) winkCount = 0
            previousLeftClosed = leftClosed
            previousRightClosed = rightClosed

            val prefs = getSharedPreferences(EyeControl.PREFS, Context.MODE_PRIVATE)
            if (!leftClosed && !rightClosed) {
                val gaze = gazePoint(landmarks)
                prefs.edit()
                    .putFloat(EyeControl.GAZE_X, gaze.first)
                    .putFloat(EyeControl.GAZE_Y, gaze.second)
                    .putLong(EyeControl.GAZE_TIME, now)
                    .apply()
            }
            val gazeX = prefs.getFloat(EyeControl.GAZE_X, Float.NaN)
            val gazeY = prefs.getFloat(EyeControl.GAZE_Y, Float.NaN)
            if (gazeX.isFinite() && gazeY.isFinite()) {
                EyeAccessibilityService.updateGaze(gazeX, gazeY, click)
            }
            EyeAccessibilityService.updateGaze(gaze.first, gaze.second, click)
            if (now - lastFrameAt > 1000L) {
                lastFrameAt = now
                if (EyeControl.calibration(this) == null) {
                    setStatus("Face found at $activeResolution. Calibrate gaze to map the pointer to your screen.")
                } else {
                    setStatus(
                        if (click) "Left-eye double wink: tap."
                        else "Tracking at $activeResolution. Double-wink your left eye to tap."
                    )
                }
            }
        } catch (error: Exception) {
            setStatus("Eye tracking paused: ${error.message ?: "frame processing failed"}")
        }
    }

    private fun gazePoint(points: List<com.google.mediapipe.tasks.components.containers.NormalizedLandmark>): Pair<Float, Float> {
        fun ratio(iris: Int, outer: Int, inner: Int, upper: Int, lower: Int): Pair<Float, Float> {
            val irisPoint = points[iris]
            val first = points[outer]
            val second = points[inner]
            val top = points[upper]
            val bottom = points[lower]
            val width = abs(second.x() - first.x()).coerceAtLeast(0.001f)
            val height = abs(bottom.y() - top.y()).coerceAtLeast(0.001f)
            return ((irisPoint.x() - first.x()) / width) to ((irisPoint.y() - top.y()) / height)
        }
        val rightEye = ratio(468, 33, 133, 159, 145)
        val leftEye = ratio(473, 362, 263, 386, 374)
        return ((rightEye.first + leftEye.first) / 2f) to ((rightEye.second + leftEye.second) / 2f)
    }

    private fun setStatus(message: String) {
        val prefs = getSharedPreferences(EyeControl.PREFS, Context.MODE_PRIVATE)
        if (prefs.getString(EyeControl.STATUS, null) == message) return
        prefs.edit()
            .putString(EyeControl.STATUS, message)
            .apply()
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Eye tracking", NotificationManager.IMPORTANCE_LOW)
        )
    }

    private fun buildNotification(): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Eye Mouse is tracking")
            .setContentText("Look around to move the pointer; double-wink your left eye to tap.")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setOngoing(true)
            .build()

    override fun onDestroy() {
        cameraProvider?.unbindAll()
        landmarker?.close()
        if (::analyzerExecutor.isInitialized) analyzerExecutor.shutdown()
        getSharedPreferences(EyeControl.PREFS, Context.MODE_PRIVATE).edit()
            .putString(EyeControl.STATUS, "Eye tracking stopped.")
            .apply()
        super.onDestroy()
    }

    companion object {
        private const val MODEL_FILE = "face_landmarker.task"
        private const val CHANNEL_ID = "eye_tracking"
        private const val NOTIFICATION_ID = 24
        private const val WINK_WINDOW_MS = 1400L
        private const val MIN_FRAME_INTERVAL_MS = 66L
    }
}

private object ContextCompatExecutor {
    fun main(context: Context): java.util.concurrent.Executor =
        androidx.core.content.ContextCompat.getMainExecutor(context)
}
