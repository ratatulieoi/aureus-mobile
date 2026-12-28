package com.aureus.moneytracking.ui.entry

import androidx.compose.runtime.saveable.listSaver
import com.aureus.moneytracking.contract.*
import com.aureus.moneytracking.domain.AmountExpression
import com.aureus.moneytracking.domain.Categories
import com.aureus.moneytracking.domain.jsTrim
import com.aureus.moneytracking.ui.EntryRequest
import java.time.LocalDate

internal sealed interface EntryCheck {
    data object Incomplete : EntryCheck
    data object NeedsCategory : EntryCheck
    class Ready(val draft: TransactionDraft) : EntryCheck
}

internal data class EntryForm(
    val type: TransactionType,
    val category: String,
    val date: LocalDate,
    val accountId: String,
    val amount: String = "",
    val description: String = "",
    val toAccountId: String? = null,
    val fee: String = "",
) {
    val transfer get() = type == TransactionType.TRANSFER

    fun changeType(next: TransactionType, catalog: CategoryCatalog): EntryForm = copy(
        type = next,
        category = when {
            next == TransactionType.TRANSFER -> TRANSFER_CATEGORY
            !transfer && category in Categories.list(catalog, next) -> category
            else -> ""
        },
    )

    fun validate(snapshot: LedgerSnapshot, original: Transaction?, today: LocalDate, originalDay: LocalDate?): EntryCheck {
        val value = AmountExpression.evaluate(amount) ?: return EntryCheck.Incomplete
        val source = snapshot.accounts.find { it.id == accountId } ?: return EntryCheck.Incomplete
        val destination = if (transfer) {
            snapshot.accounts.find { it.id == toAccountId && it.id != accountId } ?: return EntryCheck.Incomplete
        } else null
        val charge = if (transfer && fee.isNotEmpty()) {
            AmountExpression.evaluate(fee, allowZero = true) ?: return EntryCheck.Incomplete
        } else 0L
        if (date > today && date != originalDay) return EntryCheck.Incomplete
        val note = description.jsTrim().ifEmpty {
            if (original != null) return EntryCheck.Incomplete
            if (destination != null) "Transfer dari ${source.name} ke ${destination.name}" else category
        }
        val retained = original?.type == type && original.category == category
        if (!retained && category !in Categories.list(snapshot.categories, type)) {
            return if (transfer) EntryCheck.Incomplete else EntryCheck.NeedsCategory
        }
        return EntryCheck.Ready(TransactionDraft(type, value, category, note, date, source.id, destination?.id, charge))
    }

    companion object {
        val Saver = listSaver<EntryForm, String>(
            save = { listOf(it.type.name, it.category, it.date.toString(), it.accountId, it.amount, it.description, it.toAccountId.orEmpty(), it.fee) },
            restore = {
                EntryForm(TransactionType.valueOf(it[0]), it[1], LocalDate.parse(it[2]), it[3], it[4], it[5], it[6].ifEmpty { null }, it[7])
            },
        )

        fun new(request: EntryRequest.New, today: LocalDate) = EntryForm(
            request.type, if (request.type == TransactionType.TRANSFER) TRANSFER_CATEGORY else request.category.orEmpty(),
            today, request.accountId,
        )
    }
}

internal fun Transaction.form(day: LocalDate) = EntryForm(
    type, categoryKey, day, accountId, amount.toString(), description, toAccountId, fee.takeIf { it != 0L }?.toString().orEmpty(),
)

internal fun TransactionTemplate.form(day: LocalDate) = draft(day).run {
    EntryForm(type, category, date, accountId, amount.toString(), description, toAccountId, fee.takeIf { it != 0L }?.toString().orEmpty())
}
