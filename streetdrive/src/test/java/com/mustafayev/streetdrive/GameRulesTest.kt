package com.mustafayev.streetdrive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GameRulesTest {
    private val cars = listOf(
        CarSpot(0f, 0f, "Coupe"),
        CarSpot(10f, 0f, "SUV")
    )

    @Test
    fun findsNearestCarOnlyWithinInteractionRange() {
        assertEquals(0, GameRules.nearestCar(2f, 0f, cars, 3f))
        assertNull(GameRules.nearestCar(0f, 5f, cars, 3f))
    }

    @Test
    fun choosesClosestOfMultipleCars() {
        assertEquals(1, GameRules.nearestCar(8f, 0f, cars, 5f))
    }

    @Test
    fun joystickVectorIsClampedToUnitCircle() {
        val (x, y) = GameRules.normalizeStick(10f, 10f, 5f)
        assertEquals(1f, kotlin.math.sqrt(x * x + y * y), 0.0001f)
    }

    @Test
    fun stationaryCarDoesNotSpinFromSteeringInput() {
        val stopped = CarMotion(0f, 0f, 20f, 0f, 0f)
        val afterInput = GameRules.updateCarMotion(stopped, 0f, 1f, 0.1f, 18f)
        assertEquals(stopped.heading, afterInput.heading, 0f)
        assertEquals(0f, afterInput.x, 0f)
        assertEquals(0f, afterInput.z, 0f)
    }

    @Test
    fun throttleBuildsSpeedAndSteeringMakesAnArc() {
        var motion = CarMotion(0f, 0f, 0f, 0f, 0f)
        repeat(30) {
            motion = GameRules.updateCarMotion(motion, 1f, 0f, 0.05f, 18f)
        }
        val straightHeading = motion.heading
        repeat(20) {
            motion = GameRules.updateCarMotion(motion, 1f, 0.7f, 0.05f, 18f)
        }
        assertEquals(0f, straightHeading, 0f)
        assertTrue(motion.heading > 0f)
        assertTrue(motion.x > 0f)
        assertTrue(motion.z < 0f)
    }

    @Test
    fun carCoastsAndCanReverse() {
        val moving = CarMotion(0f, 0f, 0f, 0f, -8f)
        val coasting = GameRules.updateCarMotion(moving, 0f, 0f, 0.1f, 18f)
        val reversing = GameRules.updateCarMotion(moving, -1f, 0f, 0.1f, 18f)
        assertTrue(kotlin.math.abs(coasting.velocityZ) < kotlin.math.abs(moving.velocityZ))
        assertTrue(reversing.velocityZ > moving.velocityZ)
    }
}
