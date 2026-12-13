package com.mustafayev.streetdrive

internal data class CarSpot(val x: Float, val z: Float, val name: String)

internal object GameRules {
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
