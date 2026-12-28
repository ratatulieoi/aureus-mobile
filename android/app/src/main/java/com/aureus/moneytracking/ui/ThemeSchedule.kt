package com.aureus.moneytracking.ui

import android.content.SharedPreferences
import androidx.core.content.edit
import java.time.LocalDateTime

/** A device display preference, independent of the ledger and Android's dark mode. */
internal class ThemeSchedule(private val display: SharedPreferences) {
    fun setEnabled(enabled: Boolean) {
        display.edit {
            putBoolean(Automatic, enabled)
            remove(OverridePeriod)
        }
    }

    // A manual change only overrides the current stretch of daylight or night, including past midnight.
    fun setNight(night: Boolean, now: LocalDateTime = LocalDateTime.now()) {
        val start = periodStart(now)
        display.edit {
            if (night == (start.hour == Dusk)) remove(OverridePeriod)
            else putString(OverridePeriod, start.toString())
        }
    }

    fun night(now: LocalDateTime = LocalDateTime.now()): Boolean? {
        if (!display.getBoolean(Automatic, false)) return null
        val start = periodStart(now)
        val overridden = display.getString(OverridePeriod, null) == start.toString()
        return if (overridden) start.hour != Dusk else start.hour == Dusk
    }

    private fun periodStart(now: LocalDateTime): LocalDateTime {
        val day = now.toLocalDate()
        return when {
            now.hour < Dawn -> day.minusDays(1).atTime(Dusk, 0)
            now.hour < Dusk -> day.atTime(Dawn, 0)
            else -> day.atTime(Dusk, 0)
        }
    }

    private companion object {
        const val Dawn = 5
        const val Dusk = 17
        const val Automatic = "automaticTheme"
        const val OverridePeriod = "themeOverridePeriod"
    }
}
