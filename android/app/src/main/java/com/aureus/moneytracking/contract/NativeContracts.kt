package com.aureus.moneytracking.contract

import java.math.BigInteger
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlinx.coroutines.flow.StateFlow

const val DEFAULT_ACCOUNT_ID = "main"
const val UNCATEGORIZED = "Tanpa kategori"
const val TRANSFER_CATEGORY = "Transfer"
const val TRANSFER_FEE_CATEGORY = "Biaya transfer"
const val LEDGER_VERSION = 7
const val BACKUP_VERSION = "7.0"

enum class TransactionType { INCOME, EXPENSE, TRANSFER }
enum class ThemeMode { SYSTEM, LIGHT, DARK }

data class MoneyAccount(val id: String, val name: String, val openingBalance: Long = 0)

/** Whole Rupiah. A transfer moves amount from accountId to toAccountId and charges fee to the source. */
data class Transaction(
    val id: String,
    val type: TransactionType,
    val amount: Long,
    val category: String?,
    val description: String,
    val date: Instant,
    val accountId: String = DEFAULT_ACCOUNT_ID,
    val toAccountId: String? = null,
    val fee: Long = 0,
    val recordedOn: LocalDate? = null,
    val subscriptionId: String? = null,
) {
    // An empty key cannot collide with a user category. A null filter means all categories.
    val categoryKey: String get() = category.orEmpty()
}

val String.categoryLabel: String get() = ifEmpty { UNCATEGORIZED }

data class TransactionDraft(
    val type: TransactionType,
    val amount: Long,
    val category: String,
    val description: String,
    val date: LocalDate,
    val accountId: String = DEFAULT_ACCOUNT_ID,
    val toAccountId: String? = null,
    val fee: Long = 0,
)

/** A pin is independent of its source transaction. Applying it opens a draft, never a payment. */
data class TransactionTemplate(
    val id: String,
    val type: TransactionType,
    val amount: Long,
    val category: String,
    val description: String,
    val accountId: String = DEFAULT_ACCOUNT_ID,
    val toAccountId: String? = null,
    val fee: Long = 0,
) {
    fun draft(date: LocalDate) = TransactionDraft(type, amount, category, description, date, accountId, toAccountId, fee)
}

data class CategoryCatalog(val income: List<String>, val expense: List<String>)
data class CategoryBudget(val category: String, val amount: Long)

data class Subscription(
    val id: String,
    val name: String,
    val amount: Long,
    val startDate: LocalDate,
    val cycleDays: Int,
    val nextPaymentDate: LocalDate,
    val color: String,
    val accountId: String = DEFAULT_ACCOUNT_ID,
    val manual: Boolean = false,
    val paused: Boolean = false,
    val icon: String? = null,
)

data class SubscriptionDraft(
    val name: String,
    val amount: Long,
    val startDate: LocalDate,
    val cycleDays: Int,
    val accountId: String = DEFAULT_ACCOUNT_ID,
    val createTransactionNow: Boolean = true,
    val manual: Boolean = false,
    val icon: String? = null,
)

data class AppNotification(
    val id: String,
    val title: String,
    val message: String,
    val daysBefore: Int,
    val time: String,
    val subscriptionIds: List<String>,
)

data class NotificationDraft(
    val title: String,
    val message: String,
    val daysBefore: Int,
    val time: String,
    val subscriptionIds: List<String> = emptyList(),
)

data class NotificationPreferences(val enabled: Boolean)

data class LedgerSnapshot(
    val transactions: List<Transaction>,
    val subscriptions: List<Subscription>,
    val categories: CategoryCatalog,
    val notifications: List<AppNotification>,
    val notificationPreferences: NotificationPreferences,
    val accounts: List<MoneyAccount> = listOf(MoneyAccount(DEFAULT_ACCOUNT_ID, "Utama")),
    val templates: List<TransactionTemplate> = emptyList(),
    val budgets: List<CategoryBudget> = emptyList(),
    val monthStartDay: Int = 1,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val checkIns: Set<LocalDate> = emptySet(),
    val soundEnabled: Boolean = true,
    val cloudMotion: Boolean = true,
    val dailyReminder: Boolean = true,
    val showStreak: Boolean = false,
    val categoryIcons: Map<String, String> = emptyMap(),
    val manualOrder: Boolean = false,
)

data class MigrationNotice(val path: String, val message: String)

sealed interface LedgerState {
    data object Loading : LedgerState
    data class MigrationReview(val source: String, val notices: List<MigrationNotice>) : LedgerState
    data class Ready(val snapshot: LedgerSnapshot, val generation: String) : LedgerState
    data class Recovery(val message: String, val issues: List<MigrationNotice>) : LedgerState
}

sealed interface WriteResult {
    data class Committed(val blockedSubscriptionIds: List<String> = emptyList()) : WriteResult
    data class Rejected(val message: String) : WriteResult
}

data class BackupPreview(val version: String, val snapshot: LedgerSnapshot, val warnings: List<String>)
class BackupValidationException(message: String) : Exception(message)

/**
 * Capture Ready.generation when opening a form, not on submission. Replacement invalidates it.
 * For a destructive restore, retain the exact state shown at preview, even in recovery.
 * Committed means the repository verified the write. Rejected never authorizes an optimistic UI update.
 */
interface LedgerRepository {
    val state: StateFlow<LedgerState>
    suspend fun initialize(allowLegacyMigration: Boolean = true)
    suspend fun acceptMigration(expected: LedgerState.MigrationReview): WriteResult
    suspend fun readLegacyArchive(): String?
    suspend fun restore(preview: BackupPreview, expected: LedgerState): WriteResult
    suspend fun reconcile(now: Instant, zone: ZoneId): WriteResult

    suspend fun addTransaction(draft: TransactionDraft, generation: String): WriteResult
    suspend fun updateTransaction(id: String, draft: TransactionDraft, generation: String): WriteResult
    suspend fun deleteTransaction(id: String, generation: String): WriteResult
    suspend fun addCategory(type: TransactionType, name: String, generation: String): WriteResult
    suspend fun saveCategory(type: TransactionType, oldName: String?, name: String, icon: String, generation: String): WriteResult
    suspend fun removeCategory(type: TransactionType, name: String, generation: String): WriteResult
    suspend fun pinTransaction(id: String, generation: String): WriteResult
    suspend fun pinDraft(draft: TransactionDraft, generation: String): WriteResult
    suspend fun deleteTemplate(id: String, generation: String): WriteResult

    suspend fun addAccount(name: String, openingBalance: Long, generation: String): WriteResult
    suspend fun updateAccount(account: MoneyAccount, generation: String): WriteResult
    suspend fun deleteAccount(id: String, generation: String): WriteResult
    suspend fun setBudget(budget: CategoryBudget, generation: String): WriteResult
    suspend fun deleteBudget(category: String, generation: String): WriteResult
    suspend fun setMonthStartDay(day: Int, generation: String): WriteResult
    suspend fun setCheckIn(day: LocalDate, checked: Boolean, generation: String): WriteResult
    suspend fun setSoundEnabled(enabled: Boolean, generation: String): WriteResult
    suspend fun setCloudMotion(enabled: Boolean, generation: String): WriteResult
    suspend fun setDailyReminder(enabled: Boolean, generation: String): WriteResult
    suspend fun setShowStreak(enabled: Boolean, generation: String): WriteResult
    suspend fun setTheme(theme: ThemeMode, generation: String): WriteResult

    suspend fun addSubscription(draft: SubscriptionDraft, generation: String): WriteResult
    suspend fun updateSubscription(subscription: Subscription, generation: String): WriteResult
    suspend fun renewSubscription(id: String, generation: String): WriteResult
    suspend fun deleteSubscription(id: String, generation: String): WriteResult
    suspend fun setSubscriptionOrder(ids: List<String>, manual: Boolean, generation: String): WriteResult
    suspend fun reorderSubscriptions(activeId: String, overId: String, generation: String): WriteResult
    suspend fun addNotification(draft: NotificationDraft, generation: String): WriteResult
    suspend fun updateNotification(id: String, draft: NotificationDraft, generation: String): WriteResult
    suspend fun deleteNotification(id: String, generation: String): WriteResult
    suspend fun setNotificationsEnabled(enabled: Boolean, generation: String): WriteResult
}

sealed interface LedgerPeriod {
    data object AllThroughToday : LedgerPeriod
    data class Rolling(val days: Int) : LedgerPeriod
    data class Month(val value: YearMonth) : LedgerPeriod
}

data class CategorySummary(val name: String, val amount: BigInteger, val count: Long)
data class LedgerSummary(val income: BigInteger, val expense: BigInteger, val categories: List<CategorySummary>)
data class BudgetStatus(val budget: CategoryBudget, val spent: BigInteger)
data class BudgetReport(val start: LocalDate, val endInclusive: LocalDate, val items: List<BudgetStatus>)
data class HistoryQuery(
    val month: YearMonth? = null,
    val type: TransactionType? = null,
    val category: String? = null,
    val text: String = "",
    val accountId: String? = null,
    val categories: Set<String> = emptySet(),
)

data class VoiceFields(val amount: Long?, val description: String, val warning: String?)
data class PlannedReminder(
    val id: Int,
    val at: Instant,
    val title: String,
    val message: String,
    val notificationId: String,
    val subscriptionId: String,
)

sealed interface LegacyCleanupResult {
    data object Complete : LegacyCleanupResult
    data class Failed(val message: String) : LegacyCleanupResult
}

interface ReminderScheduler {
    suspend fun sync(snapshot: LedgerSnapshot, now: Instant, zone: ZoneId)
}
