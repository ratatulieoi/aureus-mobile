package com.aureus.moneytracking.domain

import com.aureus.moneytracking.contract.VoiceFields
import java.math.BigDecimal
import java.text.Normalizer
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

/** Speech proposes editable fields. It never selects the date, account, type, or category. */
object VoiceParser {
    private fun pattern(value: String) = Regex(value, RegexOption.IGNORE_CASE)

    private val relativeDays = mapOf(
        "kemarin lusa" to -2L, "dua hari lalu" to -2L, "minggu lalu" to -7L,
        "hari ini" to 0L, "kemarin" to -1L, "besok" to 1L, "lusa" to 2L,
    )
    private val dates = pattern(
        """\b(?:${relativeDays.keys.joinToString("|")}|tanggal ([0-9]+)|([0-9]+) *hari(?: yang)? lalu|([0-9]+) *hari *(?:lagi|ke *depan))\b""",
    )
    private val slang = mapOf(
        "goceng" to 5_000L, "ceban" to 10_000L, "noban" to 20_000L,
        "goban" to 50_000L, "gocap" to 50_000L, "gopek" to 500L,
        "seceng" to 1_000L, "cepek" to 100L, "sejut" to 1_000_000L, "jigo" to 25_000L,
    )
    private val slangWords = pattern("""\b(?:${slang.keys.joinToString("|")})\b""")
    // Consume the whole amount once. An invalid scaled value must not become its bare number.
    private val numbers = pattern(
        """([+−-] *)?\b(rp\.? *)?([0-9]++(?:[.,][0-9]++)*+)(?: *(ribu|rb|k|juta|jt|buah|porsi|botol|gelas|buku|tiket|item|pcs?|lembar|kilogram|kg))?\b""",
    )
    private val grouped = Regex("""[0-9]{1,3}([.,])[0-9]{3}(?:\1[0-9]{3})*+""")
    private val shorthand = pattern("""\b(makan|nasi|kopi|parkir|bensin|ojek|angkot|geprek|es)\b""")
    private val filler = pattern("""\b(beli|bayar|untuk|dapat|dapet|terima|menerima|rp|rupiah|seharga|habis|keluar)\b""")

    private data class Amount(val range: IntRange, val value: Long, val priority: Int)

    fun parse(transcript: String, now: Instant, zone: ZoneId): VoiceFields {
        val text = Normalizer.normalize(transcript, Normalizer.Form.NFKC).replace(JS_SPACE, " ").jsTrim()
        if (text.isEmpty()) return VoiceFields(null, "", "Tidak ada ucapan. Isi formulir secara manual atau coba lagi.")

        val spokenDates = mutableListOf<MatchResult>()
        val words = dates.replace(text) {
            spokenDates += it
            " "
        }
        val amounts = mutableListOf<Amount>()
        for (match in slangWords.findAll(words)) {
            val value = slang[match.value.folded()] ?: continue
            amounts += Amount(match.range, value, 4)
        }
        for (match in numbers.findAll(words)) {
            val (sign, prefix, digits, unit) = match.destructured
            if (sign.isNotEmpty()) continue
            val scale = when (unit.folded()) {
                "juta", "jt" -> 6
                "ribu", "rb", "k" -> 3
                "" -> 0
                else -> continue // Explicit item count.
            }
            val value = rupiah(digits, scale) ?: continue
            if (value !in 1..MAX_AMOUNT) continue
            val priority = when {
                scale != 0 -> 3
                prefix.isNotEmpty() -> 2
                else -> 1
            }
            amounts += Amount(match.range, value, priority)
        }
        val priority = amounts.maxOfOrNull { it.priority }
        val chosen = amounts.singleOrNull { it.priority == priority }
        if (chosen == null) {
            val warning = if (amounts.isEmpty()) "Jumlah belum dikenali. Lengkapi jumlah secara manual."
                else "Ada lebih dari satu jumlah. Pilih jumlah secara manual."
            return VoiceFields(null, text, warning)
        }
        val amount = if (chosen.priority == 1 && chosen.value < 1_000 && shorthand.containsMatchIn(words)) {
            chosen.value * 1_000
        } else chosen.value
        val description = words.replaceRange(chosen.range, " ").replace(filler, " ").replace(JS_SPACE, " ").jsTrim()
            .replaceFirstChar { it.uppercase(INDONESIAN) }.ifEmpty { "Transaksi suara" }
        return VoiceFields(amount, description, dateWarning(spokenDates, now, zone))
    }

    private fun rupiah(digits: String, scale: Int): Long? {
        if (scale == 0) {
            return if (grouped.matches(digits)) digits.filter { it in '0'..'9' }.toLongOrNull()
                else digits.toLongOrNull()
        }
        // Bound arbitrary-precision work on untrusted recognition results.
        if (digits.length > 128) return null
        return try {
            BigDecimal(digits.replace(',', '.')).movePointRight(scale).longValueExact()
        } catch (_: ArithmeticException) {
            null
        } catch (_: NumberFormatException) {
            null
        }
    }

    private fun dateWarning(matches: List<MatchResult>, now: Instant, zone: ZoneId): String? {
        if (matches.isEmpty()) return null
        val date = matches.singleOrNull() ?: return "Ada lebih dari satu tanggal dalam ucapan. Tanggal formulir tidak diubah."
        val today = now.atZone(zone).toLocalDate()
        val (day, past, future) = date.destructured
        val valid = if (day.isNotEmpty()) {
            val number = day.toIntOrNull() ?: 0
            val month = YearMonth.from(today).minusMonths(if (number > today.dayOfMonth) 1L else 0L)
            month.isValidDay(number)
        } else {
            val offset = relativeDays[date.value.folded()] ?: past.toLongOrNull()?.unaryMinus() ?: future.toLongOrNull()
            if (offset == null || offset !in -3_650L..3_650L) {
                return "Rentang tanggal suara terlalu besar. Tanggal formulir tidak diubah."
            }
            CalendarDates.plus(today, offset) != null
        }
        return if (valid) "Tanggal dalam ucapan diabaikan. Periksa tanggal formulir."
            else "Tanggal suara tidak valid. Tanggal formulir tidak diubah."
    }
}
