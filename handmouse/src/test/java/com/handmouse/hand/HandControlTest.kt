package com.handmouse.hand

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HandControlTest {
    @Test
    fun mapToScreenFollowsRequestedHorizontalAndVerticalDirections() {
        val left = HandControl.mapToScreen(HandPoint(0.1f, 0.5f))
        val right = HandControl.mapToScreen(HandPoint(0.9f, 0.5f))

        assertTrue(left.x < right.x)
        assertEquals(0.5f, HandControl.mapToScreen(HandPoint(0.5f, 0.5f)).x, 0.01f)
        assertEquals(1f, HandControl.mapToScreen(HandPoint(0.5f, 0.1f)).y, 0.01f)
        assertEquals(0f, HandControl.mapToScreen(HandPoint(0.5f, 0.9f)).y, 0.01f)
    }

    @Test
    fun pinchDetectionIsScaledToPalmSize() {
        val wrist = HandPoint(0.5f, 0.8f)
        val middleMcp = HandPoint(0.5f, 0.5f)
        val closePinch = HandControl.pinchRatio(
            HandPoint(0.49f, 0.3f),
            HandPoint(0.51f, 0.3f),
            wrist,
            middleMcp
        )
        val openFingers = HandControl.pinchRatio(
            HandPoint(0.3f, 0.3f),
            HandPoint(0.7f, 0.3f),
            wrist,
            middleMcp
        )

        assertTrue(HandControl.isPinching(closePinch))
        assertFalse(HandControl.isPinching(openFingers))
    }

    @Test
    fun pointerRequiresIndexFingerPointingWithOtherFingersCurled() {
        val wrist = HandPoint(0.5f, 0.8f)
        val indexMcp = HandPoint(0.5f, 0.6f)
        val middleMcp = HandPoint(0.6f, 0.6f)
        val ringMcp = HandPoint(0.7f, 0.6f)
        val pinkyMcp = HandPoint(0.8f, 0.6f)

        assertTrue(
            HandControl.isIndexPointing(
                wrist,
                indexMcp,
                HandPoint(0.5f, 0.3f),
                middleMcp,
                HandPoint(0.6f, 0.66f),
                ringMcp,
                HandPoint(0.7f, 0.66f),
                pinkyMcp,
                HandPoint(0.8f, 0.66f)
            )
        )
        assertFalse(
            HandControl.isIndexPointing(
                wrist,
                indexMcp,
                HandPoint(0.5f, 0.66f),
                middleMcp,
                HandPoint(0.6f, 0.66f),
                ringMcp,
                HandPoint(0.7f, 0.66f),
                pinkyMcp,
                HandPoint(0.8f, 0.66f)
            )
        )
    }
}
