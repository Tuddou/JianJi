package com.zh.jianji.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BudgetMathTest {
    @Test
    fun remainingAndOver() {
        assertEquals(500L, BudgetMath.remainingCents(1000, 500))
        assertFalse(BudgetMath.isOver(1000, 1000))
        assertTrue(BudgetMath.isOver(1000, 1001))
        assertEquals(-1L, BudgetMath.remainingCents(1000, 1001))
    }

    @Test
    fun progressClampsAndHandlesZeroBudget() {
        assertEquals(0f, BudgetMath.progress(0, 100), 0.0001f)
        assertEquals(0.5f, BudgetMath.progress(1000, 500), 0.0001f)
        assertEquals(1f, BudgetMath.progress(1000, 2000), 0.0001f)
        assertEquals(1f, BudgetMath.progress(1000, 1000), 0.0001f)
    }
}
