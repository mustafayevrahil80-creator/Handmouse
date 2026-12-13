package com.mustafayev.streetdrive

internal data class CarSpot(val x: Float, val z: Float, val name: String)

internal object GameRules {
    fun normalizeStick(x: Float, y: Float, radius: Float): Pair<Float, Float> {
        if (radius <= 0f) return 0f to 0f
        val normalizedX = x / radius
        val normalizedY = y / radius
        val length = kotlin.math.sqrt(normalizedX * normalizedX + normalizedY * normalizedY)
        if (length <= 1f) return normalizedX to normalizedY
        return normalizedX / length to normalizedY / length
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
