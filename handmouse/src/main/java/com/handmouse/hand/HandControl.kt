package com.handmouse.hand

import kotlin.math.hypot

internal data class HandPoint(val x: Float, val y: Float)

internal object HandControl {
    fun mapToScreen(point: HandPoint): HandPoint {
        val mirroredX = 1f - point.x
        return HandPoint(
            ((mirroredX - EDGE_MARGIN) / ACTIVE_RANGE).coerceIn(0f, 1f),
            ((point.y - EDGE_MARGIN) / ACTIVE_RANGE).coerceIn(0f, 1f)
        )
    }

    fun pinchRatio(thumbTip: HandPoint, indexTip: HandPoint, wrist: HandPoint, middleMcp: HandPoint): Float {
        val palmSize = distance(wrist, middleMcp).coerceAtLeast(MIN_PALM_SIZE)
        return distance(thumbTip, indexTip) / palmSize
    }

    fun isPinching(ratio: Float): Boolean = ratio.isFinite() && ratio < PINCH_THRESHOLD

    private fun distance(first: HandPoint, second: HandPoint) =
        hypot(first.x - second.x, first.y - second.y)

    private const val EDGE_MARGIN = 0.12f
    private const val ACTIVE_RANGE = 0.76f
    private const val MIN_PALM_SIZE = 0.04f
    private const val PINCH_THRESHOLD = 0.32f
}
