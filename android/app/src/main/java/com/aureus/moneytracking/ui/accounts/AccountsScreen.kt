package com.aureus.moneytracking.ui.accounts

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import com.aureus.moneytracking.R
import com.aureus.moneytracking.ui.settings.PreferenceGroup
import com.aureus.moneytracking.ui.settings.PreferenceHeader
import com.aureus.moneytracking.ui.settings.Destination
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.aureus.moneytracking.contract.DEFAULT_ACCOUNT_ID
import com.aureus.moneytracking.contract.HistoryQuery
import com.aureus.moneytracking.contract.MoneyAccount
import com.aureus.moneytracking.contract.TransactionType
import com.aureus.moneytracking.domain.LedgerQueries
import com.aureus.moneytracking.ui.AppActions
import com.aureus.moneytracking.ui.EntryRequest
import com.aureus.moneytracking.ui.Page
import com.aureus.moneytracking.ui.ScreenState
import com.aureus.moneytracking.ui.design.*
import java.math.BigInteger

@Composable
fun AccountsScreen(state: ScreenState, actions: AppActions, hidden: Boolean) {
    key(state.ready.generation) {
        var editing by rememberSaveable { mutableStateOf<String?>(null) }
        var adding by rememberSaveable { mutableStateOf(false) }
        var deleting by rememberSaveable { mutableStateOf<String?>(null) }
        val tap = rememberTapSound()
        val snapshot = state.snapshot
        val balances = remember(snapshot, state.now, state.zone) {
            LedgerQueries.balances(snapshot, state.now, state.zone)
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHigh).safeDrawingPadding().imePadding(),
            state = rememberLazyListState(),
            contentPadding = PaddingValues(start = PageGutter, end = PageGutter, bottom = 24.dp),
        ) {
            item {
                PreferenceHeader("Akun", actions::back, "Tambah akun", if (state.busy) null else ({ tap(); adding = true }))
                Column(Modifier.fillMaxWidth().background(Color(0xFFD5ECFF), RoundedCornerShape(21.dp)).padding(16.dp)) {
                    Text("Total saldo per ${dateLabel(state.today)}", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Balance(balances.values.fold(BigInteger.ZERO, BigInteger::add), hidden, Modifier.padding(top = 4.dp))
                }
            }
            items(snapshot.accounts, key = { it.id }) { account ->
                AccountRow(
                    account = account,
                    balance = balances.getValue(account.id),
                    hidden = hidden,
                    busy = state.busy,
                    onHistory = { actions.showHistory(HistoryQuery(accountId = account.id)) },
                    onTransfer = {
                        actions.entry(EntryRequest.New(TransactionType.TRANSFER, accountId = account.id))
                    },
                    onEdit = { tap(); editing = account.id },
                )
            }
            item {
                Spacer(Modifier.height(12.dp))
                PreferenceGroup { Destination("Anggaran", R.drawable.glyph_budget, divider = false) { actions.open(Page.BUDGETS) } }
            }
        }
        if (adding) AccountForm(state, actions, null, onDismiss = { adding = false })
        snapshot.accounts.firstOrNull { it.id == editing }?.let { account ->
            key(account.id) {
                AccountForm(state, actions, account, onDismiss = { editing = null },
                    onDelete = if (account.id == DEFAULT_ACCOUNT_ID) null else ({ deleting = account.id }))
            }
        }
        snapshot.accounts.firstOrNull { it.id == deleting }?.let { account ->
            val dismiss = { if (!state.busy) deleting = null }
            AlertDialog(
                onDismissRequest = dismiss,
                title = { Text("Hapus akun?") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(account.name, style = MaterialTheme.typography.titleMedium)
                        Text("Akun hanya bisa dihapus jika tidak dipakai oleh transaksi, favorit, atau langganan. Riwayat tidak akan dihapus.")
                        Text(if (hidden) "Saldo awal juga akan dihapus." else "Saldo awal ${rupiah(account.openingBalance)} juga akan dihapus.")
                    }
                },
                dismissButton = { MotionTextButton(onClick = { tap(); dismiss() }, enabled = !state.busy) { Text("Batal") } },
                confirmButton = {
                    MotionTextButton(
                        enabled = !state.busy && account.id != DEFAULT_ACCOUNT_ID,
                        onClick = {
                            val id = account.id
                            actions.write("Akun dihapus", onCommitted = { deleting = null; editing = null }) { generation ->
                                deleteAccount(id, generation)
                            }
                        },
                    ) { Text("Hapus", color = MaterialTheme.colorScheme.error) }
                },
            )
        }
    }
}

@Composable
private fun Balance(value: BigInteger, hidden: Boolean, modifier: Modifier) {
    Text(if (hidden) "Rp •••••" else rupiah(value), modifier, textAlign = TextAlign.Start,
        style = MaterialTheme.typography.headlineSmall.copy(letterSpacing = (-.9).sp))
}

@Composable
private fun AccountRow(
    account: MoneyAccount,
    balance: BigInteger,
    hidden: Boolean,
    busy: Boolean,
    onHistory: () -> Unit,
    onTransfer: () -> Unit,
    onEdit: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(top = 12.dp).background(Color.White, RoundedCornerShape(21.dp))
        .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp)) {
        Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ArtBadge("account-wallet")
                Column(Modifier.weight(1f)) {
                    Text(account.name, style = MaterialTheme.typography.titleMedium)
                    if (account.id == DEFAULT_ACCOUNT_ID) Text("Akun bawaan", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                MotionIconButton(onClick = onEdit, enabled = !busy,
                    modifier = Modifier.size(44.dp).background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)) {
                    Icon(painterResource(R.drawable.glyph_edit), "Edit akun ${account.name}", Modifier.size(18.dp))
                }
            }
            Balance(balance, hidden, Modifier.padding(vertical = 13.dp))
        }
        HorizontalDivider()
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MotionTextButton(onClick = onHistory, modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                .semantics { contentDescription = "Riwayat akun ${account.name}" }) {
                Icon(painterResource(R.drawable.glyph_clock), null, Modifier.size(17.dp))
                Text("Riwayat", Modifier.padding(start = 6.dp))
            }
            MotionTextButton(onClick = onTransfer, enabled = !busy, modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                .semantics { contentDescription = "Transfer dari ${account.name}" }) {
                Icon(painterResource(R.drawable.glyph_transfer), null, Modifier.size(17.dp))
                Text("Transfer", Modifier.padding(start = 6.dp))
            }
        }
    }
}

@Composable
internal fun AccountForm(
    state: ScreenState,
    actions: AppActions,
    original: MoneyAccount?,
    onDismiss: () -> Unit,
    onCreated: ((String) -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
) {
    var name by rememberSaveable { mutableStateOf(original?.name.orEmpty()) }
    val initialAmount = (original?.openingBalance ?: 0L).toBigInteger().abs().toString()
    val initialNegative = (original?.openingBalance ?: 0L) < 0
    var amount by rememberSaveable { mutableStateOf(initialAmount) }
    var negative by rememberSaveable { mutableStateOf(initialNegative) }
    val magnitude = moneyInput(amount, allowZero = true)
    val normalized = name.trim()
    val nameError = when {
        name.isNotEmpty() && normalized.isEmpty() -> "Isi nama akun."
        normalized.length > 100 -> "Maksimal 100 karakter."
        else -> null
    }
    DraftSheet(
        title = if (original == null) "Tambah akun" else "Edit akun",
        dirty = name != original?.name.orEmpty() || amount != initialAmount || negative != initialNegative,
        busy = state.busy,
        canSave = normalized.isNotEmpty() && nameError == null && magnitude != null,
        onDismiss = onDismiss,
        onDelete = onDelete,
        onSave = {
            val openingBalance = magnitude?.let { if (negative) -it else it }
            if (openingBalance != null && normalized.isNotEmpty()) {
                val updated = original?.copy(name = normalized, openingBalance = openingBalance)
                var created: String? = null
                actions.write(if (original == null) "Akun ditambahkan" else "Akun disimpan", onCommitted = {
                    onDismiss()
                    created?.let { onCreated?.invoke(it) }
                }) { generation ->
                    if (updated == null) addAccount(normalized, openingBalance, generation).also { result ->
                        if (result is com.aureus.moneytracking.contract.WriteResult.Committed) {
                            val latest = this.state.value as? com.aureus.moneytracking.contract.LedgerState.Ready
                            created = latest?.snapshot?.accounts?.find { it.name == normalized }?.id
                        }
                    }
                    else updateAccount(updated, generation)
                }
            }
        },
    ) {
        val focus = LocalFocusManager.current
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            modifier = Modifier.fillMaxWidth(),
            enabled = !state.busy,
            singleLine = true,
            label = { Text("Nama akun") },
            supportingText = { Text(nameError ?: "Misalnya BCA, GoPay, atau Tunai. Maksimal 100 karakter.") },
            isError = nameError != null,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = { focus.moveFocus(androidx.compose.ui.focus.FocusDirection.Down) }),
        )
        RupiahField("Saldo awal", amount, { amount = it }, enabled = !state.busy, allowZero = true)
        val tap = rememberTapSound()
        PreferenceSwitch("Saldo awal negatif", negative, !state.busy) { tap(); negative = it }
        Text(
            if (original == null) "Saldo awal boleh Rp0. Ini bukan transaksi baru."
            else "Mengubah saldo awal akan mengubah saldo akun, tanpa menambah atau menghapus transaksi.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
