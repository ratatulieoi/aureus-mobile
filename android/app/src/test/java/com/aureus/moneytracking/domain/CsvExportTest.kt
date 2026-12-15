package com.aureus.moneytracking.domain

import com.aureus.moneytracking.contract.CategoryCatalog
import com.aureus.moneytracking.contract.LedgerSnapshot
import com.aureus.moneytracking.contract.LedgerSummary
import com.aureus.moneytracking.contract.MoneyAccount
import com.aureus.moneytracking.contract.NotificationPreferences
import com.aureus.moneytracking.contract.Transaction
import com.aureus.moneytracking.contract.TransactionType.*
import java.math.BigInteger
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CsvExportTest {
    private val jakarta = ZoneId.of("Asia/Jakarta")
    private val march = YearMonth.of(2026, 3)
    private val expense = Transaction("e", EXPENSE, 12_500, "Belanja", "Kopi", Instant.parse("2026-02-28T17:00:00Z"))
    private val transfer = Transaction(
        "t", TRANSFER, 100_000, "Transfer", "Tabungan", Instant.parse("2026-03-15T08:00:00Z"),
        toAccountId = "bank", fee = 250,
    )
    private val ledger = LedgerSnapshot(
        transactions = emptyList(), subscriptions = emptyList(), categories = CategoryCatalog(emptyList(), emptyList()),
        notifications = emptyList(), notificationPreferences = NotificationPreferences(false),
        accounts = listOf(MoneyAccount("main", "Utama", 5_000), MoneyAccount("bank", "Bank")), monthStartDay = 27,
    )

    @Test fun reportUsesTheLocalCalendarMonthAndChargesOnlyTheFeeOnce() {
        val income = Transaction("i", INCOME, 10_000, "Gaji", "Honor", Instant.parse("2026-03-31T16:59:59Z"), "bank")
        val previous = expense.copy(id = "before", date = expense.date.minusSeconds(1))
        val next = income.copy(id = "after", date = income.date.plusSeconds(1))
        val snapshot = ledger.copy(transactions = listOf(previous, expense, next, transfer, income))
        val csv = LedgerQueries.monthlyCsv(snapshot, march, jakarta)
        assertArrayEquals(byteArrayOf(0xef.toByte(), 0xbb.toByte(), 0xbf.toByte()), csv.encodeToByteArray().take(3).toByteArray())
        assertEquals(
            listOf(
                "\uFEFFLaporan Bulanan,Maret 2026", "", "Ringkasan", "Pemasukan,Rp 10.000",
                "Pengeluaran,Rp 12.750", "Saldo,'-Rp 2.750", "", "Detail Transaksi",
                "Tanggal,Jenis,Jumlah,Kategori,Keterangan,Akun,Akun tujuan,Biaya transfer",
                "31/3/2026,Pemasukan,Rp 10.000,Gaji,Honor,Bank,,",
                "15/3/2026,Transfer,Rp 100.000,Transfer,Tabungan,Utama,Bank,Rp 250",
                "1/3/2026,Pengeluaran,Rp 12.500,Belanja,Kopi,Utama,,",
            ).joinToString("\r\n"),
            csv,
        )
    }

    @Test fun quotesCsvDelimitersAfterNeutralizingEveryUntrustedColumn() {
        val snapshot = ledger.copy(
            transactions = listOf(
                expense.copy(category = "=SUM(1,2)", description = "teks \"kutip\"\rbaris\nlagi"),
                transfer.copy(description = "\t=HYPERLINK(\"https://example.invalid\")", fee = 0),
            ),
            accounts = listOf(MoneyAccount("main", "@Kas"), MoneyAccount("bank", "\u00a0+Bank, A")),
        )
        val csv = LedgerQueries.monthlyCsv(snapshot, march, jakarta)
        assertTrue(csv.contains("\"'\t=HYPERLINK(\"\"https://example.invalid\"\")\",'@Kas,\"'\u00a0+Bank, A\",Rp 0\r\n"))
        assertTrue(csv.endsWith("\"'=SUM(1,2)\",\"teks \"\"kutip\"\"\rbaris\nlagi\",'@Kas,,"))
    }

    @Test fun handlesFormulaPrefixesAfterSpacesControlsAndInvisibleCharacters() {
        for (prefix in listOf("=", "+", "-", "@", " =", "\t@", "\u00a0=", "\uFEFF-", "\u200B+", "\u0000=")) {
            val row = expense.copy(description = "${prefix}1+1")
            val csv = LedgerQueries.monthlyCsv(ledger.copy(transactions = listOf(row)), march, jakarta)
            assertTrue(prefix, csv.endsWith(",'${prefix}1+1,Utama,,"))
        }
        val row = expense.copy(description = "\r\n+1")
        val csv = LedgerQueries.monthlyCsv(ledger.copy(transactions = listOf(row)), march, jakarta)
        assertTrue(csv.endsWith(",\"'\r\n+1\",Utama,,"))
    }

    @Test fun preservesWholeRupiahBeyondLongAndDoesNotRequeryTheSuppliedRows() {
        val summary = LedgerSummary(BigInteger("9223372036854775809"), BigInteger.ZERO, emptyList())
        val row = expense.copy(amount = MAX_AMOUNT)
        val csv = CsvExport.monthly(march, listOf(row), ledger.accounts, summary, jakarta)
        assertTrue(csv.contains("Pemasukan,Rp 9.223.372.036.854.775.809\r\n"))
        assertTrue(csv.endsWith("1/3/2026,Pengeluaran,Rp 999.999.999.999.999,Belanja,Kopi,Utama,,"))
    }
}
