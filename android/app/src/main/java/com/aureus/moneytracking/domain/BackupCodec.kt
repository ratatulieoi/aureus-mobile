package com.aureus.moneytracking.domain

import com.aureus.moneytracking.contract.*
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlinx.serialization.json.*

object BackupCodec {
    @Throws(BackupValidationException::class)
    fun decode(text: String): BackupPreview {
        val root = FinancialJson.parse(text).obj("backup")
        val version = root.required("version", "backup").text("backup.version")
        if (version != BACKUP_VERSION) invalid("backup.version", "versi cadangan tidak didukung")
        val exportedAt = CalendarDates.instant(root.required("exportDate", "backup").text("backup.exportDate"), "backup.exportDate")
        val snapshot = LedgerJson.ledger(root, backup = true)
        val warnings = listOf("Pemulihan mengganti seluruh data saat ini dan menonaktifkan pengingat langganan.")
        return BackupPreview(version, snapshot, warnings, exportedAt)
    }

    @Throws(BackupValidationException::class)
    fun encode(snapshot: LedgerSnapshot, exportedAt: Instant): String {
        val validated = FinancialJson.validateSnapshot(snapshot)
        val envelope = buildJsonObject {
            put("version", BACKUP_VERSION)
            put("exportDate", wireInstant(exportedAt.truncatedTo(ChronoUnit.MILLIS)))
            put("transactionCount", validated.transactions.size)
            put("subscriptionCount", validated.subscriptions.size)
            put("notificationCount", 0) // Required by backup format 7.0.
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
