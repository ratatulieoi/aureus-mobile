package com.aureus.moneytracking.domain

import com.aureus.moneytracking.contract.LedgerSnapshot
import com.aureus.moneytracking.contract.LedgerSummary
import com.aureus.moneytracking.contract.MoneyAccount
import com.aureus.moneytracking.contract.Transaction
import com.aureus.moneytracking.contract.TransactionType
import com.aureus.moneytracking.contract.UNCATEGORIZED
import java.text.NumberFormat
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter

object CsvExport {
    private val period = DateTimeFormatter.ofPattern("MMMM uuuu", INDONESIAN)
    private val date = DateTimeFormatter.ofPattern("d/M/uuuu", INDONESIAN)

    private val time = DateTimeFormatter.ofPattern("HH:mm", INDONESIAN)

    fun all(snapshot: LedgerSnapshot, zone: ZoneId): String = buildString {
        val names = snapshot.accounts.associate { it.id to it.name }
        append("\uFEFFTanggal,Waktu,Jenis,Jumlah (Rp),Kategori,Keterangan,Akun,Akun tujuan,Biaya transfer (Rp),ID")
        for (entry in snapshot.transactions.sortedByDescending { it.date }) {
            val local = entry.date.atZone(zone)
            append("\r\n")
            listOf(
                local.toLocalDate().toString(), time.format(local), kind(entry.type), entry.amount.toString(),
                entry.category ?: UNCATEGORIZED, entry.description, names.getValue(entry.accountId),
                entry.toAccountId?.let(names::getValue).orEmpty(), entry.fee.toString(), entry.id,
            ).joinTo(this, separator = ",", transform = ::escape)
        }
    }

    private fun kind(type: TransactionType) = when (type) {
        TransactionType.INCOME -> "Pemasukan"
        TransactionType.EXPENSE -> "Pengeluaran"
        TransactionType.TRANSFER -> "Transfer"
    }

    /** LedgerQueries supplies the rows in display order and counts each transfer fee once. */
    fun monthly(
        month: YearMonth,
        rows: List<Transaction>,
        accounts: List<MoneyAccount>,
        summary: LedgerSummary,
        zone: ZoneId,
    ): String = buildString {
        val names = accounts.associate { it.id to it.name }
        fun account(id: String) = requireNotNull(names[id]) { "Akun transaksi tidak ditemukan." }
        val numbers = NumberFormat.getIntegerInstance(INDONESIAN)
        fun rupiah(value: Number) = "Rp ${numbers.format(value)}"
        fun row(vararg cells: String) {
            if (isNotEmpty()) append("\r\n")
            cells.joinTo(this, separator = ",", transform = ::escape)
        }

        val net = summary.income - summary.expense
        row("\uFEFFLaporan Bulanan", period.format(month))
        row()
        row("Ringkasan")
        row("Pemasukan", rupiah(summary.income))
        row("Pengeluaran", rupiah(summary.expense))
        row("Saldo", (if (net.signum() < 0) "-" else "") + rupiah(net.abs()))
        row()
        row("Detail Transaksi")
        row("Tanggal", "Jenis", "Jumlah", "Kategori", "Keterangan", "Akun", "Akun tujuan", "Biaya transfer")
        for (entry in rows) {
            val transfer = entry.type == TransactionType.TRANSFER
            row(
                date.format(entry.date.atZone(zone)), kind(entry.type), rupiah(entry.amount), entry.category ?: UNCATEGORIZED, entry.description,
                account(entry.accountId), if (transfer) account(requireNotNull(entry.toAccountId)) else "",
                if (transfer) rupiah(entry.fee) else "",
            )
        }
    }

    private fun escape(text: String): String {
        val first = text.firstOrNull { !it.isWhitespace() && !it.isISOControl() && it.category != CharCategory.FORMAT }
        val value = when (first) {
            '=', '+', '-', '@' -> "'$text"
            else -> text
        }
        return if (value.any { it == ',' || it == '"' || it == '\r' || it == '\n' }) {
            "\"${value.replace("\"", "\"\"")}\""
        } else value
    }
}
