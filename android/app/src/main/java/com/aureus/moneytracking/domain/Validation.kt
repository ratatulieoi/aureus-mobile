package com.aureus.moneytracking.domain

import com.aureus.moneytracking.contract.*
import java.math.BigDecimal
import java.time.Instant
import java.time.format.DateTimeFormatterBuilder
import java.util.Collections
import java.util.Locale
import kotlinx.serialization.json.*

internal const val MAX_AMOUNT = 999_999_999_999_999L
internal val INDONESIAN: Locale = Locale.forLanguageTag("id-ID")
internal val JS_SPACE = Regex("[\\u0009-\\u000D\\u0020\\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF]+")
private val validId = Regex("[A-Za-z0-9._~:+-]+")
private val timePattern = Regex("(?:[01][0-9]|2[0-3]):[0-5][0-9]")

internal fun String.jsTrim(): String = trim { it == '\uFEFF' || it.isWhitespace() && it !in '\u001C'..'\u001F' }
internal fun String.folded(): String = lowercase(INDONESIAN)
internal fun invalid(path: String, message: String): Nothing = throw BackupValidationException("$path: $message")
internal fun JsonElement.obj(path: String): JsonObject = this as? JsonObject ?: invalid(path, "harus berupa objek")
internal fun JsonElement.array(path: String): JsonArray = this as? JsonArray ?: invalid(path, "harus berupa daftar")
internal fun JsonObject.required(key: String, path: String): JsonElement = this[key] ?: invalid("$path.$key", "wajib diisi")
internal fun JsonElement.text(path: String): String = (this as? JsonPrimitive)?.takeIf { it.isString }?.content
    ?: invalid(path, "harus berupa teks")
internal fun JsonElement.boolean(path: String): Boolean = (this as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull
    ?: invalid(path, "harus berupa boolean")

internal fun JsonObject.only(keys: Set<String>, path: String) {
    val extra = this.keys - keys
    if (extra.isNotEmpty()) invalid(path, "kolom tidak didukung: ${extra.joinToString()}")
}

internal fun requiredText(value: String, path: String, max: Int): String = value.jsTrim().also {
    if (it.isEmpty() || it.length > max) invalid(path, "teks wajib diisi, maksimum $max karakter")
}

internal fun identifier(value: String, path: String, max: Int = 128): String = requiredText(value, path, max).also {
    if (!validId.matches(it)) invalid(path, "ID tidak valid")
}

internal fun integer(value: JsonElement, path: String, min: Long, max: Long, strings: Boolean = false): Long {
    val primitive = value as? JsonPrimitive ?: invalid(path, "harus berupa bilangan bulat")
    val token = if (primitive.isString) {
        val text = primitive.content.jsTrim()
        if (!strings || text.isEmpty() || text.any { it !in '0'..'9' }) invalid(path, "harus berupa digit lengkap")
        text
    } else primitive.content
    val decimal = try {
        BigDecimal(token)
    } catch (_: NumberFormatException) {
        invalid(path, "bilangan tidak valid")
    }
    if (decimal < BigDecimal.valueOf(min) || decimal > BigDecimal.valueOf(max)) invalid(path, "di luar rentang $min sampai $max")
    return try {
        decimal.longValueExact()
    } catch (_: ArithmeticException) {
        invalid(path, "harus berupa bilangan bulat")
    }
}

internal val wireInstantFormatter = DateTimeFormatterBuilder().appendInstant(3).toFormatter()
private val firstInstant = Instant.parse("0001-01-01T00:00:00Z")
private val endInstant = Instant.parse("+10000-01-01T00:00:00Z")
internal fun validateInstant(value: Instant, path: String = "date"): Instant = value.also {
    if (it < firstInstant || it >= endInstant || it.nano % 1_000_000 != 0) invalid(path, "instant di luar rentang atau bukan milidetik")
}
internal fun wireInstant(value: Instant): String = wireInstantFormatter.format(validateInstant(value))

internal fun <T> immutable(values: Collection<T>): List<T> = Collections.unmodifiableList(ArrayList(values))
internal fun LedgerSnapshot.frozen(): LedgerSnapshot = copy(
    transactions = immutable(transactions),
    subscriptions = immutable(subscriptions),
    categories = CategoryCatalog(immutable(categories.income), immutable(categories.expense)),
    notifications = immutable(notifications.map { it.copy(subscriptionIds = immutable(it.subscriptionIds)) }),
    accounts = immutable(accounts),
    templates = immutable(templates),
    budgets = immutable(budgets),
    checkIns = Collections.unmodifiableSet(LinkedHashSet(checkIns)),
    categoryIcons = Collections.unmodifiableMap(LinkedHashMap(categoryIcons)),
)

private fun checkText(value: String, path: String, max: Int) {
    if (requiredText(value, path, max) != value) invalid(path, "hapus spasi di awal dan akhir teks")
}

private fun checkId(value: String, path: String, max: Int = 128) {
    if (identifier(value, path, max) != value) invalid(path, "ID tidak valid")
}

internal fun validateEntry(
    type: TransactionType, amount: Long, category: String?, description: String,
    accountId: String, toAccountId: String?, fee: Long, path: String,
) {
    if (amount !in 1..MAX_AMOUNT) invalid("$path.amount", "jumlah harus Rupiah bulat positif sampai $MAX_AMOUNT")
    if (category != null) checkText(category, "$path.category", 100)
    checkText(description, "$path.description", 500)
    checkId(accountId, "$path.accountId")
    if (type == TransactionType.TRANSFER) {
        if (category != TRANSFER_CATEGORY) invalid("$path.category", "kategori transfer tidak valid")
        if (toAccountId == null || toAccountId == accountId) invalid("$path.toAccountId", "pilih akun tujuan yang berbeda")
        checkId(toAccountId, "$path.toAccountId")
        if (fee !in 0..MAX_AMOUNT) invalid("$path.fee", "biaya transfer di luar rentang")
    } else {
        if (toAccountId != null) invalid("$path.toAccountId", "akun tujuan hanya untuk transfer")
        if (fee != 0L) invalid("$path.fee", "biaya hanya untuk transfer")
    }
}

private inline fun <T> validateRecords(
    records: List<T>, key: String, maxId: Int = 128, idOf: (T) -> String, validate: (T, String) -> Unit,
): Set<String> {
    val ids = mutableSetOf<String>()
    records.forEachIndexed { index, record ->
        val path = "ledger.$key[$index]"
        val id = idOf(record)
        checkId(id, "$path.id", maxId)
        if (!ids.add(id)) invalid("$path.id", "ID duplikat")
        validate(record, path)
    }
    return ids
}

/** Validate a complete ledger without changing it. Only new drafts require a current manual category. */
fun validateLedger(snapshot: LedgerSnapshot) {
    if (snapshot.monthStartDay !in 1..31) invalid("ledger.monthStartDay", "tanggal mulai harus 1 sampai 31")
    Categories.validateNames(TransactionType.INCOME, snapshot.categories.income)
    Categories.validateNames(TransactionType.EXPENSE, snapshot.categories.expense)

    if (snapshot.checkIns.any { it.year !in 1..9999 }) invalid("ledger.checkIns", "tanggal tidak valid")
    // Historical rows and favorites can still use icons for removed or renamed categories.
    snapshot.categoryIcons.forEach { (key, icon) ->
        val name = key.substringAfter(':', "")
        if (key.substringBefore(':') !in setOf("in", "out") || name != Categories.normalize(name)) {
            invalid("ledger.categoryIcons", "kunci kategori tidak valid")
        }
        checkText(name, "ledger.categoryIcons", 100)
        checkId(icon, "ledger.categoryIcons.$key")
    }

    val accountNames = mutableSetOf<String>()
    val accounts = validateRecords(snapshot.accounts, "accounts", idOf = { it.id }) { account, path ->
        checkText(account.name, "$path.name", 100)
        if (!accountNames.add(Categories.normalize(account.name).folded())) invalid("$path.name", "nama akun sudah ada")
        if (account.openingBalance !in -MAX_AMOUNT..MAX_AMOUNT) invalid("$path.openingBalance", "saldo awal di luar rentang")
    }
    if (DEFAULT_ACCOUNT_ID !in accounts) invalid("ledger.accounts", "akun utama tidak ditemukan")
    fun checkAccounts(source: String, destination: String?, path: String) {
        if (source !in accounts) invalid("$path.accountId", "akun tidak ditemukan")
        if (destination != null && destination !in accounts) invalid("$path.toAccountId", "akun tujuan tidak ditemukan")
    }

    validateRecords(snapshot.transactions, "transactions", idOf = { it.id }) { row, path ->
        validateEntry(row.type, row.amount, row.category, row.description, row.accountId, row.toAccountId, row.fee, path)
        checkAccounts(row.accountId, row.toAccountId, path)
        validateInstant(row.date, "$path.date")
        row.recordedOn?.let { day ->
            if (day.year !in 1..9999 || row.type == TransactionType.TRANSFER || day in snapshot.checkIns) {
                invalid("$path.recordedOn", "tanggal pencatatan tidak valid atau sudah ditandai")
            }
        }
        // Deleting a subscription must not invalidate its payments.
        row.subscriptionId?.let { checkId(it, "$path.subscriptionId", 109) }
    }
    validateRecords(snapshot.templates, "templates", idOf = { it.id }) { pin, path ->
        validateEntry(pin.type, pin.amount, pin.category, pin.description, pin.accountId, pin.toAccountId, pin.fee, path)
        checkAccounts(pin.accountId, pin.toAccountId, path)
    }

    val budgetCategories = snapshot.categories.expense.toMutableSet()
    budgetCategories += "Langganan"
    budgetCategories += TRANSFER_FEE_CATEGORY
    snapshot.budgets.forEachIndexed { index, budget ->
        val path = "ledger.budgets[$index]"
        if (!budgetCategories.remove(budget.category)) invalid("$path.category", "kategori anggaran tidak tersedia atau duplikat")
        if (budget.amount !in 1..MAX_AMOUNT) invalid("$path.amount", "jumlah anggaran di luar rentang")
    }

    // The renewal ID adds 19 characters to a subscription ID.
    val subscriptions = validateRecords(snapshot.subscriptions, "subscriptions", 109, { it.id }) { sub, path ->
        checkText(sub.name, "$path.name", 100)
        sub.icon?.let { checkId(it, "$path.icon") }
        checkAccounts(sub.accountId, null, path)
        if (sub.amount !in 0..MAX_AMOUNT) invalid("$path.amount", "biaya langganan di luar rentang")
        if (sub.cycleDays !in 1..36_600) invalid("$path.cycleDays", "durasi siklus tidak valid")
        if (sub.startDate.year !in 1..9999) invalid("$path.startDate", "tanggal mulai tidak valid")
        if (sub.nextPaymentDate.year !in 1..9999 || sub.nextPaymentDate < sub.startDate) {
            invalid("$path.nextPaymentDate", "tanggal jatuh tempo tidak valid")
        }
    }
    validateRecords(snapshot.notifications, "notifications", idOf = { it.id }) { rule, path ->
        checkText(rule.title, "$path.title", 100)
        checkText(rule.message, "$path.message", 500)
        if (rule.daysBefore !in 0..36_600) invalid("$path.daysBefore", "jumlah hari tidak valid")
        if (!timePattern.matches(rule.time)) invalid("$path.time", "waktu tidak valid")
        val assigned = mutableSetOf<String>()
        rule.subscriptionIds.forEachIndexed { index, id ->
            if (id !in subscriptions || !assigned.add(id)) invalid("$path.subscriptionIds[$index]", "langganan tidak ditemukan atau duplikat")
        }
    }
}
