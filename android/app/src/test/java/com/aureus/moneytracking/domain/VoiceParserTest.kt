package com.aureus.moneytracking.domain

import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceParserTest {
    private val now = Instant.parse("2026-03-15T03:30:00Z")
    private val zone = ZoneId.of("Asia/Jakarta")
    private fun parse(text: String) = VoiceParser.parse(text, now, zone)

    @Test fun recognizesIndonesianAmountsFromTheShippedParser() {
        for ((text, amount) in listOf(
            "Rp 100.000 beli baju" to 100_000L, "Rp 1.500.000 beli baju" to 1_500_000L,
            "Rp 50000 beli baju" to 50_000L, "beli baju 100.000" to 100_000L,
            "dapat bonus 2.5 juta" to 2_500_000L, "dapat bonus 2,5 juta" to 2_500_000L,
            "beli kopi 15,5 ribu" to 15_500L, "Rp 5 juta dari penjualan" to 5_000_000L,
            "parkir ceban" to 10_000L, "beli nasi 15 ribu" to 15_000L,
            "bayar sewa Rp.1,500,000" to 1_500_000L, "terima gaji 1,000001jt" to 1_000_001L,
            "makan 15" to 15_000L, "makan Rp15" to 15L, "beli baju 15" to 15L,
            "ojek 20RB" to 20_000L, "kopi 12k" to 12_000L, "bonus 999.999.999.999.999" to 999_999_999_999_999L,
        )) {
            assertEquals(text, amount, parse(text).amount)
        }
    }

    @Test fun understandsEachSlangAmountAndPrefersExplicitMoneyToBareNumbers() {
        for ((word, amount) in mapOf(
            "goceng" to 5_000L, "ceban" to 10_000L, "noban" to 20_000L, "goban" to 50_000L,
            "gocap" to 50_000L, "gopek" to 500L, "seceng" to 1_000L, "cepek" to 100L,
            "sejut" to 1_000_000L, "jigo" to 25_000L,
        )) {
            assertEquals(word, amount, parse("parkir $word").amount)
        }
        assertEquals(50_000L, parse("beli 2 kaus Rp50.000").amount)
        assertEquals(20_000L, parse("paket 3 bulan 20 ribu").amount)
    }

    @Test fun preservesDescriptionsAndIgnoresDatesAndItemCounts() {
        val normalized = parse("\uFEFF  beli\t nasi\u00a0１５   ribu rupiah  ")
        assertEquals(15_000L, normalized.amount)
        assertEquals("Nasi", normalized.description)
        assertNull(normalized.warning)
        assertEquals("Transaksi suara", parse("Rp 5.000").description)
        val books = parse("beli 2 buah buku harga 50000")
        assertEquals(50_000L, books.amount)
        assertEquals("2 buah buku harga", books.description)
        for (date in listOf("tanggal 5", "hari ini", "kemarin", "kemarin lusa", "dua hari lalu", "2 hari lalu",
            "2 hari yang lalu", "minggu lalu", "besok", "lusa", "3 hari lagi", "3 hari ke depan")) {
            val result = parse("$date beli buku 50 ribu")
            assertEquals(date, 50_000L, result.amount)
            assertEquals(date, "Buku", result.description)
            assertTrue(date, result.warning.orEmpty().contains("diabaikan"))
        }
    }

    @Test fun warnsOnAmbiguousAndImpossibleDatesWithoutReplacingTheChosenDay() {
        assertTrue(parse("tanggal 31 beli baju 50000").warning.orEmpty().contains("tidak valid"))
        val leap = VoiceParser.parse("tanggal 29 beli baju 50000", Instant.parse("2024-03-15T03:30:00Z"), zone)
        assertTrue(leap.warning.orEmpty().contains("diabaikan"))
        assertTrue(parse("3651 hari lalu beli baju 50000").warning.orEmpty().contains("terlalu besar"))
        val ambiguous = parse("kemarin atau tanggal 5 beli baju 50000")
        assertEquals(50_000L, ambiguous.amount)
        assertTrue(ambiguous.warning.orEmpty().contains("lebih dari satu tanggal"))
    }

    @Test fun requiresManualReviewForUnknownAmbiguousOrInvalidMoney() {
        for (text in listOf(
            "beli baju", "beli baju tanggal 5", "beli 2 porsi", "2 botol 3 kg", "beli baju 0",
            "beli baju -100", "beli baju +100", "parkir −5 ribu", "beli baju 1.5", "Rp 12.34",
            "1.000,000", "0,0001 ribu", "1,0000001 juta", "1000000000000000", "1000000000 juta",
            "beli baju ${"9".repeat(40)}", "beli baju 10000 dan sepatu 20000", "5 ribu dan 6 ribu", "goceng ceban",
        )) {
            val fields = parse(text)
            assertNull(text, fields.amount)
            assertEquals(text, text, fields.description)
            assertNotNull(text, fields.warning)
        }
        assertEquals("", parse("\t\uFEFF ").description)
        assertTrue(parse("10000 atau 20000").warning.orEmpty().contains("lebih dari satu jumlah"))
    }
}
