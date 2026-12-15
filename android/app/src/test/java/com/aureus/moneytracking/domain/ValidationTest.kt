package com.aureus.moneytracking.domain

import com.aureus.moneytracking.contract.*
import com.aureus.moneytracking.contract.TransactionType.*
import java.time.Instant
import java.time.LocalDate
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ValidationTest {
    private val main = MoneyAccount("main", "Utama", -999_999_999_999_999L)
    private val bank = MoneyAccount("bank", "Bank saya", 999_999_999_999_999L)
    private val date = Instant.parse("2026-03-01T00:00:00Z")
    private val transfer = Transaction("tx", TRANSFER, 150_000, "Transfer", "Isi dompet", date, "bank", "main", 2_500)
    private val pin = TransactionTemplate("pin", TRANSFER, 150_000, "Transfer", "Isi dompet", "bank", "main", 2_500)
    private val day = LocalDate.of(2026, 1, 1)
    private val sub = Subscription("sub", "Musik", 0, day, 30, day.plusDays(30), "biru", "bank")
    private val note = AppNotification("note", "Tagihan", "{name}", 0, "09:30", listOf("sub"))
    private val budget = CategoryBudget("Tagihan", 50_000)
    private val ledger = LedgerSnapshot(
        listOf(transfer), listOf(sub), Categories.defaults(), listOf(note), NotificationPreferences(false),
        listOf(main, bank), listOf(pin), listOf(budget), monthStartDay = 31,
    )

    private fun rejects(snapshot: LedgerSnapshot) {
        assertThrows(BackupValidationException::class.java) { validateLedger(snapshot) }
    }

    @Test fun digitStringsAreOptInAndDecimalsNeverRoundToWholeRupiah() {
        assertEquals(999_999_999_999_999L, integer(JsonPrimitive(" 999999999999999 "), "amount", 1, MAX_AMOUNT, true))
        assertEquals(-1L, integer(JsonPrimitive(-1), "openingBalance", -MAX_AMOUNT, MAX_AMOUNT))
        assertEquals(3L, integer(JsonPrimitive(3.0), "amount", 1, MAX_AMOUNT))
        assertThrows(BackupValidationException::class.java) { integer(JsonPrimitive("100"), "amount", 1, MAX_AMOUNT) }
        for (bad in listOf(
            JsonNull, JsonPrimitive(false), JsonPrimitive(12.5), JsonPrimitive(0), JsonPrimitive(1_000_000_000_000_000L),
            JsonPrimitive(""), JsonPrimitive("100abc"), JsonPrimitive("1,000"), JsonPrimitive("1.000"),
            JsonPrimitive("+1"), JsonPrimitive("-1"), JsonPrimitive("1e3"), JsonPrimitive("NaN"),
        )) assertThrows(BackupValidationException::class.java) { integer(bad, "amount", 1, MAX_AMOUNT, true) }
    }

    @Test fun theMainAccountIsRequiredAndEveryReferenceProtectsItsAccountFromDeletion() {
        validateLedger(ledger)
        val empty = ledger.copy(transactions = emptyList(), templates = emptyList(), subscriptions = emptyList(), notifications = emptyList())
        rejects(empty.copy(accounts = listOf(bank)))
        for (bad in listOf(
            bank.copy(id = "main"), bank.copy(id = " "), bank.copy(id = " bad "), bank.copy(name = " "),
            bank.copy(name = "Ｕｔａｍａ"), bank.copy(name = "x".repeat(101)), bank.copy(openingBalance = Long.MIN_VALUE),
            bank.copy(openingBalance = -1_000_000_000_000_000L), bank.copy(openingBalance = 1_000_000_000_000_000L),
        )) rejects(empty.copy(accounts = listOf(main, bad)))
        val onlyMain = empty.copy(accounts = listOf(main))
        validateLedger(onlyMain)
        rejects(onlyMain.copy(transactions = listOf(transfer)))
        rejects(onlyMain.copy(transactions = listOf(transfer.copy(accountId = "main", toAccountId = "bank"))))
        rejects(onlyMain.copy(templates = listOf(pin)))
        rejects(onlyMain.copy(templates = listOf(pin.copy(accountId = "main", toAccountId = "bank"))))
        rejects(onlyMain.copy(subscriptions = listOf(sub)))
    }

    @Test fun corruptRecordsAndInvalidPinsCannotBypassTheDraftRules() {
        val expense = transfer.copy(type = EXPENSE, category = "Kategori lama", toAccountId = null, fee = 0)
        validateLedger(ledger.copy(transactions = listOf(expense), templates = listOf(pin.copy(amount = MAX_AMOUNT, fee = MAX_AMOUNT))))
        for (bad in listOf(
            transfer.copy(id = "x".repeat(129)), transfer.copy(id = "bad/id"), transfer.copy(id = " id"),
            transfer.copy(amount = 0), transfer.copy(amount = MAX_AMOUNT + 1), transfer.copy(category = "Belanja"),
            transfer.copy(date = date.plusNanos(1)), transfer.copy(date = Instant.parse("0000-12-31T23:59:59Z")),
            transfer.copy(toAccountId = "bank"), transfer.copy(toAccountId = null), transfer.copy(fee = -1),
            transfer.copy(fee = MAX_AMOUNT + 1), expense.copy(toAccountId = "main"), expense.copy(fee = 1),
            expense.copy(description = " "), expense.copy(category = "x".repeat(101)),
        )) rejects(ledger.copy(transactions = listOf(bad)))
        for (bad in listOf(
            pin.copy(id = ""), pin.copy(amount = 0), pin.copy(category = "Tagihan"), pin.copy(fee = -1),
            pin.copy(accountId = "missing"), pin.copy(toAccountId = null), pin.copy(toAccountId = "bank"),
            pin.copy(type = INCOME), pin.copy(description = "x".repeat(501)),
        )) rejects(ledger.copy(templates = listOf(bad)))
        rejects(ledger.copy(transactions = listOf(transfer, transfer)))
        rejects(ledger.copy(templates = listOf(pin, pin)))
        rejects(ledger.copy(subscriptions = listOf(sub, sub)))
        rejects(ledger.copy(notifications = listOf(note, note)))
        rejects(ledger.copy(notifications = listOf(note.copy(subscriptionIds = listOf("missing")))))
        rejects(ledger.copy(notifications = listOf(note.copy(subscriptionIds = listOf("sub", "sub")))))
    }

    @Test fun removingACategoryRequiresDeletingItsBudgetButNotItsHistory() {
        val categories = ledger.categories.copy(expense = ledger.categories.expense - "Tagihan")
        val row = Transaction("bill", EXPENSE, 150_000, "Tagihan", "Listrik", date)
        val removed = ledger.copy(categories = categories, transactions = listOf(row))
        rejects(removed)
        validateLedger(removed.copy(budgets = emptyList(), monthStartDay = 1))
        for (bad in listOf(
            listOf(budget, budget), listOf(budget.copy(amount = 0)), listOf(budget.copy(amount = MAX_AMOUNT + 1)),
            listOf(budget.copy(category = "Gaji")), listOf(budget.copy(category = "tagihan")),
        )) rejects(ledger.copy(budgets = bad))
        rejects(ledger.copy(monthStartDay = 0))
        rejects(ledger.copy(monthStartDay = 32))
        rejects(ledger.copy(categories = CategoryCatalog(listOf("Gaji", "GAJI"), emptyList())))
        rejects(ledger.copy(categories = CategoryCatalog(emptyList(), listOf("Tagihan", "Langganan"))))
    }

    @Test fun freezingCopiesAllSourceListsIncludingNestedAssignmentsAndExposesNoMutableView() {
        val links = mutableListOf("sub")
        val mutable = ledger.copy(
            transactions = mutableListOf(transfer), subscriptions = mutableListOf(sub),
            categories = CategoryCatalog(mutableListOf("Gaji"), mutableListOf("Tagihan")),
            notifications = mutableListOf(note.copy(subscriptionIds = links)), accounts = mutableListOf(main, bank),
            templates = mutableListOf(pin), budgets = mutableListOf(budget),
        )
        fun lists(snapshot: LedgerSnapshot) = with(snapshot) {
            listOf(transactions, subscriptions, categories.income, categories.expense, notifications, accounts, templates,
                budgets, notifications.single().subscriptionIds)
        }
        val frozen = mutable.frozen()
        lists(mutable).forEach { (it as MutableList<*>).clear() }
        assertEquals(ledger.copy(categories = CategoryCatalog(listOf("Gaji"), listOf("Tagihan"))), frozen)
        lists(frozen).forEach { list ->
            assertThrows(UnsupportedOperationException::class.java) { (list as MutableList<*>).clear() }
        }
    }
}
