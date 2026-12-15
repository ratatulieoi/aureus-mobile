package com.aureus.moneytracking.ui

import com.aureus.moneytracking.contract.HistoryQuery
import com.aureus.moneytracking.contract.LedgerPeriod
import com.aureus.moneytracking.contract.TransactionType
import com.aureus.moneytracking.ui.dock.DockTab
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test

class NavigationTest {
    private val april = YearMonth.of(2026, 4)
    private val may = april.plusMonths(1)

    @Test fun reportAndHistoryFollowTheClockUntilAMonthIsSelected() {
        val nav = Navigation("a").filter(HistoryQuery(month = april, text = "air"), april)
        assertEquals(may, nav.history(may).month)
        val filtered = nav.report(april).period(LedgerPeriod.Rolling(7))
        assertEquals(april, filtered.history(may).month)
        assertEquals("air", filtered.history(may).text)
        val all = filtered.filter(HistoryQuery(), may)
        assertNull(all.history(may).month)
        assertEquals(april, all.reportMonth(may))
        assertEquals(LedgerPeriod.Rolling(7), all.period)
    }

    @Test fun backRestoresTheCallingScreenAndAnEntryKeepsItsKeyAcrossRecreation() {
        val report = Navigation("a").select(DockTab.REPORTS)
        val query = HistoryQuery(month = april, type = TransactionType.EXPENSE, category = "Tagihan")
        val drill = report.drill(query, april)
        assertEquals(DockTab.HISTORY, drill.visibleTab)
        assertEquals(query, drill.history(april))
        val entry = drill.entry(EntryRequest.Edit("id"))
        val nested = entry.open(Page.ACCOUNTS)
        val bytes = ByteArrayOutputStream()
        ObjectOutputStream(bytes).use { it.writeObject(nested) }
        val restored = ObjectInputStream(ByteArrayInputStream(bytes.toByteArray())).use { it.readObject() as Navigation }
        assertEquals(entry.screenKey, restored.back().screenKey)
        assertEquals(EntryRequest.Edit("id"), restored.back().current?.entry)
        assertEquals(drill.screenKey, restored.back().back().screenKey)
        assertEquals(DockTab.REPORTS, restored.back().back().back().visibleTab)
        assertFalse(report.back().canGoBack)
        assertNotEquals(entry.screenKey, entry.back().entry(EntryRequest.Edit("id")).screenKey)
    }

    @Test fun midnightUsesLocalDaysRatherThanFixedTwentyFourHourIntervals() {
        val zone = ZoneId.of("America/New_York")
        assertEquals(TimeUnit.HOURS.toMillis(23), LocalClock(Instant.parse("2026-03-08T05:00:00Z"), zone).untilMidnight())
        assertEquals(TimeUnit.HOURS.toMillis(25), LocalClock(Instant.parse("2026-11-01T04:00:00Z"), zone).untilMidnight())
    }
}
