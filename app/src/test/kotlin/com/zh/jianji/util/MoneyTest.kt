package com.zh.jianji.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MoneyTest {
    @Test
    fun appendKey_buildsDecimalInputWithLimits() {
        assertEquals("1", Money.appendKey("0", "1"))
        assertEquals("0", Money.appendKey("0", "00"))
        assertEquals("500", Money.appendKey("5", "00"))
        assertEquals("12.56", Money.appendKey("12.", "567"))
        assertEquals("12.34", Money.appendKey("12.34", "5"))
        assertEquals("12.3", Money.appendKey("12.3", "."))
        assertEquals("9999999", Money.appendKey("9999999", "1"))
        assertEquals("0", Money.appendKey("12.5", "C"))
    }

    @Test
    fun backspace_removesLastCharAndFallsBackToZero() {
        assertEquals("12.3", Money.backspace("12.34"))
        assertEquals("0", Money.backspace("1"))
        assertEquals("0", Money.backspace("0"))
    }

    @Test
    fun parseKeypadInput_handlesDotsAndInvalidText() {
        assertEquals(1250L, Money.parseKeypadInput("12.5"))
        assertEquals(1200L, Money.parseKeypadInput("12."))
        assertEquals(1200L, Money.parseKeypadInput("12"))
        assertEquals(50L, Money.parseKeypadInput(".5"))
        assertEquals(0L, Money.parseKeypadInput("0"))
        assertEquals(0L, Money.parseKeypadInput(""))
    }

    @Test
    fun parseDecimalToCents_validatesFormat() {
        assertEquals(1234L, Money.parseDecimalToCents("12.34"))
        assertEquals(100L, Money.parseDecimalToCents("1"))
        assertEquals(0L, Money.parseDecimalToCents("0"))
        assertNull(Money.parseDecimalToCents("12.345"))
        assertNull(Money.parseDecimalToCents("abc"))
        assertNull(Money.parseDecimalToCents("-5"))
        assertEquals(-550L, Money.parseDecimalToCents("-5.5", allowNegative = true))
        assertEquals(123456L, Money.parseDecimalToCents("1,234.56"))
    }

    @Test
    fun centsToInput_trimsTrailingZeros() {
        assertEquals("12.5", Money.centsToInput(1250))
        assertEquals("12", Money.centsToInput(1200))
        assertEquals("12.34", Money.centsToInput(1234))
        assertEquals("0", Money.centsToInput(0))
        assertEquals("-5.5", Money.centsToInput(-550))
    }

    @Test
    fun format_groupsThousandsAndSigns() {
        assertEquals("¥1,234.50", Money.format(123450))
        assertEquals("-¥12.00", Money.format(-1200))
        assertEquals("12.50", Money.format(1250, withSymbol = false))
        assertEquals("0.00", Money.formatPlain(0))
    }
}
