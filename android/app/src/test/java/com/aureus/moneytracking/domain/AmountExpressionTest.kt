package com.aureus.moneytracking.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AmountExpressionTest {
    @Test fun keypadKeepsRawDigitsAndGroupsEachOperandForDisplay() {
        var raw = ""
        for (key in listOf("000", "1", "3", "000", "×", "+", "2", "5", "0", "0")) {
            raw = requireNotNull(AmountExpression.append(raw, key))
        }
        assertEquals("13000+2500", raw)
        assertEquals("13.000 + 2.500", AmountExpression.format(raw))
        assertEquals(15_500L, AmountExpression.evaluate(raw))
        assertEquals("13.000 + 250", AmountExpression.format(raw.dropLast(1)))
        assertEquals("13.000 +", AmountExpression.format(raw.dropLast(4)))
        assertNull(AmountExpression.evaluate(raw.dropLast(4)))
        assertEquals("0", AmountExpression.append("2+", "000")?.substringAfter('+'))
        assertEquals("1.000.000 − 2 × 50 ÷ 5", AmountExpression.format("1000000-2*50/5"))
    }

    @Test fun evaluatesWithPrecedenceAndExactIntermediateFractions() {
        for ((expression, expected) in listOf(
            " 100000 " to 100_000L, "00012" to 12L, "13000+2500×2" to 18_000L,
            "25000−5000−4000" to 16_000L, "60000/3/4" to 5_000L, "100-20*3+8" to 48L,
            "7÷3×3" to 7L, "1÷3+2÷3" to 1L, "1-2+3" to 2L,
            "999999999999999" to 999_999_999_999_999L,
            "999999999999999×999999999999999÷999999999999999" to 999_999_999_999_999L,
        )) {
            assertEquals(expression, expected, AmountExpression.evaluate(expression))
        }
    }

    @Test fun zeroRequiresExplicitOptInAndNeverMeansMissingOrInvalid() {
        for (raw in listOf("0", "000", "7−7", "2×0")) {
            assertNull(raw, AmountExpression.evaluate(raw))
            assertEquals(raw, 0L, AmountExpression.evaluate(raw, allowZero = true))
        }
        for (raw in listOf(
            "", " ", "−5", "+5", "5+", "3++7", "5÷−2", "1 2", "1.000", "1,000", "0.5",
            "1e3", "NaN", "Infinity", "12abc", "(3+1)", "3−5", "1/2", "0÷0", "2÷0×0",
            "1000000000000000", "999999999999999+1", "999999999999999×999999999999999",
            "9223372036854775808", "1+".repeat(64) + "1", "9".repeat(10_000),
        )) {
            assertNull(raw.take(80), AmountExpression.evaluate(raw, allowZero = true))
        }
    }

    @Test fun keypadRejectsBadKeysAndNeverTruncatesAnOverflowingEntry() {
        for (key in listOf("+", "−", "×", "÷", "", "00", "01", "1+2", ".", "9".repeat(1000))) {
            assertNull(key, AmountExpression.append("", key))
        }
        assertNull(AmountExpression.append("9999999999999", "000"))
        assertNull(AmountExpression.append("1+".repeat(64), "5"))
        assertEquals("100000000000000", AmountExpression.append("100000000000", "000"))
    }
}
