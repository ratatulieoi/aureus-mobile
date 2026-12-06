package com.aureus.moneytracking.domain

import com.aureus.moneytracking.contract.*
import java.time.Instant
import java.time.ZoneId
import kotlinx.serialization.json.*

object BackupCodec {
    @Throws(BackupValidationException::class)
    fun decode(text: String): BackupPreview {
        val root = FinancialJson.parse(text).obj("backup")
        val version = root.required("version", "backup").text("backup.version")
        if (version !in setOf("2.0", "3.0", "4.0", "5.0", "6.0")) invalid("backup.version", "versi harus 2.0 sampai 6.0")
        val number = version.substringBefore('.').toInt()
        val fields = mutableSetOf("version", "exportDate", "transactionCount", "transactions")
        if (number >= 3) fields += setOf("subscriptionCount", "subscriptions")
        if (number >= 4) fields += "categories"
        if (number >= 5) fields += setOf("notificationCount", "notifications", "notificationPreferences")
        root.only(fields, "backup")
        val exportDate = root.required("exportDate", "backup").text("backup.exportDate")
        if (wireInstant(CalendarDates.instant(exportDate, "backup.exportDate", false, ZoneId.of("UTC"))) != exportDate) invalid("backup.exportDate", "harus instant ISO kanonis dengan tiga digit milidetik")
        val decoder = LedgerJson(false, ZoneId.systemDefault())
        val snapshot = decoder.ledger(root, number, counts = true)
        val warnings = mutableListOf<String>()
        when (version) {
            "2.0" -> warnings += "Backup versi 2.0 hanya berisi transaksi. Langganan, kategori khusus, dan notifikasi saat ini akan dihapus jika pemulihan dilanjutkan."
            "3.0" -> warnings += "Backup versi 3.0 belum menyimpan kategori atau notifikasi. Kategori kembali ke daftar bawaan dan notifikasi dimatikan."
            "4.0" -> warnings += "Backup versi 4.0 belum menyimpan notifikasi. Notifikasi akan dimatikan setelah pemulihan."
            "5.0" -> warnings += "Notifikasi lama diubah menjadi pengingat langganan. Aturan yang tidak dapat diwakili dijelaskan di bawah."
        }
        warnings += decoder.notices.map { "${it.path}: ${it.message}" }
        warnings += "Pemulihan mengganti seluruh data saat ini. Pengiriman notifikasi akan dimatikan; aturan pengingat dalam backup tetap disimpan."
        return BackupPreview(version, snapshot, immutable(warnings))
    }

    @Throws(BackupValidationException::class)
    fun encode(snapshot: LedgerSnapshot, exportedAt: Instant): String {
        val validated = FinancialJson.validateSnapshot(snapshot.frozen())
        val ledger = FinancialJson.ledger(validated)
        val envelope = buildJsonObject {
            put("version", "6.0")
            put("exportDate", wireInstant(exportedAt.truncatedTo(java.time.temporal.ChronoUnit.MILLIS)))
            put("transactionCount", validated.transactions.size)
            put("subscriptionCount", validated.subscriptions.size)
            put("notificationCount", validated.notifications.size)
            ledger.forEach { (key, value) -> if (key != "version") put(key, value) }
        }
        val text = FinancialJson.stringify(envelope)
        if (decode(text).snapshot != validated) invalid("backup", "verifikasi ekspor gagal")
        return text
    }
}
