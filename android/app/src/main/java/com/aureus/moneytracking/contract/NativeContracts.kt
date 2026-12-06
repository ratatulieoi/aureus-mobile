package com.aureus.moneytracking.contract

import java.math.BigInteger
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlinx.coroutines.flow.StateFlow

enum class TransactionType { INCOME, EXPENSE }

data class Transaction(val id: String, val type: TransactionType, val amount: Long, val category: String, val description: String, val date: Instant)
data class TransactionDraft(val type: TransactionType, val amount: Long, val category: String, val description: String, val date: LocalDate)
data class CategoryCatalog(val income: List<String>, val expense: List<String>)
data class Subscription(val id: String, val name: String, val amount: Long, val startDate: LocalDate, val cycleDays: Int, val nextPaymentDate: LocalDate, val color: String)
data class AppNotification(val id: String, val title: String, val message: String, val daysBefore: Int, val time: String, val subscriptionIds: List<String>)
data class NotificationPreferences(val enabled: Boolean)
data class LedgerSnapshot(val transactions: List<Transaction>, val subscriptions: List<Subscription>, val categories: CategoryCatalog, val notifications: List<AppNotification>, val notificationPreferences: NotificationPreferences)
data class MigrationNotice(val path: String, val message: String)

sealed interface LedgerState {
    data object Loading : LedgerState
    data class MigrationReview(val source: String, val notices: List<MigrationNotice>) : LedgerState
    data class Ready(val snapshot: LedgerSnapshot) : LedgerState
    data class Recovery(val message: String, val issues: List<MigrationNotice>) : LedgerState
}
sealed interface WriteResult {
    data class Committed(val blockedSubscriptionIds: List<String> = emptyList()) : WriteResult
    data class Rejected(val message: String) : WriteResult
}
data class BackupPreview(val version: String, val snapshot: LedgerSnapshot, val warnings: List<String>)
class BackupValidationException(message: String) : Exception(message)

interface LedgerRepository {
    val state: StateFlow<LedgerState>
    suspend fun initialize(allowLegacyMigration: Boolean = true)
    suspend fun acceptMigration(): WriteResult
    suspend fun readLegacyArchive(): String?
    suspend fun addTransaction(draft: TransactionDraft): WriteResult
    suspend fun updateTransaction(id: String, draft: TransactionDraft): WriteResult
    suspend fun deleteTransaction(id: String): WriteResult
    suspend fun addCategory(type: TransactionType, name: String): WriteResult
    suspend fun removeCategory(type: TransactionType, name: String): WriteResult
    suspend fun restore(preview: BackupPreview): WriteResult
    suspend fun reconcile(now: Instant, zone: ZoneId): WriteResult
}
sealed interface LedgerPeriod {
    data object AllThroughToday : LedgerPeriod
    data class Rolling(val days: Int) : LedgerPeriod
    data class Month(val value: YearMonth) : LedgerPeriod
}
data class CategorySummary(val name: String, val amount: BigInteger, val count: Long)
data class LedgerSummary(val income: BigInteger, val expense: BigInteger, val categories: List<CategorySummary>)
data class HistoryQuery(val month: YearMonth? = null, val type: TransactionType? = null, val category: String? = null, val text: String = "")
data class VoiceFields(val amount: Long?, val description: String, val warning: String?)
data class PlannedReminder(val id: Int, val at: Instant, val title: String, val message: String, val notificationId: String, val subscriptionId: String)
sealed interface LegacyCleanupResult {
    data object Complete : LegacyCleanupResult
    data class Failed(val message: String) : LegacyCleanupResult
}
interface ReminderScheduler {
    suspend fun sync(snapshot: LedgerSnapshot, now: Instant, zone: ZoneId)
}
