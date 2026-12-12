package com.phonesimulator.app

internal object CalculatorMath {
    fun calculate(left: Double, right: Double, operation: String?): Double? {
        val result = when (operation) {
            "+" -> left + right
            "−" -> left - right
            "×" -> left * right
            "÷" -> if (right == 0.0) return null else left / right
            else -> right
        }
        return result.takeIf(Double::isFinite)
    }
}
