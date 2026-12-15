package com.aureus.moneytracking.ui.home

import com.aureus.moneytracking.contract.CategoryBudget
import com.aureus.moneytracking.contract.CategoryCatalog
import com.aureus.moneytracking.contract.LedgerPeriod
import com.aureus.moneytracking.contract.LedgerSnapshot
import com.aureus.moneytracking.contract.NotificationPreferences
import com.aureus.moneytracking.contract.Transaction
import com.aureus.moneytracking.contract.TransactionType.EXPENSE
import com.aureus.moneytracking.contract.TransactionType.INCOME
import com.aureus.moneytracking.contract.TransactionType.TRANSFER
import java.math.BigInteger
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeDataTest {
    private val zone = ZoneId.of("Asia/Jakarta")
    private val now = Instant.parse("2026-01-10T05:00:00Z")
    private val empty = LedgerSnapshot(
        transactions = emptyList(),
        subscriptions = emptyList(),
        categories = CategoryCatalog(listOf("Gaji"), listOf("Transportasi", "Belanja")),
        notifications = emptyList(),
        notificationPreferences = NotificationPreferences(false),
    )

    @Test fun emptyLedgerOffersRealCatalogCategoriesWithZeroCounts() {
        val data = homeData(empty, EXPENSE, LedgerPeriod.Rolling(1), now, zone)
        assertEquals(listOf("Transportasi", "Belanja"), data.categories.map { it.name })
        assertTrue(data.categories.all { it.amount == BigInteger.ZERO && it.count == 0L })
        assertTrue(data.recent.isEmpty())
        assertEquals(BigInteger.ZERO, data.summary.income)
        assertEquals(BigInteger.ZERO, data.summary.expense)
    }

    @Test fun manualCategoriesKeepLedgerRankingWithoutOfferingHistoricOrSystemNames() {
        val rows = listOf(
            Transaction("old", EXPENSE, 20, "Belanja", "Kemarin", now.minusSeconds(86_400)),
            Transaction("today", EXPENSE, 30, "Belanja", "Hari ini", now),
            Transaction("removed", EXPENSE, 40, "Warung", "Kategori lama", now),
            Transaction("subscription", EXPENSE, 50, "Langganan", "Musik", now),
            Transaction("transfer", TRANSFER, 1_000, "Transfer", "Pindah akun", now, toAccountId = "bank", fee = 10),
        )
        val data = homeData(empty.copy(transactions = rows), EXPENSE, LedgerPeriod.Rolling(1), now, zone)
        assertEquals(listOf("Belanja", "Transportasi"), data.categories.map { it.name })
        assertEquals(30.toBigInteger(), data.categories.first().amount)
        assertEquals(1L, data.categories.first().count)
        assertEquals(130.toBigInteger(), data.summary.expense)
    }

    @Test fun paydayAndRecentTransactionsRemainIndependentOfTheHomeFilter() {
        val rows = (1L..4L).map {
            Transaction("id$it", EXPENSE, it * 10, "Transportasi", "Perjalanan $it", now.minusSeconds(it))
        }
        val snapshot = empty.copy(transactions = rows, monthStartDay = 25, budgets = listOf(CategoryBudget("Transportasi", 500)))
        val data = homeData(snapshot, INCOME, LedgerPeriod.Month(YearMonth.of(2025, 1)), now, zone)
        assertEquals(BigInteger.ZERO, data.summary.expense)
        assertEquals(listOf("Gaji"), data.categories.map { it.name })
        assertEquals(listOf("id1", "id2", "id3"), data.recent.map { it.id })
        assertEquals(LocalDate.of(2025, 12, 25), data.budgets.start)
        assertEquals(LocalDate.of(2026, 1, 24), data.budgets.endInclusive)
        assertEquals(100.toBigInteger(), data.budgets.items.single().spent)
    }

    @Test fun rollingYearIsNotACalendarYear() {
        assertEquals("Hari ini", homePeriodLabel(LedgerPeriod.Rolling(1)))
        assertEquals("365 hari terakhir", homePeriodLabel(LedgerPeriod.Rolling(365)))
        assertEquals("Semua hingga hari ini", homePeriodLabel(LedgerPeriod.AllThroughToday))
        assertEquals("Desember 2025", homePeriodLabel(LedgerPeriod.Month(YearMonth.of(2025, 12))))
    }
}
