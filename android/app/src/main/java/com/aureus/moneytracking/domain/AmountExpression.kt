package com.aureus.moneytracking.domain

import java.math.BigInteger

/** Keep raw keypad text in the draft. Grouping and spaces are display-only. */
object AmountExpression {
    private const val MAX_LENGTH = 128
    private const val OPERATORS = "+−×÷"
    private val tokens = Regex("[0-9]+|[$OPERATORS]")

    private fun normalize(text: String) = text.replace('-', '−').replace('*', '×').replace('/', '÷')

    /** A rejected key returns null. Backspace removes one raw character, even after 000. */
    fun append(raw: String, key: String): String? {
        if (raw.length > MAX_LENGTH || key.length !in 1..3) return null
        val input = normalize(raw)
        val token = normalize(key)
        if (token.length == 1 && token[0] in OPERATORS) {
            if (input.isEmpty()) return null
            if (input.last() in OPERATORS) return input.dropLast(1) + token
            return if (input.length < MAX_LENGTH) input + token else null
        }
        if (token != "000" && !(token.length == 1 && token[0] in '0'..'9')) return null
        val start = input.indexOfLast { it in OPERATORS } + 1
        val digits = (input.substring(start) + token).trimStart('0').ifEmpty { "0" }
        if (start + digits.length > MAX_LENGTH || (digits.toLongOrNull() ?: return null) > MAX_AMOUNT) return null
        return input.take(start) + digits
    }

    fun format(raw: String): String {
        if (raw.length > MAX_LENGTH) return raw
        return tokens.replace(normalize(raw)) {
            if (it.value[0] in OPERATORS) " ${it.value} "
            else it.value.reversed().chunked(3).joinToString(".").reversed()
        }.trimEnd()
    }

    // The input length bounds the products, so fractions need no rounding or reduction.
    private data class Fraction(val numerator: BigInteger, val denominator: BigInteger = BigInteger.ONE) {
        operator fun plus(other: Fraction) = Fraction(
            numerator * other.denominator + other.numerator * denominator,
            denominator * other.denominator,
        )
    }

    /** A complete expression must resolve to whole Rupiah within the ledger bounds. */
    fun evaluate(raw: String, allowZero: Boolean = false): Long? {
        if (raw.length > MAX_LENGTH) return null
        val input = normalize(raw.jsTrim())
        var sum = Fraction(BigInteger.ZERO)
        var term = sum
        var operator = '+'
        var index = 0
        while (true) {
            val start = index
            while (index < input.length && input[index] in '0'..'9') index++
            val operand = input.substring(start, index).toLongOrNull() ?: return null
            if (operand > MAX_AMOUNT) return null
            val value = operand.toBigInteger()
            when (operator) {
                '+', '−' -> {
                    sum += term
                    term = Fraction(if (operator == '+') value else -value)
                }
                '×' -> term = term.copy(numerator = term.numerator * value)
                '÷' -> {
                    if (operand == 0L) return null
                    term = term.copy(denominator = term.denominator * value)
                }
                else -> return null
            }
            if (index == input.length) break
            operator = input[index++]
        }
        val result = sum + term
        val (amount, remainder) = result.numerator.divideAndRemainder(result.denominator)
        if (remainder.signum() != 0 || amount.signum() < 0 || amount > MAX_AMOUNT.toBigInteger()) return null
        if (!allowZero && amount.signum() == 0) return null
        return amount.toLong()
    }
}
