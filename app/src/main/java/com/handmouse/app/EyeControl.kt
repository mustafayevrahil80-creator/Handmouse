package com.handmouse.app

import android.content.Context
import kotlin.math.hypot
import kotlin.math.sqrt

internal object EyeControl {
    const val PREFS = "eye_control"
    const val GAZE_X = "gaze_x"
    const val GAZE_Y = "gaze_y"
    const val GAZE_TIME = "gaze_time"
    const val STATUS = "status"

    fun calibration(context: Context): FloatArray? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean("calibrated", false)) return null
        val coefficients = floatArrayOf(
            prefs.getFloat("x0", 0f), prefs.getFloat("x1", 0f), prefs.getFloat("x2", 0f),
            prefs.getFloat("y0", 0f), prefs.getFloat("y1", 0f), prefs.getFloat("y2", 0f)
        )
        return coefficients.takeIf { it.all(Float::isFinite) }
    }

    fun fitCalibration(points: List<CalibrationPoint>): FloatArray? {
        if (points.size < 5) return null
        val normal = Array(3) { DoubleArray(3) }
        val xRight = DoubleArray(3)
        val yRight = DoubleArray(3)
        for (point in points) {
            val row = doubleArrayOf(point.gazeX.toDouble(), point.gazeY.toDouble(), 1.0)
            for (i in 0..2) {
                for (j in 0..2) normal[i][j] += row[i] * row[j]
                xRight[i] += row[i] * point.screenX
                yRight[i] += row[i] * point.screenY
            }
        }
        val x = solve(normal, xRight) ?: return null
        val y = solve(normal, yRight) ?: return null
        return (x + y).map(Double::toFloat).toFloatArray()
    }

    fun calibrationRmse(points: List<CalibrationPoint>, coefficients: FloatArray): Float {
        if (points.isEmpty() || coefficients.size != 6) return Float.POSITIVE_INFINITY
        val squaredError = points.sumOf { point ->
            val predictedX = coefficients[0] * point.gazeX + coefficients[1] * point.gazeY + coefficients[2]
            val predictedY = coefficients[3] * point.gazeX + coefficients[4] * point.gazeY + coefficients[5]
            val dx = predictedX - point.screenX
            val dy = predictedY - point.screenY
            (dx * dx + dy * dy).toDouble()
        }
        return sqrt((squaredError / points.size).toFloat())
    }

    fun stableGaze(samples: List<Pair<Float, Float>>): Pair<Float, Float>? {
        if (samples.size < MIN_STABLE_GAZE_SAMPLES ||
            samples.any { !it.first.isFinite() || !it.second.isFinite() }
        ) return null
        val centerX = samples.map { it.first }.sorted().let { it[it.size / 2] }
        val centerY = samples.map { it.second }.sorted().let { it[it.size / 2] }
        val deviationX = sqrt(samples.sumOf { ((it.first - centerX) * (it.first - centerX)).toDouble() } / samples.size)
        val deviationY = sqrt(samples.sumOf { ((it.second - centerY) * (it.second - centerY)).toDouble() } / samples.size)
        if (deviationX > MAX_CALIBRATION_JITTER || deviationY > MAX_CALIBRATION_JITTER) return null
        return centerX to centerY
    }

    fun smoothPointer(
        currentX: Float,
        currentY: Float,
        targetX: Float,
        targetY: Float,
        deadZone: Float
    ): Pair<Float, Float> {
        if (!targetX.isFinite() || !targetY.isFinite()) return currentX to currentY
        val distance = hypot(targetX - currentX, targetY - currentY)
        if (distance <= deadZone) return currentX to currentY
        val amount = (POINTER_SMOOTHING * (distance / (deadZone * 4f).coerceAtLeast(1f)))
            .coerceIn(POINTER_MIN_SMOOTHING, POINTER_SMOOTHING)
        return (currentX + (targetX - currentX) * amount) to
            (currentY + (targetY - currentY) * amount)
    }

    private fun solve(matrix: Array<DoubleArray>, values: DoubleArray): DoubleArray? {
        val augmented = Array(3) { row -> DoubleArray(4) { column ->
            if (column == 3) values[row] else matrix[row][column]
        } }
        for (column in 0..2) {
            val pivot = (column..2).maxByOrNull { kotlin.math.abs(augmented[it][column]) } ?: return null
            if (kotlin.math.abs(augmented[pivot][column]) < 1e-8) return null
            val swap = augmented[column]
            augmented[column] = augmented[pivot]
            augmented[pivot] = swap
            val divisor = augmented[column][column]
            for (j in column..3) augmented[column][j] /= divisor
            for (row in 0..2) {
                if (row == column) continue
                val factor = augmented[row][column]
                for (j in column..3) augmented[row][j] -= factor * augmented[column][j]
            }
        }
        return DoubleArray(3) { augmented[it][3] }
    }

    private const val MAX_CALIBRATION_JITTER = 0.035
    private const val MIN_STABLE_GAZE_SAMPLES = 6
    private const val POINTER_MIN_SMOOTHING = 0.16f
    private const val POINTER_SMOOTHING = 0.32f
}

internal data class CalibrationPoint(
    val gazeX: Float,
    val gazeY: Float,
    val screenX: Float,
    val screenY: Float
)
