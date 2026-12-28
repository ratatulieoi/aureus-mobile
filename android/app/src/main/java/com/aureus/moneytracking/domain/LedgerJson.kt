package com.aureus.moneytracking.domain

import com.aureus.moneytracking.contract.*
import kotlinx.serialization.json.*

private val templateFields = setOf("id", "type", "amount", "category", "description", "accountId", "toAccountId", "fee")
private val transactionFields = templateFields + setOf("date", "recordedOn", "subscriptionId")
private val subscriptionFields = setOf(
    "id", "name", "amount", "startDate", "cycleDays", "nextPaymentDate", "color", "accountId", "manual", "paused", "icon",
)
private val legacyFields = setOf("id", "title", "message", "daysBefore", "time", "subscriptionIds")
private val legacyTime = Regex("(?:[01][0-9]|2[0-3]):[0-5][0-9]")

internal object LedgerJson {
    fun ledger(root: JsonObject, backup: Boolean = false): LedgerSnapshot {
        val expected = if (backup) JsonPrimitive(BACKUP_VERSION) else JsonPrimitive(LEDGER_VERSION)
        if (root["version"] != expected) invalid("ledger.version", "versi tidak didukung atau tidak sesuai sumber")
        val fields = mutableSetOf(
            "version", "transactions", "subscriptions", "categories", "notifications", "notificationPreferences",
            "accounts", "templates", "budgets", "monthStartDay", "theme", "checkIns", "soundEnabled",
            "cloudMotion", "dailyReminder", "showStreak", "categoryIcons", "manualOrder",
        )
        if (backup) fields += setOf(
            "exportDate", "transactionCount", "subscriptionCount", "notificationCount", "accountCount", "templateCount", "budgetCount",
        )
        root.only(fields, "ledger")

        fun array(key: String): JsonArray {
            val rows = root.required(key, "ledger").array("ledger.$key")
            val count = key.removeSuffix("s") + "Count"
            if (backup) {
                val size = integer(root.required(count, "ledger"), "ledger.$count", 0, Int.MAX_VALUE.toLong())
                if (size != rows.size.toLong()) invalid("ledger.$count", "jumlah tidak sesuai isi")
            }
            return rows
        }
        fun <T> records(key: String, read: (JsonObject, String) -> T): List<T> = array(key).mapIndexed { index, row ->
            val path = "ledger.$key[$index]"
            read(row.obj(path), path)
        }

        val preferencesPath = "ledger.notificationPreferences"
        val preferences = root.required("notificationPreferences", "ledger").obj(preferencesPath)
        preferences.only(setOf("enabled"), preferencesPath)
        val enabled = preferences.required("enabled", preferencesPath).boolean("$preferencesPath.enabled")
        val snapshot = LedgerSnapshot(
            transactions = records("transactions", ::transaction),
            subscriptions = records("subscriptions", ::subscription),
            categories = categories(root.required("categories", "ledger")),
            notificationPreferences = NotificationPreferences(enabled),
            accounts = records("accounts") { row, path ->
                row.only(setOf("id", "name", "openingBalance"), path)
                MoneyAccount(row.string("id", path), row.string("name", path), row.number("openingBalance", path, -MAX_AMOUNT, MAX_AMOUNT))
            },
            templates = records("templates") { row, path ->
                row.only(templateFields, path)
                entry(row, path)
            },
            budgets = records("budgets") { row, path ->
                row.only(setOf("category", "amount"), path)
                CategoryBudget(row.string("category", path), row.number("amount", path, 1, MAX_AMOUNT))
            },
            checkIns = buildSet {
                root["checkIns"]?.array("ledger.checkIns")?.forEachIndexed { index, value ->
                    val path = "ledger.checkIns[$index]"
                    if (!add(CalendarDates.day(value.text(path), path))) invalid(path, "tanggal duplikat")
                }
            },
            soundEnabled = root["soundEnabled"]?.boolean("ledger.soundEnabled") ?: true,
            cloudMotion = root["cloudMotion"]?.boolean("ledger.cloudMotion") ?: true,
            dailyReminder = root["dailyReminder"]?.boolean("ledger.dailyReminder") ?: true,
            showStreak = root["showStreak"]?.boolean("ledger.showStreak") ?: false,
            categoryIcons = root["categoryIcons"]?.obj("ledger.categoryIcons")?.mapValues { (key, value) ->
                value.text("ledger.categoryIcons.$key")
            }.orEmpty(),
            manualOrder = root["manualOrder"]?.boolean("ledger.manualOrder") ?: false,
            monthStartDay = root.number("monthStartDay", "ledger", 1, 31).toInt(),
            theme = when (root.string("theme", "ledger")) {
                "light" -> ThemeMode.LIGHT
                "dark" -> ThemeMode.DARK
                "system" -> ThemeMode.SYSTEM
                else -> invalid("ledger.theme", "tema tidak didukung")
            },
        )
        validateLedger(snapshot)
        val legacy = array("notifications")
        if (legacy.isNotEmpty()) validateLegacy(legacy, snapshot.subscriptions, backup)
        return snapshot.frozen()
    }

    private fun JsonObject.string(key: String, path: String): String = required(key, path).text("$path.$key")

    private fun JsonObject.number(key: String, path: String, min: Long, max: Long): Long =
        integer(required(key, path), "$path.$key", min, max)

    private fun entry(row: JsonObject, path: String, uncategorized: Boolean = false): TransactionTemplate {
        val type = when (row.string("type", path)) {
            "income" -> TransactionType.INCOME
            "expense" -> TransactionType.EXPENSE
            "transfer" -> TransactionType.TRANSFER
            else -> invalid("$path.type", "tipe tidak valid")
        }
        val to = row.required("toAccountId", path)
        return TransactionTemplate(
            id = row.string("id", path), type = type,
            amount = row.number("amount", path, 1, MAX_AMOUNT),
            category = if (uncategorized) "" else row.string("category", path),
            description = row.string("description", path),
            accountId = row.string("accountId", path),
            toAccountId = if (to == JsonNull) null else to.text("$path.toAccountId"),
            fee = row.number("fee", path, 0, MAX_AMOUNT),
        )
    }

    private fun transaction(row: JsonObject, path: String): Transaction {
        row.only(transactionFields, path)
        val uncategorized = row["category"] == JsonNull
        val entry = entry(row, path, uncategorized)
        val date = CalendarDates.instant(row.string("date", path), "$path.date")
        return Transaction(
            entry.id, entry.type, entry.amount, entry.category.takeUnless { uncategorized }, entry.description, date,
            entry.accountId, entry.toAccountId, entry.fee,
            recordedOn = row["recordedOn"]?.let { CalendarDates.day(it.text("$path.recordedOn"), "$path.recordedOn") },
            subscriptionId = row["subscriptionId"]?.text("$path.subscriptionId"),
        )
    }

    private fun subscription(row: JsonObject, path: String): Subscription {
        row.only(subscriptionFields, path)
        fun date(key: String) = CalendarDates.day(row.string(key, path), "$path.$key")
        return Subscription(
            row.string("id", path), row.string("name", path), row.number("amount", path, 0, MAX_AMOUNT),
            date("startDate"), row.number("cycleDays", path, 1, 36_600).toInt(), date("nextPaymentDate"),
            row.string("color", path), row.string("accountId", path),
            manual = row["manual"]?.boolean("$path.manual") ?: false,
            paused = row["paused"]?.boolean("$path.paused") ?: false,
            icon = row["icon"]?.text("$path.icon"),
        )
    }

    private fun categories(value: JsonElement): CategoryCatalog {
        val row = value.obj("ledger.categories")
        row.only(setOf("income", "expense"), "ledger.categories")
        fun names(type: String): List<String> {
            val path = "ledger.categories.$type"
            return row.required(type, "ledger.categories").array(path).mapIndexed { index, item -> item.text("$path[$index]") }
        }
        return CategoryCatalog(names("income"), names("expense"))
    }

    // Version 7 files can contain retired reminders. Validate them at the boundary, but
    // never load their messages, times or assignments into the active ledger.
    private fun validateLegacy(rows: JsonArray, subscriptions: List<Subscription>, backup: Boolean) {
        val valid = subscriptions.mapTo(hashSetOf()) { it.id }
        val seen = hashSetOf<String>()
        rows.forEachIndexed { index, value ->
            val path = "ledger.notifications[$index]"
            val row = value.obj(path)
            row.only(legacyFields, path)
            val id = row.string("id", path)
            checkId(id, "$path.id")
            if (!seen.add(id)) invalid("$path.id", "ID duplikat")
            checkText(row.string("title", path), "$path.title", 100)
            checkText(row.string("message", path), "$path.message", 500)
            val days = row.number("daysBefore", path, 0, 36_600)
            if (!backup && row["daysBefore"] != JsonPrimitive(days)) invalid("$path.daysBefore", "bilangan tidak valid")
            if (!legacyTime.matches(row.string("time", path))) invalid("$path.time", "waktu tidak valid")
            val links = row.required("subscriptionIds", path).array("$path.subscriptionIds")
            val assigned = hashSetOf<String>()
            links.forEachIndexed { i, link ->
                val key = "$path.subscriptionIds[$i]"
                val sub = link.text(key)
                if (sub !in valid || !assigned.add(sub)) invalid(key, "langganan tidak ditemukan atau duplikat")
            }
        }
    }
}

internal object FinancialJson {
    // UTF-8 cannot encode lone UTF-16 surrogates in JSON strings.
    fun stringify(value: JsonElement): String = buildString {
        value.toString().forEach { character ->
            if (character.isSurrogate()) append("\\u").append(character.code.toString(16).padStart(4, '0')) else append(character)
        }
    }

    fun parse(text: String): JsonElement {
        try {
            checkTokens(text)
            return Json.parseToJsonElement(text)
        } catch (error: BackupValidationException) {
            throw error
        } catch (_: StackOverflowError) {
            invalid("JSON", "kedalaman dokumen melebihi memori pembaca")
        } catch (_: IllegalArgumentException) {
            invalid("JSON", "dokumen tidak valid")
        }
    }

    private val number = Regex("""-?(?:0|[1-9][0-9]*)(?:\.[0-9]+)?(?:[eE][+-]?[0-9]+)?""")

    // kotlinx.serialization checks structure, but its tree reader can overwrite keys and accept non-JSON literals.
    private fun checkTokens(text: String) {
        val keys = ArrayDeque<MutableSet<String>>()
        var index = 0
        while (index < text.length) {
            when (text[index]) {
                ' ', '\t', '\r', '\n', '[', ']', ',', ':' -> index++
                '{' -> { keys.addLast(mutableSetOf()); index++ }
                '}' -> {
                    if (keys.isEmpty()) invalid("JSON", "penutup objek tidak valid")
                    keys.removeLast()
                    index++
                }
                '"' -> {
                    val start = ++index
                    var escaped = false
                    while (index < text.length && text[index] != '"') {
                        val character = text[index++]
                        if (character.code < 32) invalid("JSON", "karakter kontrol tidak valid")
                        if (character == '\\') {
                            escaped = true
                            if (index >= text.length) invalid("JSON", "teks tidak selesai")
                            when (text[index++]) {
                                '"', '\\', '/', 'b', 'f', 'n', 'r', 't' -> Unit
                                'u' -> repeat(4) {
                                    if (index >= text.length || text[index++] !in "0123456789abcdefABCDEF") invalid("JSON", "kode Unicode tidak valid")
                                }
                                else -> invalid("JSON", "kode karakter tidak valid")
                            }
                        }
                    }
                    if (index >= text.length) invalid("JSON", "teks tidak selesai")
                    val end = index++
                    while (index < text.length && text[index] in " \t\r\n") index++
                    if (index < text.length && text[index] == ':') {
                        val key = if (escaped) Json.parseToJsonElement(text.substring(start - 1, end + 1)).jsonPrimitive.content
                            else text.substring(start, end)
                        if (keys.lastOrNull()?.add(key) != true) invalid("JSON", "nama kolom duplikat atau di luar objek")
                    }
                }
                else -> {
                    val start = index
                    while (index < text.length && text[index] !in " \t\r\n,]}:") index++
                    val token = text.substring(start, index)
                    if (token != "true" && token != "false" && token != "null" && !number.matches(token)) {
                        invalid("JSON", "nilai tidak valid")
                    }
                }
            }
        }
    }

    private fun JsonObjectBuilder.entry(
        id: String, type: TransactionType, amount: Long, category: String?, description: String,
        accountId: String, toAccountId: String?, fee: Long,
    ) {
        put("id", id)
        put("type", type.name.lowercase())
        put("amount", amount)
        put("category", JsonPrimitive(category))
        put("description", description)
        put("accountId", accountId)
        put("toAccountId", JsonPrimitive(toAccountId))
        put("fee", fee)
    }

    fun ledger(snapshot: LedgerSnapshot): JsonObject = buildJsonObject {
        put("version", LEDGER_VERSION)
        putJsonArray("transactions") {
            snapshot.transactions.forEach { tx -> addJsonObject {
                entry(tx.id, tx.type, tx.amount, tx.category, tx.description, tx.accountId, tx.toAccountId, tx.fee)
                put("date", wireInstant(tx.date))
                tx.recordedOn?.let { put("recordedOn", it.toString()) }
                tx.subscriptionId?.let { put("subscriptionId", it) }
            } }
        }
        putJsonArray("subscriptions") {
            snapshot.subscriptions.forEach { sub -> addJsonObject {
                put("id", sub.id)
                put("name", sub.name)
                put("amount", sub.amount)
                put("startDate", sub.startDate.toString())
                put("cycleDays", sub.cycleDays)
                put("nextPaymentDate", sub.nextPaymentDate.toString())
                put("color", sub.color)
                put("accountId", sub.accountId)
                if (sub.manual) put("manual", true)
                if (sub.paused) put("paused", true)
                sub.icon?.let { put("icon", it) }
            } }
        }
        putJsonObject("categories") {
            put("income", JsonArray(snapshot.categories.income.map { JsonPrimitive(it) }))
            put("expense", JsonArray(snapshot.categories.expense.map { JsonPrimitive(it) }))
        }
        putJsonArray("notifications") {} // Retain the required v7 field, always empty.
        putJsonObject("notificationPreferences") { put("enabled", snapshot.notificationPreferences.enabled) }
        putJsonArray("accounts") {
            snapshot.accounts.forEach { account -> addJsonObject {
                put("id", account.id)
                put("name", account.name)
                put("openingBalance", account.openingBalance)
            } }
        }
        putJsonArray("templates") {
            snapshot.templates.forEach { pin -> addJsonObject {
                entry(pin.id, pin.type, pin.amount, pin.category, pin.description, pin.accountId, pin.toAccountId, pin.fee)
            } }
        }
        putJsonArray("budgets") {
            snapshot.budgets.forEach { budget -> addJsonObject {
                put("category", budget.category)
                put("amount", budget.amount)
            } }
        }
        put("monthStartDay", snapshot.monthStartDay)
        put("theme", snapshot.theme.name.lowercase())
        // Omit default extensions so existing native v7 ledgers still pass exact canonical comparison.
        if (snapshot.checkIns.isNotEmpty()) putJsonArray("checkIns") { snapshot.checkIns.forEach { add(it.toString()) } }
        if (!snapshot.soundEnabled) put("soundEnabled", false)
        if (!snapshot.cloudMotion) put("cloudMotion", false)
        if (!snapshot.dailyReminder) put("dailyReminder", false)
        if (snapshot.showStreak) put("showStreak", true)
        if (snapshot.categoryIcons.isNotEmpty()) putJsonObject("categoryIcons") {
            snapshot.categoryIcons.forEach { (key, icon) -> put(key, icon) }
        }
        if (snapshot.manualOrder) put("manualOrder", true)
    }

    fun validateSnapshot(snapshot: LedgerSnapshot): LedgerSnapshot = snapshot.frozen().also { validateLedger(it) }
}
