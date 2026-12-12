package com.handmouse.hand

import kotlin.math.hypot

internal data class HandPoint(val x: Float, val y: Float)

internal object HandControl {
    fun mapToScreen(point: HandPoint): HandPoint {
        return HandPoint(
            ((point.x - EDGE_MARGIN) / ACTIVE_RANGE).coerceIn(0f, 1f),
            ((1f - point.y - EDGE_MARGIN) / ACTIVE_RANGE).coerceIn(0f, 1f)
        )
    }

    fun isIndexPointing(
        wrist: HandPoint,
        indexMcp: HandPoint,
        indexTip: HandPoint,
        middleMcp: HandPoint,
        middleTip: HandPoint,
        ringMcp: HandPoint,
        ringTip: HandPoint,
        pinkyMcp: HandPoint,
        pinkyTip: HandPoint
    ): Boolean {
        val indexBase = distance(wrist, indexMcp)
        if (indexBase < MIN_FINGER_BASE) return false
        val indexExtended = distance(wrist, indexTip) > indexBase * INDEX_EXTENSION_RATIO
        val otherFingersCurled =
            distance(wrist, middleTip) < distance(wrist, middleMcp) * CURLED_FINGER_RATIO &&
                distance(wrist, ringTip) < distance(wrist, ringMcp) * CURLED_FINGER_RATIO &&
                distance(wrist, pinkyTip) < distance(wrist, pinkyMcp) * CURLED_FINGER_RATIO
        return indexExtended && otherFingersCurled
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
    private const val MIN_FINGER_BASE = 0.04f
    private const val INDEX_EXTENSION_RATIO = 1.3f
    private const val CURLED_FINGER_RATIO = 1.2f
}
