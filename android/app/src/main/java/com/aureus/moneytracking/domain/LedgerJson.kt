package com.aureus.moneytracking.domain

import com.aureus.moneytracking.contract.*
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.serialization.json.*

private val entryFields = setOf("id", "type", "amount", "category", "description")
private val templateFields = entryFields + setOf("accountId", "toAccountId", "fee")
private val oldTransactionFields = entryFields + "date"
private val transactionFields = templateFields + setOf("date", "recordedOn", "subscriptionId")
private val oldSubscriptionFields = setOf("id", "name", "amount", "startDate", "cycleDays", "nextPaymentDate", "color")
private val subscriptionFields = oldSubscriptionFields + setOf("accountId", "manual", "paused", "icon")
private val notificationFields = setOf("id", "title", "message", "daysBefore", "time", "subscriptionIds")
private const val defaultTitle = "Pengingat {name}"
private const val defaultMessage = "Siapkan Rp {amount} untuk {name}."

/** Only old backups and WebView records may need conversions. Native data must already be canonical. */
internal class LedgerJson(private val migration: Boolean, private val zone: ZoneId) {
    val notices = mutableListOf<MigrationNotice>()

    private fun changed(path: String, message: String) {
        notices += MigrationNotice(path, message)
    }

    fun ledger(root: JsonObject, version: Int, counts: Boolean = false): LedgerSnapshot {
        notices.clear()
        val current = version == LEDGER_VERSION
        val expected = if (counts) JsonPrimitive("$version.0") else JsonPrimitive(version)
        val supported = when {
            migration -> !counts && version in 3..6
            counts -> version in 2..LEDGER_VERSION
            else -> version == 6 || current
        }
        if (!supported || root["version"] != expected) {
            invalid("ledger.version", "versi tidak didukung atau tidak sesuai sumber")
        }
        val fields = mutableSetOf("version", "transactions")
        if (version >= 3) fields += "subscriptions"
        if (version >= 4) fields += "categories"
        if (version >= 5) fields += setOf("notifications", "notificationPreferences")
        if (current) fields += setOf(
            "accounts", "templates", "budgets", "monthStartDay", "theme", "checkIns", "soundEnabled",
            "cloudMotion", "dailyReminder", "showStreak", "categoryIcons", "manualOrder",
        )
        if (counts) {
            fields += setOf("exportDate", "transactionCount")
            if (version >= 3) fields += "subscriptionCount"
            if (version >= 5) fields += "notificationCount"
            if (current) fields += setOf("accountCount", "templateCount", "budgetCount")
        }
        root.only(fields, "ledger")

        fun array(key: String): JsonArray {
            val rows = root.required(key, "ledger").array("ledger.$key")
            val count = key.removeSuffix("s") + "Count"
            // The v5 converter accepted files without notificationCount. Check it when present.
            if (counts && !(version == 5 && key == "notifications" && count !in root)) {
                val size = integer(root.required(count, "ledger"), "ledger.$count", 0, Int.MAX_VALUE.toLong())
                if (size != rows.size.toLong()) invalid("ledger.$count", "jumlah tidak sesuai isi")
            }
            return rows
        }
        fun <T> records(key: String, read: (JsonObject, String) -> T): List<T> = array(key).mapIndexed { index, row ->
            val path = "ledger.$key[$index]"
            read(row.obj(path), path)
        }

        val transactions = records("transactions") { row, path -> transaction(row, path, current) }
        val subscriptions = if (version >= 3) records("subscriptions") { row, path -> subscription(row, path, current) } else emptyList()
        val catalog = if (version >= 4) categories(root.required("categories", "ledger")) else Categories.defaults()
        val notifications = when {
            version == 5 -> legacyNotifications(array("notifications"), subscriptions.mapTo(mutableSetOf()) { it.id })
            version >= 6 -> {
                // Only a v6 backup may prune a stale assignment, with a warning before restore.
                val allowed = if (version == 6 && counts) subscriptions.mapTo(mutableSetOf()) { it.id } else null
                records("notifications") { row, path -> notification(row, path, allowed) }
            }
            else -> emptyList()
        }
        val preferences = if (version >= 5) {
            val path = "ledger.notificationPreferences"
            val row = root.required("notificationPreferences", "ledger").obj(path)
            row.only(setOf("enabled"), path)
            NotificationPreferences(row.required("enabled", path).boolean("$path.enabled"))
        } else NotificationPreferences(false)
        val base = LedgerSnapshot(transactions, subscriptions, catalog, notifications, preferences)
        val snapshot = if (!current) base else base.copy(
            accounts = records("accounts") { row, path ->
                row.only(setOf("id", "name", "openingBalance"), path)
                MoneyAccount(row.string("id", path), row.string("name", path), row.number("openingBalance", path, -MAX_AMOUNT, MAX_AMOUNT))
            },
            templates = records("templates") { row, path ->
                row.only(templateFields, path)
                entry(row, path, current = true)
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
        if ((current || !migration && !counts) && notices.isNotEmpty()) {
            invalid(notices.first().path, "data harus sudah valid tanpa perubahan")
        }
        validateLedger(snapshot)
        return snapshot.frozen()
    }

    private fun JsonObject.string(key: String, path: String): String = required(key, path).text("$path.$key")

    private fun JsonObject.trimmed(key: String, path: String): String {
        val raw = string(key, path)
        val text = raw.jsTrim()
        if (raw != text) {
            if (migration && key == "id") invalid("$path.id", "ID migrasi harus dipertahankan persis")
            changed("$path.$key", "Spasi di awal dan akhir teks dihapus.")
        }
        return text
    }

    private fun JsonObject.number(key: String, path: String, min: Long, max: Long, strings: Boolean = false): Long {
        val value = required(key, path)
        val result = integer(value, "$path.$key", min, max, strings)
        if (value is JsonPrimitive && value.isString) changed("$path.$key", "Teks angka diubah menjadi bilangan bulat tanpa mengubah nilainya.")
        return result
    }

    private fun entry(row: JsonObject, path: String, current: Boolean, uncategorized: Boolean = false): TransactionTemplate {
        val type = when (row.string("type", path)) {
            "income" -> TransactionType.INCOME
            "expense" -> TransactionType.EXPENSE
            "transfer" -> if (current) TransactionType.TRANSFER else invalid("$path.type", "versi lama tidak mendukung transfer")
            else -> invalid("$path.type", "tipe tidak valid")
        }
        var category = if (uncategorized) "" else row.trimmed("category", path)
        if (migration && category == "Hashihan") {
            category = "Tagihan"
            changed("$path.category", "Kategori Hashihan diubah menjadi Tagihan.")
        }
        val to = if (current) row.required("toAccountId", path) else JsonNull
        return TransactionTemplate(
            id = row.trimmed("id", path), type = type,
            amount = row.number("amount", path, 1, MAX_AMOUNT, strings = !current),
            category = category, description = row.trimmed("description", path),
            accountId = if (current) row.string("accountId", path) else DEFAULT_ACCOUNT_ID,
            toAccountId = if (to == JsonNull) null else to.text("$path.toAccountId"),
            fee = if (current) row.number("fee", path, 0, MAX_AMOUNT) else 0,
        )
    }

    private fun transaction(row: JsonObject, path: String, current: Boolean): Transaction {
        row.only(if (current) transactionFields else oldTransactionFields, path)
        val uncategorized = current && row["category"] == JsonNull
        val entry = entry(row, path, current, uncategorized)
        val raw = row.string("date", path)
        val date = CalendarDates.instant(raw, "$path.date", migration, zone)
        if (raw != wireInstant(date)) {
            changed("$path.date", if (raw.jsTrim().length == 10) "Tanggal tanpa jam memakai pukul 12.00 di zona $zone."
                else "Waktu ditulis dalam UTC dengan tiga digit milidetik.")
        }
        return Transaction(
            entry.id, entry.type, entry.amount, entry.category.takeUnless { uncategorized }, entry.description, date,
            entry.accountId, entry.toAccountId, entry.fee,
            recordedOn = row["recordedOn"]?.let { CalendarDates.day(it.text("$path.recordedOn"), "$path.recordedOn") },
            subscriptionId = row["subscriptionId"]?.text("$path.subscriptionId"),
        )
    }

    private fun subscription(row: JsonObject, path: String, current: Boolean): Subscription {
        row.only(if (current) subscriptionFields else oldSubscriptionFields, path)
        fun date(key: String): LocalDate {
            val raw = row.string(key, path)
            if (!migration || raw.length <= 10) return CalendarDates.day(raw, "$path.$key")
            // Old forms stored ISO instants. The selected calendar day is the lexical date, not its UTC conversion.
            CalendarDates.instant(raw, "$path.$key", false, zone)
            changed("$path.$key", "Tanggal lama memakai sepuluh karakter tanggal pertama, tanpa pergeseran zona waktu.")
            return CalendarDates.day(raw.take(10), "$path.$key")
        }
        val rawColor = row["color"]
        val color = if (rawColor is JsonPrimitive && rawColor.isString) rawColor.content else {
            changed("$path.color", "Warna lama yang tidak berupa teks memakai warna bawaan.")
            "bg-red-200 text-red-800"
        }
        return Subscription(
            row.trimmed("id", path), row.trimmed("name", path), row.number("amount", path, 0, MAX_AMOUNT, strings = !current),
            date("startDate"), row.number("cycleDays", path, 1, 36_600, strings = !current).toInt(), date("nextPaymentDate"), color,
            if (current) row.string("accountId", path) else DEFAULT_ACCOUNT_ID,
            manual = row["manual"]?.boolean("$path.manual") ?: false,
            paused = row["paused"]?.boolean("$path.paused") ?: false,
            icon = row["icon"]?.text("$path.icon"),
        )
    }

    private fun categories(value: JsonElement): CategoryCatalog {
        val row = value.obj("ledger.categories")
        row.only(setOf("income", "expense"), "ledger.categories")
        fun names(type: String): List<String> {
            val seen = mutableSetOf<String>()
            return row.required(type, "ledger.categories").array("ledger.categories.$type").mapIndexedNotNull { index, item ->
                val path = "ledger.categories.$type[$index]"
                val raw = item.text(path)
                val name = Categories.normalize(raw)
                if (!seen.add(name.folded())) invalid(path, "nama kategori duplikat")
                if (name != raw) changed(path, "Bentuk huruf dan spasi nama kategori diseragamkan.")
                if (type == "expense" && name.folded() == "langganan") {
                    changed(path, "Langganan adalah kategori sistem dan tidak dimasukkan ke daftar kategori manual.")
                    null
                } else name
            }
        }
        return CategoryCatalog(names("income"), names("expense"))
    }

    private fun notification(row: JsonObject, path: String, allowed: Set<String>?): AppNotification {
        row.only(notificationFields, path)
        fun text(key: String, fallback: String): String {
            if (key in row) return row.trimmed(key, path)
            changed("$path.$key", "Teks yang belum tersimpan memakai templat bawaan.")
            return fallback
        }
        val assigned = mutableSetOf<String>()
        val links = row.required("subscriptionIds", path).array("$path.subscriptionIds").mapIndexedNotNull { index, value ->
            val linkPath = "$path.subscriptionIds[$index]"
            val raw = (value as? JsonPrimitive)?.takeIf { it.isString }?.content
            val link = raw?.jsTrim()
            if (allowed != null && (link == null || link !in allowed || !assigned.add(link))) {
                changed(linkPath, "Tautan langganan yang tidak valid, hilang, atau duplikat dihapus.")
                null
            } else {
                if (link == null) invalid(linkPath, "ID langganan harus berupa teks")
                if (link != raw) changed(linkPath, "Spasi di awal dan akhir ID langganan dihapus.")
                link
            }
        }
        return AppNotification(
            row.trimmed("id", path), text("title", defaultTitle), text("message", defaultMessage),
            row.number("daysBefore", path, 0, 36_600).toInt(), row.string("time", path), links,
        )
    }

    private fun legacyNotifications(rows: JsonArray, subscriptions: Set<String>): List<AppNotification> {
        val seen = mutableSetOf<String>()
        val byTiming = linkedMapOf<String, Pair<AppNotification, MutableSet<String>>>()
        rows.forEachIndexed { index, element ->
            val path = "ledger.notifications[$index]"
            val row = element.obj(path)
            val id = identifier(row.trimmed("id", path), "$path.id")
            if (!seen.add(id)) invalid(path, "ID duplikat")
            row.only(setOf("id", "title", "body", "enabled", "schedule"), path)
            val schedulePath = "$path.schedule"
            val schedule = row.required("schedule", path).obj(schedulePath)
            if (schedule.string("kind", schedulePath) != "subscription") {
                if (migration) invalid(schedulePath, "pengingat mandiri tidak dapat dipindahkan")
                changed(path, "Aturan lama $id bukan pengingat langganan dan dilewati.")
                return@forEachIndexed
            }
            schedule.only(setOf("kind", "subscriptionId", "daysBefore", "time"), schedulePath)
            val link = schedule.trimmed("subscriptionId", schedulePath)
            if (link !in subscriptions) invalid("$schedulePath.subscriptionId", "langganan pengingat tidak ditemukan")
            if ("enabled" in row && !row.required("enabled", path).boolean("$path.enabled")) {
                if (migration) invalid("$path.enabled", "status nonaktif per aturan tidak dapat dipindahkan")
                changed(path, "Status nonaktif per aturan lama tidak tersedia dalam format pengingat baru.")
            }
            val days = schedule.number("daysBefore", schedulePath, 0, 36_600).toInt()
            val time = schedule.string("time", schedulePath)
            fun legacyText(key: String, fallback: String, max: Int): String {
                val raw = row[key] ?: return fallback
                if (key == "body" && raw == JsonPrimitive("")) return fallback
                return try {
                    requiredText(row.trimmed(key, path), "$path.$key", max)
                } catch (error: BackupValidationException) {
                    if (migration) throw error
                    changed("$path.$key", "Teks lama yang tidak valid diganti templat bawaan.")
                    fallback
                }
            }
            val title = legacyText("title", defaultTitle, 100)
            val message = legacyText("body", defaultMessage, 500)
            val key = "$days:$time"
            val (rule, links) = byTiming.getOrPut(key) {
                AppNotification(id, title, message, days, time, emptyList()) to linkedSetOf<String>()
            }
            links += link
            if (rule.id == id) {
                changed(path, "Aturan lama $id menjadi pengingat langganan dengan ID yang sama.")
            } else {
                changed(path, "Aturan $id digabung ke pengingat ${rule.id} karena waktunya sama. Judul dan pesan ${rule.id} dipakai. Tautan langganan dipertahankan.")
            }
        }
        return byTiming.values.map { (rule, links) -> rule.copy(subscriptionIds = links.toList()) }
    }
}

internal object FinancialJson {
    // UTF-8 cannot encode lone UTF-16 surrogates, which valid legacy JSON strings can contain.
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
        putJsonArray("notifications") {
            snapshot.notifications.forEach { note -> addJsonObject {
                put("id", note.id)
                put("title", note.title)
                put("message", note.message)
                put("daysBefore", note.daysBefore)
                put("time", note.time)
                put("subscriptionIds", JsonArray(note.subscriptionIds.map { JsonPrimitive(it) }))
            } }
        }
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
