package com.aureus.moneytracking.platform.legacy

import java.io.IOException
import java.util.Calendar
import org.json.JSONObject

/** Only the old plugin's calendar match encoding; native rules use NotificationPlanner. */
internal object LegacyCron {
    private val fields = listOf(Calendar.YEAR, Calendar.MONTH, Calendar.DAY_OF_MONTH, Calendar.DAY_OF_WEEK,
        Calendar.HOUR_OF_DAY, Calendar.MINUTE, Calendar.SECOND)

    fun fromJson(json: JSONObject): String {
        val names = listOf("year", "month", "day", "weekday", "hour", "minute", "second")
        val values = names.map { name -> if (json.has(name) && !json.isNull(name)) json.getInt(name) else null }
        val unit = values.indexOfFirst { it != null }.let { if (it < 0) -1 else fields[it] }
        return (values.map { it?.toString() ?: "*" } + unit.toString()).joinToString(" ")
    }

    fun next(cron: String, now: Long): Long {
        val elements = cron.split(" ")
        if (elements.size !in 7..8) throw IOException("Format pengulangan pengingat lama tidak didukung.")
        val values = elements.dropLast(1).map { if (it == "*") null else it.toInt() }
        val current = Calendar.getInstance().apply { timeInMillis = now; set(Calendar.MILLISECOND, 0) }
        val next = current.clone() as Calendar
        var unit = -1
        for ((index, value) in values.withIndex()) {
            if (value != null) {
                next.set(fields[index], value)
                if (unit == -1) unit = fields[index]
            }
        }
        if (next.timeInMillis <= current.timeInMillis) {
            val increment = when (unit) {
                Calendar.YEAR, Calendar.MONTH -> Calendar.YEAR
                Calendar.DAY_OF_MONTH -> Calendar.MONTH
                Calendar.DAY_OF_WEEK -> Calendar.WEEK_OF_MONTH
                Calendar.HOUR_OF_DAY -> Calendar.DAY_OF_MONTH
                Calendar.MINUTE -> Calendar.HOUR_OF_DAY
                Calendar.SECOND -> Calendar.MINUTE
                else -> throw IOException("Pengulangan pengingat lama tidak lengkap.")
            }
            next.set(increment, next.get(increment) + 1)
        }
        return next.timeInMillis
    }

    fun interval(every: String, count: Int): Long {
        if (count < 1) throw IOException("Interval pengingat lama tidak valid.")
        val unit = when (every) {
            "year" -> 52L * 7 * 24 * 60 * 60 * 1000
            "month" -> 30L * 24 * 60 * 60 * 1000
            "two-weeks" -> 14L * 24 * 60 * 60 * 1000
            "week" -> 7L * 24 * 60 * 60 * 1000
            "day" -> 24L * 60 * 60 * 1000
            "hour" -> 60L * 60 * 1000
            "minute" -> 60L * 1000
            "second" -> 1000L
            else -> throw IOException("Interval pengingat lama tidak didukung.")
        }
        return Math.multiplyExact(unit, count.toLong())
    }
}
