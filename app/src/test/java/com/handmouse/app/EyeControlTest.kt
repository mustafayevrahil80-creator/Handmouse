package com.handmouse.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
}
