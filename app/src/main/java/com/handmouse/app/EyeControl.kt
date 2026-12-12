package com.handmouse.app

import android.content.Context
import android.graphics.PointF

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
}

internal data class CalibrationPoint(
    val gazeX: Float,
    val gazeY: Float,
    val screenX: Float,
    val screenY: Float
)
