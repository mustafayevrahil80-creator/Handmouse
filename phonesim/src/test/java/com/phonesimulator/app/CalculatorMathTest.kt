package com.phonesimulator.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CalculatorMathTest {
    @Test
    fun calculatesBasicOperations() {
        assertEquals(7.0, CalculatorMath.calculate(3.0, 4.0, "+")!!, 0.0)
        assertEquals(-1.0, CalculatorMath.calculate(3.0, 4.0, "−")!!, 0.0)
        assertEquals(12.0, CalculatorMath.calculate(3.0, 4.0, "×")!!, 0.0)
        assertEquals(0.75, CalculatorMath.calculate(3.0, 4.0, "÷")!!, 0.0)
    }

    @Test
    fun rejectsDivisionByZero() {
        assertNull(CalculatorMath.calculate(3.0, 0.0, "÷"))
    }
}
