package com.aureus.moneytracking.domain

import com.aureus.moneytracking.contract.*
import java.time.Instant
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import kotlinx.serialization.json.*

object BackupCodec {
    @Throws(BackupValidationException::class)
    fun decode(text: String): BackupPreview {
        val root = FinancialJson.parse(text).obj("backup")
        val version = root.required("version", "backup").text("backup.version")
        if (version !in setOf("2.0", "3.0", "4.0", "5.0", "6.0", BACKUP_VERSION)) {
            invalid("backup.version", "versi cadangan tidak didukung")
        }
        val exportDate = root.required("exportDate", "backup").text("backup.exportDate")
        if (wireInstant(CalendarDates.instant(exportDate, "backup.exportDate", false, ZoneOffset.UTC)) != exportDate) {
            invalid("backup.exportDate", "tanggal ekspor harus dalam UTC dengan tiga digit milidetik")
        }
        val decoder = LedgerJson(false, ZoneOffset.UTC)
        val snapshot = decoder.ledger(root, version.substringBefore('.').toInt(), counts = true)
        val warnings = buildList {
            when (version) {
                "2.0" -> add("Cadangan 2.0 hanya berisi transaksi. Pemulihan akan menghapus langganan, kategori khusus, dan notifikasi saat ini.")
                "3.0" -> add("Cadangan 3.0 belum menyimpan kategori atau notifikasi. Kategori kembali ke daftar bawaan.")
                "4.0" -> add("Cadangan 4.0 belum menyimpan notifikasi.")
                "5.0" -> add("Notifikasi lama diubah menjadi pengingat langganan.")
            }
            if (version != BACKUP_VERSION) {
                add("Semua transaksi dan langganan masuk ke akun Utama dengan saldo awal nol. Cadangan lama tidak menyimpan akun lain, favorit, anggaran, tanggal awal bulan, atau tema.")
            }
            decoder.notices.forEach { add("${it.path}: ${it.message}") }
            add("Pemulihan mengganti seluruh data saat ini dan mematikan pengiriman notifikasi.")
        }
        return BackupPreview(version, snapshot, immutable(warnings))
    }

    @Throws(BackupValidationException::class)
    fun encode(snapshot: LedgerSnapshot, exportedAt: Instant): String {
        val validated = FinancialJson.validateSnapshot(snapshot)
        val envelope = buildJsonObject {
            put("version", BACKUP_VERSION)
            put("exportDate", wireInstant(exportedAt.truncatedTo(ChronoUnit.MILLIS)))
            put("transactionCount", validated.transactions.size)
            put("subscriptionCount", validated.subscriptions.size)
            put("notificationCount", validated.notifications.size)
            put("accountCount", validated.accounts.size)
            put("templateCount", validated.templates.size)
            put("budgetCount", validated.budgets.size)
            FinancialJson.ledger(validated).forEach { (key, value) -> if (key != "version") put(key, value) }
        }
        val text = FinancialJson.stringify(envelope)
        if (decode(text).snapshot != validated) invalid("backup", "verifikasi ekspor gagal")
        return text
    }
}
