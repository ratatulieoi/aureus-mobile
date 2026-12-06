package com.aureus.moneytracking.domain

import com.aureus.moneytracking.contract.*
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.serialization.json.*

/** One validator for backups, migration, and the native envelope. No recovering hydration. */
internal class LedgerJson(private val migration: Boolean, private val zone: ZoneId) {
    val notices = mutableListOf<MigrationNotice>()
    private fun changed(path: String, message: String) { notices += MigrationNotice(path, message) }
    private fun normalized(path: String, before: String, after: String, message: String): String {
        if (before != after) changed(path, message)
        return after
    }
    private fun string(record: JsonObject, key: String, path: String, max: Int): String {
        val raw = record.required(key, path).text("$path.$key")
        return normalized("$path.$key", raw, requiredText(raw, "$path.$key", max), "Spasi di awal dan akhir teks dihapus.")
    }
    private fun id(record: JsonObject, path: String, max: Int = 128): String {
        val raw = record.required("id", path).text("$path.id")
        val id = identifier(raw, "$path.id", max)
        if (migration && raw != id) invalid("$path.id", "ID migrasi harus dipertahankan persis")
        return normalized("$path.id", raw, id, "Spasi pada ID dihapus.")
    }
    private fun number(record: JsonObject, key: String, path: String, min: Long, max: Long, strings: Boolean = false): Long {
        val value = record.required(key, path)
        val result = integer(value, "$path.$key", min, max, strings)
        if ((value as? JsonPrimitive)?.isString == true) changed("$path.$key", "Digit teks diubah menjadi bilangan bulat tanpa perubahan nilai.")
        return result
    }
    private fun <T> records(root: JsonObject, key: String, count: Boolean, decode: (JsonObject, String) -> T, idOf: (T) -> String): List<T> {
        val path = "ledger.$key"
        val list = root.required(key, "ledger").array(path)
        if (count && integer(root.required(key.removeSuffix("s") + "Count", "ledger"), "$path.count", 0, Long.MAX_VALUE) != list.size.toLong()) invalid(path, "jumlah tidak sesuai isi")
        val seen = mutableSetOf<String>()
        return list.mapIndexed { index, value ->
            val recordPath = "$path[$index]"
            val record = decode(value.obj(recordPath), recordPath)
            if (!seen.add(idOf(record))) invalid(recordPath, "ID duplikat")
            record
        }
    }

    fun ledger(root: JsonObject, version: Int, counts: Boolean = false): LedgerSnapshot {
        val transactions = records(root, "transactions", counts, ::transaction) { it.id }
        val subscriptions = if (version >= 3) records(root, "subscriptions", counts, ::subscription) { it.id } else emptyList()
        val categories = if (version >= 4) categories(root.required("categories", "ledger")) else Categories.defaults()
        val notifications = when {
            version == 5 -> legacyNotifications(root.required("notifications", "ledger"), subscriptions, root["notificationCount"])
            version >= 6 -> records(root, "notifications", counts, { value, path -> notification(value, path, subscriptions) }) { it.id }
            else -> emptyList()
        }
        val preferences = if (version >= 5) {
            val record = root.required("notificationPreferences", "ledger").obj("ledger.notificationPreferences")
            record.only(setOf("enabled"), "ledger.notificationPreferences")
            NotificationPreferences(record.required("enabled", "ledger.notificationPreferences").boolean("ledger.notificationPreferences.enabled"))
        } else NotificationPreferences(false)
        return LedgerSnapshot(transactions, subscriptions, categories, notifications, preferences).frozen()
    }

    private fun transaction(record: JsonObject, path: String): Transaction {
        record.only(setOf("id", "type", "amount", "category", "description", "date"), path)
        val type = when (record.required("type", path).text("$path.type")) {
            "income" -> TransactionType.INCOME
            "expense" -> TransactionType.EXPENSE
            else -> invalid("$path.type", "tipe tidak valid")
        }
        var category = string(record, "category", path, 100)
        if (migration && category == "Hashihan") {
            category = "Tagihan"
            changed("$path.category", "Kategori Hashihan diubah menjadi Tagihan.")
        }
        val rawDate = record.required("date", path).text("$path.date")
        val date = CalendarDates.instant(rawDate, "$path.date", migration, zone)
        normalized("$path.date", rawDate, wireInstant(date), if (Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}").matches(rawDate.jsTrim()))
            "Tanggal tanpa jam diubah menjadi pukul 12.00 dalam zona $zone." else "Tanggal diubah menjadi instant UTC dengan tiga digit milidetik.")
        return Transaction(id(record, path), type, number(record, "amount", path, 1, MAX_AMOUNT, true), category, string(record, "description", path, 500), date)
    }

    private fun subscription(record: JsonObject, path: String): Subscription {
        record.only(setOf("id", "name", "amount", "startDate", "cycleDays", "nextPaymentDate", "color"), path)
        fun date(key: String): LocalDate {
            val raw = record.required(key, path).text("$path.$key")
            val value = if (migration) raw.take(10) else raw
            val day = CalendarDates.day(value, "$path.$key")
            normalized("$path.$key", raw, value, "Tanggal ISO lama memakai sepuluh karakter tanggal pertama, tanpa pergeseran zona waktu.")
            return day
        }
        val start = date("startDate")
        val next = date("nextPaymentDate")
        if (next < start) invalid(path, "jatuh tempo sebelum tanggal mulai")
        val rawColor = record["color"]
        val color = if (rawColor is JsonPrimitive && rawColor.isString) rawColor.content else {
            changed("$path.color", "Warna lama yang tidak berupa teks memakai warna bawaan.")
            "bg-red-200 text-red-800"
        }
        // Color strings are opaque history in the native model. Do not replace newer tokens.
        return Subscription(id(record, path, 109), string(record, "name", path, 100), number(record, "amount", path, 0, MAX_AMOUNT, true), start,
            number(record, "cycleDays", path, 1, 36_600, true).toInt(), next, color)
    }

    private fun categories(value: JsonElement): CategoryCatalog {
        val record = value.obj("ledger.categories")
        record.only(setOf("income", "expense"), "ledger.categories")
        fun list(type: String): List<String> {
            val seen = mutableSetOf<String>()
            return record.required(type, "ledger.categories").array("ledger.categories.$type").mapIndexedNotNull { index, candidate ->
                val path = "ledger.categories.$type[$index]"
                val raw = candidate.text(path)
                val name = Categories.normalize(raw)
                requiredText(name, path, 100)
                if (!seen.add(name.folded())) invalid(path, "nama kategori duplikat")
                normalized(path, raw, name, "Nama kategori memakai NFKC dan satu spasi antarkata.")
                if (type == "expense" && name.folded() == "langganan") {
                    changed(path, "Langganan adalah kategori sistem dan tidak dimasukkan ke daftar kategori manual.")
                    null
                } else name
            }
        }
        return CategoryCatalog(list("income"), list("expense"))
    }

    private fun notification(record: JsonObject, path: String, subscriptions: List<Subscription>): AppNotification {
        record.only(setOf("id", "title", "message", "daysBefore", "time", "subscriptionIds"), path)
        fun text(key: String, fallback: String, max: Int): String {
            if (record[key] == null) {
                changed("$path.$key", "Teks yang belum tersimpan memakai template bawaan.")
                return fallback
            }
            return string(record, key, path, max)
        }
        val known = subscriptions.mapTo(mutableSetOf()) { it.id }
        val assigned = mutableSetOf<String>()
        val links = record.required("subscriptionIds", path).array("$path.subscriptionIds").mapIndexedNotNull { index, value ->
            val linkPath = "$path.subscriptionIds[$index]"
            val raw = (value as? JsonPrimitive)?.takeIf { it.isString }?.content
            val link = raw?.jsTrim()
            val valid = link != null && Regex("[A-Za-z0-9._~:+-]{1,128}").matches(link) && link in known && assigned.add(link)
            if (!valid) {
                if (migration) invalid(linkPath, "tautan hilang, duplikat, atau tidak valid tidak boleh dibuang saat migrasi")
                changed(linkPath, "Tautan langganan yang tidak valid, hilang, atau duplikat dihapus sesuai kompatibilitas backup.")
                null
            } else {
                normalized(linkPath, raw!!, link!!, "Spasi pada tautan langganan dihapus.")
            }
        }
        return AppNotification(id(record, path), text("title", "Pengingat {name}", 100), text("message", "Siapkan Rp {amount} untuk {name}.", 500),
            integer(record.required("daysBefore", path), "$path.daysBefore", 0, 36_600).toInt(), time(record.required("time", path), "$path.time"), links)
    }

    private fun time(value: JsonElement, path: String): String = value.text(path).also {
        if (!Regex("(?:[01][0-9]|2[0-3]):[0-5][0-9]").matches(it)) invalid(path, "waktu tidak valid")
    }

    private fun legacyNotifications(value: JsonElement, subscriptions: List<Subscription>, declaredCount: JsonElement?): List<AppNotification> {
        val list = value.array("ledger.notifications")
        if (declaredCount != null && integer(declaredCount, "ledger.notificationCount", 0, Long.MAX_VALUE) != list.size.toLong()) invalid("ledger.notificationCount", "jumlah tidak sesuai isi")
        val seen = mutableSetOf<String>()
        val byTiming = linkedMapOf<String, AppNotification>()
        list.forEachIndexed { index, element ->
            val path = "ledger.notifications[$index]"
            val record = element.obj(path)
            val recordId = id(record, path)
            if (!seen.add(recordId)) invalid(path, "ID duplikat")
            try {
                record.only(setOf("id", "title", "body", "enabled", "schedule"), path)
                val schedule = record.required("schedule", path).obj("$path.schedule")
                schedule.only(setOf("kind", "subscriptionId", "daysBefore", "time"), "$path.schedule")
                if (schedule.required("kind", path).text(path) != "subscription") invalid(path, "pengingat mandiri tidak dapat diwakili")
                val rawLink = schedule.required("subscriptionId", path).text(path)
                val link = rawLink.jsTrim()
                if (subscriptions.none { it.id == link }) invalid(path, "langganan pengingat tidak ditemukan")
                if (record["enabled"] != null && !record.required("enabled", path).boolean(path)) {
                    if (migration) invalid(path, "status nonaktif per aturan tidak dapat diwakili")
                    changed(path, "Status nonaktif per aturan lama tidak tersedia dalam format pengingat baru.")
                }
                val days = integer(schedule.required("daysBefore", path), "$path.schedule.daysBefore", 0, 36_600).toInt()
                val clock = time(schedule.required("time", path), "$path.schedule.time")
                fun legacyText(key: String, fallback: String, max: Int): String {
                    val raw = record[key]
                    if (raw == null || raw is JsonPrimitive && raw.isString && raw.content.isEmpty() && key == "body") return fallback
                    return try { requiredText(raw.text("$path.$key"), "$path.$key", max) }
                    catch (error: BackupValidationException) {
                        if (migration) throw error
                        changed("$path.$key", "Teks lama yang tidak valid diganti template bawaan.")
                        fallback
                    }
                }
                val title = legacyText("title", "Pengingat {name}", 100)
                val message = legacyText("body", "Siapkan Rp {amount} untuk {name}.", 500)
                val key = "$days:$clock"
                val previous = byTiming[key]
                if (previous == null) byTiming[key] = AppNotification(recordId, title, message, days, clock, listOf(link))
                else byTiming[key] = previous.copy(subscriptionIds = (previous.subscriptionIds + link).distinct())
                changed(path, if (previous == null) "Aturan lama $recordId diubah menjadi pengingat langganan dengan ID tetap."
                    else "Aturan $recordId digabung pada waktu yang sama ke ID ${previous.id}; judul dan pesan ID ${previous.id} dipakai. Tautan langganan dipertahankan.")
            } catch (error: BackupValidationException) {
                if (migration) throw error
                changed(path, "Aturan lama $recordId tidak dapat diwakili dan dilewati. ${error.message}")
            }
        }
        return byTiming.values.toList()
    }
}

internal object FinancialJson {
    val json = Json { isLenient = false; allowTrailingComma = false; allowSpecialFloatingPointValues = false }
    // UTF-8 cannot encode lone UTF-16 surrogates, which valid legacy JSON strings can contain.
    fun stringify(value: JsonElement): String = buildString {
        value.toString().forEach { character ->
            if (character.isSurrogate()) append("\\u").append(character.code.toString(16).padStart(4, '0')) else append(character)
        }
    }
    fun parse(text: String): JsonElement {
        // Reject duplicate keys and non-JSON numeric tokens before the library can normalize them.
        val states = mutableListOf(8)
        val keys = mutableListOf<MutableSet<String>?>(null)
        var index = 0
        fun stringToken(): String {
            val start = index
            if (index >= text.length || text[index++] != '"') invalid("JSON", "teks harus diapit tanda petik")
            while (index < text.length) {
                val character = text[index++]
                if (character == '"') return text.substring(start, index)
                if (character.code < 32) invalid("JSON", "karakter kontrol tidak valid")
                if (character == '\\') {
                    if (index >= text.length) invalid("JSON", "escape tidak selesai")
                    when (text[index++]) {
                        '"', '\\', '/', 'b', 'f', 'n', 'r', 't' -> Unit
                        'u' -> repeat(4) {
                            if (index >= text.length || text[index++] !in "0123456789abcdefABCDEF") invalid("JSON", "escape Unicode tidak valid")
                        }
                        else -> invalid("JSON", "escape tidak valid")
                    }
                }
            }
            invalid("JSON", "teks tidak selesai")
        }
        fun close() { states.removeAt(states.lastIndex); keys.removeAt(keys.lastIndex) }
        while (true) {
            while (index < text.length && text[index] in " \t\r\n") index++
            val state = states.last()
            if (state == 9 && index == text.length) break
            if (index >= text.length) invalid("JSON", "dokumen tidak selesai")
            when (state) {
                0, 4 -> {
                    if (state == 0 && text[index] == '}') { index++; close() }
                    else {
                        val token = stringToken()
                        val key = try { json.parseToJsonElement(token).jsonPrimitive.content }
                        catch (_: Exception) { invalid("JSON", "nama kolom tidak valid") }
                        if (!keys.last()!!.add(key)) invalid("JSON", "nama kolom duplikat")
                        states[states.lastIndex] = 1
                    }
                }
                1 -> {
                    if (text[index++] != ':') invalid("JSON", "pemisah kolom tidak valid")
                    states[states.lastIndex] = 2
                }
                2, 5, 7, 8 -> {
                    if (state == 5 && text[index] == ']') { index++; close(); continue }
                    states[states.lastIndex] = when (state) { 2 -> 3; 8 -> 9; else -> 6 }
                    when (text[index]) {
                        '{' -> { index++; states.add(0); keys.add(mutableSetOf()) }
                        '[' -> { index++; states.add(5); keys.add(null) }
                        '"' -> stringToken()
                        else -> {
                            val literal = listOf("true", "false", "null").firstOrNull { text.startsWith(it, index) }
                            if (literal != null) index += literal.length
                            else {
                                val number = Regex("-?(?:0|[1-9][0-9]*)(?:\\.[0-9]+)?(?:[eE][+-]?[0-9]+)?").matchAt(text, index)
                                    ?: invalid("JSON", "nilai tidak valid")
                                index = number.range.last + 1
                            }
                        }
                    }
                }
                3, 6 -> {
                    val end = if (state == 3) '}' else ']'
                    if (text[index] == end) { index++; close() }
                    else {
                        if (text[index++] != ',') invalid("JSON", "pemisah daftar tidak valid")
                        states[states.lastIndex] = if (state == 3) 4 else 7
                    }
                }
                else -> invalid("JSON", "data setelah akhir dokumen")
            }
        }
        return try { json.parseToJsonElement(text) }
        catch (_: StackOverflowError) { invalid("JSON", "kedalaman dokumen melebihi memori pembaca; data tidak diubah") }
        catch (_: Exception) { invalid("JSON", "bukan JSON yang valid") }
    }

    fun ledger(snapshot: LedgerSnapshot): JsonObject = buildJsonObject {
        put("version", 6)
        putJsonArray("transactions") { snapshot.transactions.forEach { tx -> add(buildJsonObject {
            put("id", tx.id); put("type", if (tx.type == TransactionType.INCOME) "income" else "expense"); put("amount", tx.amount)
            put("category", tx.category); put("description", tx.description); put("date", wireInstant(tx.date))
        }) } }
        putJsonArray("subscriptions") { snapshot.subscriptions.forEach { sub -> add(buildJsonObject {
            put("id", sub.id); put("name", sub.name); put("amount", sub.amount); put("startDate", sub.startDate.toString())
            put("cycleDays", sub.cycleDays); put("nextPaymentDate", sub.nextPaymentDate.toString()); put("color", sub.color)
        }) } }
        putJsonObject("categories") {
            put("income", JsonArray(snapshot.categories.income.map { JsonPrimitive(it) }))
            put("expense", JsonArray(snapshot.categories.expense.map { JsonPrimitive(it) }))
        }
        putJsonArray("notifications") { snapshot.notifications.forEach { note -> add(buildJsonObject {
            put("id", note.id); put("title", note.title); put("message", note.message); put("daysBefore", note.daysBefore); put("time", note.time)
            put("subscriptionIds", JsonArray(note.subscriptionIds.map { JsonPrimitive(it) }))
        }) } }
        putJsonObject("notificationPreferences") { put("enabled", snapshot.notificationPreferences.enabled) }
    }

    fun validateSnapshot(snapshot: LedgerSnapshot): LedgerSnapshot {
        val encoded = ledger(snapshot)
        val decoded = LedgerJson(false, ZoneId.of("UTC")).ledger(encoded, 6)
        if (decoded != snapshot) invalid("ledger", "data harus sudah valid tanpa perubahan")
        return decoded
    }
}
