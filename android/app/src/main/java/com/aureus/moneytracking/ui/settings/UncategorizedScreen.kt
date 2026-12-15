package com.aureus.moneytracking.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aureus.moneytracking.contract.UNCATEGORIZED
import com.aureus.moneytracking.ui.AppActions
import com.aureus.moneytracking.ui.EntryRequest
import com.aureus.moneytracking.ui.ScreenState
import com.aureus.moneytracking.ui.design.ScreenHeader
import com.aureus.moneytracking.ui.design.dateLabel
import com.aureus.moneytracking.ui.history.LedgerEntry
import com.aureus.moneytracking.ui.history.LedgerList
import com.aureus.moneytracking.ui.history.TransactionAmount
import com.aureus.moneytracking.ui.history.label

@Composable
internal fun UncategorizedScreen(state: ScreenState, actions: AppActions) {
    val data = state.snapshot
    Column(Modifier.navigationBarsPadding()) {
        LedgerList(
            state, selection = Unit, bottomPadding = 14.dp, background = MaterialTheme.colorScheme.surfaceContainerHigh,
            load = { data.transactions.filter { it.category == null }.sortedByDescending { it.date } },
            header = { rows ->
                Column(Modifier.padding(bottom = 14.dp)) {
                    ScreenHeader(UNCATEGORIZED, onBack = actions::back)
                    if (rows != null) SupportingText(
                        if (rows.isEmpty()) "Semua transaksi sudah punya kategori."
                        else "${rows.size} transaksi. Ketuk transaksi untuk memilih kategori baru."
                    )
                }
            },
        ) { rows ->
            val accounts = data.accounts.associate { it.id to it.name }
            itemsIndexed(rows, key = { _, row -> "transaction:${row.id}" }) { index, row ->
                val date = dateLabel(row.date.atZone(state.zone).toLocalDate())
                LedgerEntry(
                    row.description, "${row.type.label} · ${accounts.getValue(row.accountId)} · $date", "other",
                    first = index == 0, last = index == rows.lastIndex,
                    onClick = { actions.entry(EntryRequest.Edit(row.id)) },
                ) { TransactionAmount(row) }
            }
        }
    }
}
