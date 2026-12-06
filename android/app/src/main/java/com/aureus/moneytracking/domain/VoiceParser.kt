package com.aureus.moneytracking.domain

import com.aureus.moneytracking.contract.VoiceFields
import java.math.BigDecimal
import java.text.Normalizer
import java.time.Instant
import java.time.ZoneId

/** Parses only form fields. Type, category, and the selected day remain the user's choices. */
object VoiceParser {
    private data class Span(val start: Int, val end: Int) {
        fun overlaps(other: Span) = start < other.end && other.start < end
    }
    private data class Amount(val span: Span, val value: Long, val priority: Int)
    private fun MatchResult.span() = Span(range.first, range.last + 1)
    private fun regex(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE)
    private val dateRules = listOf(
        "\\bkemarin lusa\\b" to -2L, "\\bdua hari lalu\\b" to -2L,
        "\\bminggu lalu\\b" to -7L, "\\bhari ini\\b" to 0L, "\\bkemarin\\b" to -1L,
        "\\bbesok\\b" to 1L, "\\blusa\\b" to 2L,
    )
    private val slang = listOf("goceng" to 5_000L, "ceban" to 10_000L, "noban" to 20_000L, "(?:goban|gocap)" to 50_000L,
        "gopek" to 500L, "seceng" to 1_000L, "cepek" to 100L, "sejut" to 1_000_000L, "jigo" to 25_000L)

    fun parse(transcript: String, now: Instant, zone: ZoneId): VoiceFields {
        val text = Normalizer.normalize(transcript, Normalizer.Form.NFKC).replace(JS_SPACE, " ").jsTrim()
        if (text.isEmpty()) return VoiceFields(null, "", "Tidak ada ucapan. Isi formulir secara manual atau coba lagi.")
        var warning: String? = null
        val dateSpans = mutableListOf<Span>()
        dateRules.forEach { (pattern, offset) -> regex(pattern).find(text)?.let { match ->
            if (CalendarDates.plus(now.atZone(zone).toLocalDate(), offset) == null) warning = "Tanggal suara tidak valid. Tanggal formulir tidak diubah."
            dateSpans += match.span()
        } }
        listOf("\\b([0-9]+)\\s*hari(?:\\s+yang)?\\s+lalu\\b", "\\b([0-9]+)\\s*hari\\s*(?:lagi|ke\\s*depan)\\b").forEach { pattern ->
            regex(pattern).find(text)?.let {
                dateSpans += it.span()
                val days = it.groupValues[1].toLongOrNull()
                if (days == null || days > 3_650) warning = "Rentang tanggal suara terlalu besar. Tanggal formulir tidak diubah."
            }
        }
        regex("\\btanggal\\s+([0-9]{1,2})\\b").find(text)?.let {
            dateSpans += it.span()
            val day = it.groupValues[1].toInt()
            val today = now.atZone(zone).toLocalDate()
            val month = java.time.YearMonth.from(today).let { month -> if (day > today.dayOfMonth) month.minusMonths(1) else month }
            if (day < 1 || day > month.lengthOfMonth()) warning = "Tanggal suara tidak valid. Tanggal formulir tidak diubah."
        }
        val distinctDates = dateSpans.sortedByDescending { it.end - it.start }.fold(mutableListOf<Span>()) { result, span ->
            if (result.none { it.overlaps(span) }) result += span
            result
        }
        if (distinctDates.size > 1) warning = "Ada lebih dari satu tanggal dalam ucapan. Tanggal formulir tidak diubah."
        else if (distinctDates.isNotEmpty() && warning == null) warning = "Tanggal dalam ucapan diabaikan. Periksa tanggal formulir."

        val excluded = distinctDates + regex("[+-][0-9]+(?:(?:\\.|,)[0-9]+)*").findAll(text).map { it.span() }.toList() +
            regex("\\b[0-9]+\\s*(?:buah|porsi|botol|gelas|buku|tiket|item|pcs?|lembar|kilogram|kg)\\b").findAll(text).map { it.span() }.toList()
        val amounts = mutableListOf<Amount>()
        fun collect(pattern: String, priority: Int, amount: (MatchResult) -> Long?) {
            regex(pattern).findAll(text).forEach { match ->
                val value = amount(match)
                if (value != null && value in 1..MAX_AMOUNT && excluded.none { it.overlaps(match.span()) }) amounts += Amount(match.span(), value, priority)
            }
        }
        slang.forEach { (word, value) -> collect("\\b$word\\b", 4) { value } }
        collect("\\b(?:rp\\.?\\s*)?([0-9]+(?:[.,][0-9]+)?)\\s*(ribu|rb|k|juta|jt)\\b", 3) {
            try {
                val multiplier = if (it.groupValues[2].folded() in setOf("juta", "jt")) 1_000_000L else 1_000L
                BigDecimal(it.groupValues[1].replace(',', '.')).multiply(BigDecimal.valueOf(multiplier)).longValueExact()
            } catch (_: ArithmeticException) { null } catch (_: NumberFormatException) { null }
        }
        collect("\\brp\\.?\\s*([0-9]+(?:(?:\\.|,)[0-9]+)*)\\b", 2) { grouped(it.groupValues[1]) }
        collect("\\b[0-9]+(?:(?:\\.|,)[0-9]+)*\\b", 1) { grouped(it.value) }
        val priority = amounts.maxOfOrNull { it.priority }
        val distinct = amounts.filter { it.priority == priority }.sortedByDescending { it.span.end - it.span.start }
            .fold(mutableListOf<Amount>()) { result, amount ->
                if (result.none { it.span.overlaps(amount.span) }) result += amount
                result
            }
        val chosen = distinct.singleOrNull()
        if (chosen == null) return VoiceFields(null, text, if (distinct.isEmpty()) "Jumlah belum dikenali. Lengkapi jumlah secara manual." else "Ada lebih dari satu jumlah. Pilih jumlah secara manual.")
        var amount = chosen.value
        if (chosen.priority == 1 && amount < 1_000 && regex("\\b(makan|nasi|kopi|parkir|bensin|ojek|angkot|geprek|es)\\b").containsMatchIn(text)) amount *= 1_000
        val chars = text.toCharArray()
        (distinctDates + chosen.span).forEach { span -> for (index in span.start until span.end) chars[index] = ' ' }
        val cleaned = String(chars).replace(regex("\\b(beli|bayar|untuk|dapat|dapet|terima|menerima|rp|rupiah|seharga|habis|keluar)\\b"), " ").replace(JS_SPACE, " ").jsTrim()
        val description = if (cleaned.isEmpty()) "Transaksi suara" else cleaned.take(1).uppercase(INDONESIAN) + cleaned.drop(1)
        return VoiceFields(amount, description, warning)
    }

    private fun grouped(token: String): Long? = when {
        Regex("[0-9]+").matches(token) -> token.toLongOrNull()
        Regex("[0-9]{1,3}(?:\\.[0-9]{3})+").matches(token) -> token.replace(".", "").toLongOrNull()
        Regex("[0-9]{1,3}(?:,[0-9]{3})+").matches(token) -> token.replace(",", "").toLongOrNull()
        else -> null
    }
}
