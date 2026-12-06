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
internal fun String.jsTrim(): String = replace(Regex("^${JS_SPACE.pattern}|${JS_SPACE.pattern}$"), "")
internal fun String.folded(): String = lowercase(INDONESIAN)
internal fun invalid(path: String, message: String): Nothing = throw BackupValidationException("$path: $message")
internal fun JsonElement.obj(path: String): JsonObject = this as? JsonObject ?: invalid(path, "harus berupa objek")
internal fun JsonElement.array(path: String): JsonArray = this as? JsonArray ?: invalid(path, "harus berupa daftar")
internal fun JsonObject.required(key: String, path: String): JsonElement = this[key] ?: invalid("$path.$key", "wajib diisi")
internal fun JsonElement.text(path: String): String = (this as? JsonPrimitive)?.takeIf { it.isString }?.content ?: invalid(path, "harus berupa teks")
internal fun JsonElement.boolean(path: String): Boolean = (this as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull ?: invalid(path, "harus berupa boolean")
internal fun JsonObject.only(keys: Set<String>, path: String) {
    val extra = this.keys - keys
    if (extra.isNotEmpty()) invalid(path, "kolom tidak didukung: ${extra.joinToString()}")
}
internal fun requiredText(value: String, path: String, max: Int): String = value.jsTrim().also {
    if (it.isEmpty() || it.length > max) invalid(path, "teks wajib diisi, maksimum $max karakter")
}
internal fun identifier(value: String, path: String, max: Int = 128): String = requiredText(value, path, max).also {
    if (!Regex("[A-Za-z0-9._~:+-]+").matches(it)) invalid(path, "ID tidak valid")
}
internal fun integer(value: JsonElement, path: String, min: Long, max: Long, strings: Boolean = false): Long {
    val primitive = value as? JsonPrimitive ?: invalid(path, "harus berupa bilangan bulat")
    val token = if (primitive.isString) {
        val text = primitive.content.jsTrim()
        if (!strings || !Regex("[0-9]+").matches(text)) invalid(path, "harus berupa digit lengkap")
        text
    } else primitive.content
    val decimal = try { BigDecimal(token) } catch (_: NumberFormatException) { invalid(path, "bilangan tidak valid") }
    if (decimal < BigDecimal.valueOf(min) || decimal > BigDecimal.valueOf(max)) invalid(path, "di luar rentang $min sampai $max")
    return try { decimal.longValueExact() } catch (_: ArithmeticException) { invalid(path, "harus berupa bilangan bulat") }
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
    transactions = immutable(transactions), subscriptions = immutable(subscriptions),
    categories = CategoryCatalog(immutable(categories.income), immutable(categories.expense)),
    notifications = immutable(notifications.map { it.copy(subscriptionIds = immutable(it.subscriptionIds)) }),
)
