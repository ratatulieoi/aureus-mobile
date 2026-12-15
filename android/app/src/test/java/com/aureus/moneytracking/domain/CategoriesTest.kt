package com.aureus.moneytracking.domain

import com.aureus.moneytracking.contract.*
import com.aureus.moneytracking.contract.TransactionType.*
import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class CategoriesTest {
    private val catalog = Categories.defaults()
    private val draft = TransactionDraft(EXPENSE, 15_000, "Belanja", "Nasi", LocalDate.of(2026, 3, 15))
    private val original = Transaction("tx", EXPENSE, 15_000, "Belanja", "Nasi", Instant.parse("2026-03-15T05:00:00Z"))

    @Test fun defaultOrderAndNormalizedPerTypeNamesMatchTheShippedCatalog() {
        assertEquals(listOf("Gaji", "Bonus", "Penjualan", "Investasi", "Freelance", "Pemasukan Lain"), catalog.income)
        assertEquals(
            listOf("Makanan & Minuman", "Transportasi", "Belanja", "Tagihan", "Kesehatan", "Hiburan",
                "Pendidikan", "Rumah Tangga", "Komunikasi", "Lainnya"),
            catalog.expense,
        )
        val added = Categories.add(catalog, EXPENSE, "\uFEFF Ｄana\u00A0 \t sosial \n")
        assertEquals("Dana sosial", added.expense.last())
        assertFalse("Dana sosial" in catalog.expense)
        assertEquals("Dana sosial", Categories.add(added, INCOME, "Dana sosial").income.last())
        for (invalid in listOf("dana  SOSIAL", "transportasi", "ＬANGGANAN", "Biaya  TRANSFER", "\uFEFF\u00A0", "x".repeat(101))) {
            assertThrows(BackupValidationException::class.java) { Categories.add(added, EXPENSE, invalid) }
        }
        val many = (1..201).map { "Kategori $it" }
        assertEquals(202, Categories.add(Categories.replace(catalog, EXPENSE, many), EXPENSE, "Baru").expense.size)
    }

    @Test fun deletionPreservesOriginalHistoryAndPinsButDoesNotAuthorizeNewPayments() {
        val removed = Categories.replace(catalog, EXPENSE, catalog.expense - "Belanja")
        val pin = TransactionTemplate("pin", EXPENSE, 15_000, "Belanja", "Nasi")
        val snapshot = LedgerSnapshot(
            listOf(original), emptyList(), removed, emptyList(), NotificationPreferences(false), templates = listOf(pin),
        )
        validateLedger(snapshot)
        val afterDeletion = snapshot.copy(transactions = emptyList())
        validateLedger(afterDeletion)
        assertEquals(draft, afterDeletion.templates.single().draft(draft.date))
        Categories.validateDraft(draft.copy(description = "Diperbarui"), removed, original)
        Categories.validateDraft(draft.copy(category = "Tagihan"), removed, original)
        Categories.validateDraft(draft.copy(type = INCOME, category = "Gaji"), removed, original)
        assertThrows(BackupValidationException::class.java) { Categories.validateDraft(pin.draft(draft.date), removed, null) }
        assertThrows(BackupValidationException::class.java) { Categories.validateDraft(draft.copy(type = INCOME), removed, original) }
        assertThrows(BackupValidationException::class.java) { Categories.validateDraft(draft.copy(category = "Lama"), removed, original) }
        val renewal = draft.copy(category = "Langganan")
        Categories.validateDraft(renewal, removed, original.copy(category = "Langganan"))
        assertThrows(BackupValidationException::class.java) { Categories.validateDraft(renewal, removed, null) }
        Categories.validateDraft(draft, Categories.add(removed, EXPENSE, "Belanja"), null)
    }

    @Test fun transferIsNotAnEditableCatalogOrAnOrdinaryExpense() {
        assertEquals(listOf("Transfer"), Categories.list(catalog, TRANSFER))
        assertThrows(BackupValidationException::class.java) { Categories.add(catalog, TRANSFER, "Baru") }
        assertThrows(BackupValidationException::class.java) { Categories.replace(catalog, TRANSFER, emptyList()) }
        val transfer = draft.copy(type = TRANSFER, category = "Transfer", toAccountId = "bank")
        Categories.validateDraft(transfer, catalog, null)
        Categories.validateDraft(transfer.copy(amount = MAX_AMOUNT, fee = MAX_AMOUNT), catalog, original)
        for (bad in listOf(
            transfer.copy(category = "Belanja"), transfer.copy(toAccountId = null), transfer.copy(toAccountId = "main"),
            transfer.copy(toAccountId = " "), transfer.copy(accountId = "bank 2"), transfer.copy(fee = -1),
            transfer.copy(fee = MAX_AMOUNT + 1), draft.copy(fee = 1), draft.copy(toAccountId = "bank"),
        )) assertThrows(BackupValidationException::class.java) { Categories.validateDraft(bad, catalog, null) }
    }

    @Test fun draftsAcceptWholeRupiahAndRequireAPresentCategoryAndDescription() {
        Categories.validateDraft(draft.copy(amount = 1, category = " Belanja ", description = " \uFEFFNasi "), catalog, null)
        Categories.validateDraft(draft.copy(amount = MAX_AMOUNT, description = "x".repeat(500)), catalog, null)
        for (bad in listOf(
            draft.copy(amount = 0), draft.copy(amount = -1), draft.copy(amount = MAX_AMOUNT + 1),
            draft.copy(description = "x".repeat(501)), draft.copy(description = " \u00A0\uFEFF"),
            draft.copy(category = ""), draft.copy(category = "belanja"), draft.copy(category = "Gaji"),
        )) assertThrows(BackupValidationException::class.java) { Categories.validateDraft(bad, catalog, null) }
        assertThrows(BackupValidationException::class.java) { Categories.validateDraft(draft, CategoryCatalog(emptyList(), emptyList()), null) }
    }
}
