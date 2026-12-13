package com.mustafayev.streetdrive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
}
