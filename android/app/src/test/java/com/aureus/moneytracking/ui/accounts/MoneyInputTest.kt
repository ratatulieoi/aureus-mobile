package com.aureus.moneytracking.ui.accounts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MoneyInputTest {
    @Test
    fun wholeRupiahKeepsItsExactValue() {
        assertEquals(15000L, moneyInput("15000"))
        assertEquals(15000L, moneyInput("00015000"))
        assertEquals(999999999999999L, moneyInput("999999999999999"))
        assertEquals(0L, moneyInput("0", allowZero = true))
        assertNull(moneyInput("0"))
    }

    @Test
    fun pastedFormattingAndOutOfRangeValuesAreRejected() {
        listOf("", " ", "15.000", "15,000", "15 000", "Rp15000", "-1", "1+2", "1.5", "١٥", "1000000000000000", "9".repeat(129))
            .forEach { assertNull(it, moneyInput(it, allowZero = true)) }
    }
}
