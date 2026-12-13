package com.mustafayev.streetdrive

internal data class CarSpot(val x: Float, val z: Float, val name: String)

internal data class CarMotion(
    val x: Float,
    val z: Float,
    val heading: Float,
    val velocityX: Float,
    val velocityZ: Float
)

internal object GameRules {
    fun updateCarMotion(
        motion: CarMotion,
        throttle: Float,
        steering: Float,
        dt: Float,
        maxSpeed: Float
    ): CarMotion {
        if (dt <= 0f || maxSpeed <= 0f) return motion
        val throttleInput = throttle.coerceIn(-1f, 1f)
        val steeringInput = steering.coerceIn(-1f, 1f)
        val headingRadians = Math.toRadians(motion.heading.toDouble())
        val forwardX = kotlin.math.sin(headingRadians).toFloat()
        val forwardZ = -kotlin.math.cos(headingRadians).toFloat()
        var speed = motion.velocityX * forwardX + motion.velocityZ * forwardZ
        if (throttleInput != 0f) {
            speed += throttleInput * 10f * dt
        } else {
            speed = approachZero(speed, 2.2f * dt)
        }
        speed = speed.coerceIn(-maxSpeed * 0.42f, maxSpeed)

        val steeringScale = (kotlin.math.abs(speed) / 4f).coerceIn(0f, 1f)
        val reverseSteering = if (speed < 0f) -1f else 1f
        val heading = motion.heading +
            steeringInput * 76f * steeringScale * reverseSteering * dt
        val newHeading = Math.toRadians(heading.toDouble())
        val targetX = kotlin.math.sin(newHeading).toFloat() * speed
        val targetZ = -kotlin.math.cos(newHeading).toFloat() * speed
        val grip = (dt * (if (throttleInput == 0f) 5f else 3.5f)).coerceIn(0f, 1f)
        val velocityX = motion.velocityX + (targetX - motion.velocityX) * grip
        val velocityZ = motion.velocityZ + (targetZ - motion.velocityZ) * grip

        return CarMotion(
            x = motion.x + velocityX * dt,
            z = motion.z + velocityZ * dt,
            heading = heading,
            velocityX = velocityX,
            velocityZ = velocityZ
        )
    }

    fun normalizeStick(x: Float, y: Float, radius: Float): Pair<Float, Float> {
        if (radius <= 0f) return 0f to 0f
        val normalizedX = x / radius
        val normalizedY = y / radius
        val length = kotlin.math.sqrt(normalizedX * normalizedX + normalizedY * normalizedY)
        if (length <= 1f) return normalizedX to normalizedY
        return normalizedX / length to normalizedY / length
    }

    private fun approachZero(value: Float, amount: Float): Float = when {
        value > amount -> value - amount
        value < -amount -> value + amount
        else -> 0f
    }

    fun nearestCar(x: Float, z: Float, cars: List<CarSpot>, maxDistance: Float): Int? {
        var closestIndex: Int? = null
        var closestDistanceSquared = maxDistance * maxDistance
        cars.forEachIndexed { index, car ->
            val dx = car.x - x
            val dz = car.z - z
            val distanceSquared = dx * dx + dz * dz
            if (distanceSquared <= closestDistanceSquared) {
                closestDistanceSquared = distanceSquared
                closestIndex = index
            }
        }
        return closestIndex
    }
}
