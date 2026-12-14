package com.handmouse.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EyeControlTest {
    @Test
    fun calibrationFitMapsNineGridPoints() {
        val points = (0..2).flatMap { row ->
            (0..2).map { column ->
                val gazeX = 0.3f + column * 0.2f
                val gazeY = 0.25f + row * 0.25f
                CalibrationPoint(
                    gazeX,
                    gazeY,
                    900f * gazeX + 80f * gazeY + 120f,
                    60f * gazeX + 1100f * gazeY + 90f
                )
            }
        }

        val coefficients = EyeControl.fitCalibration(points)

        assertNotNull(coefficients)
        assertEquals(0f, EyeControl.calibrationRmse(points, coefficients!!), 0.01f)
    }

    @Test
    fun calibrationFitRejectsDegenerateSamples() {
        val points = (0..5).map { index ->
            val gaze = index / 10f
            CalibrationPoint(gaze, gaze, index.toFloat(), index.toFloat())
        }

        assertNull(EyeControl.fitCalibration(points))
    }

    @Test
    fun stableGazeRejectsJitterAndReturnsMedianForSteadySamples() {
        val steady = (0..9).map { index ->
            (0.50f + (index % 2) * 0.002f) to (0.45f + (index % 2) * 0.003f)
        }
        val moving = (0..9).map { index ->
            (0.30f + index * 0.05f) to (0.30f + index * 0.04f)
        }

        assertNotNull(EyeControl.stableGaze(steady.take(6)))
        assertEquals(0.50f, EyeControl.stableGaze(steady)!!.first, 0.01f)
        assertNull(EyeControl.stableGaze(moving))
    }

    @Test
    fun smoothPointerIgnoresSmallJitterAndEasesTowardLargerMovements() {
        val still = EyeControl.smoothPointer(100f, 100f, 102f, 101f, 4f)
        assertEquals(100f, still.first, 0f)
        assertEquals(100f, still.second, 0f)

        val moving = EyeControl.smoothPointer(100f, 100f, 200f, 150f, 4f)
        assertTrue(moving.first > 100f && moving.first < 200f)
        assertTrue(moving.second > 100f && moving.second < 150f)
    }

    @Test
    fun smoothPointerIgnoresNonFiniteTargets() {
        val result = EyeControl.smoothPointer(100f, 100f, Float.NaN, 200f, 4f)

        assertEquals(100f, result.first, 0f)
        assertEquals(100f, result.second, 0f)
    }

    @Test
    fun repeatedPointerEasingConvergesWithoutOvershooting() {
        var x = 0f
        var y = 0f
        repeat(30) {
            val next = EyeControl.smoothPointer(x, y, 300f, 200f, 0f)
            assertTrue(next.first >= x && next.first <= 300f)
            assertTrue(next.second >= y && next.second <= 200f)
            x = next.first
            y = next.second
        }

        assertEquals(300f, x, 1f)
        assertEquals(200f, y, 1f)
    }
}
