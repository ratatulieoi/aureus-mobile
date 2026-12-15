package com.aureus.moneytracking.ui.accounts

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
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
fun AccountsScreen(state: ScreenState, actions: AppActions) {
    key(state.ready.generation) {
        var editing by rememberSaveable { mutableStateOf<String?>(null) }
        var adding by rememberSaveable { mutableStateOf(false) }
        var deleting by rememberSaveable { mutableStateOf<String?>(null) }
        val snapshot = state.snapshot
        val balances = remember(snapshot, state.now, state.zone) {
            LedgerQueries.balances(snapshot, state.now, state.zone)
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize().safeDrawingPadding().imePadding(),
            state = rememberLazyListState(),
            contentPadding = PaddingValues(start = PageGutter, end = PageGutter, bottom = 24.dp),
        ) {
            item {
                ScreenHeader("Akun", onBack = actions::back)
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.secondaryContainer) {
                    Column(Modifier.fillMaxWidth().padding(18.dp)) {
                        Text("Total saldo per ${dateLabel(state.today)}", style = MaterialTheme.typography.labelLarge)
                        MoneyText(balances.values.fold(BigInteger.ZERO, BigInteger::add), style = MaterialTheme.typography.headlineMedium)
                    }
                }
                PrimaryButton("Tambah akun", { adding = true }, Modifier.padding(vertical = 12.dp), enabled = !state.busy)
                TextButton(onClick = { actions.open(Page.BUDGETS) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Anggaran pengeluaran")
                }
                SectionLabel("Saldo per ${dateLabel(state.today)}", Modifier.padding(top = 8.dp, bottom = 8.dp))
            }
            items(snapshot.accounts, key = { it.id }) { account ->
                AccountRow(
                    account = account,
                    balance = balances.getValue(account.id),
                    busy = state.busy,
                    onHistory = { actions.showHistory(HistoryQuery(accountId = account.id)) },
                    onTransfer = {
                        actions.entry(EntryRequest.New(TransactionType.TRANSFER, accountId = account.id))
                    },
                    onEdit = { editing = account.id },
                    onDelete = { deleting = account.id },
                )
            }
        }
        if (adding) AccountForm(state, actions, null, onDismiss = { adding = false })
        snapshot.accounts.firstOrNull { it.id == editing }?.let { account ->
            key(account.id) { AccountForm(state, actions, account, onDismiss = { editing = null }) }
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
                        Text("Saldo awal ${rupiah(account.openingBalance)} juga akan dihapus.")
                    }
                },
                dismissButton = { TextButton(onClick = dismiss, enabled = !state.busy) { Text("Batal") } },
                confirmButton = {
                    TextButton(
                        enabled = !state.busy && account.id != DEFAULT_ACCOUNT_ID,
                        onClick = {
                            val id = account.id
                            actions.write("Akun dihapus", onCommitted = { deleting = null }) { generation ->
                                deleteAccount(id, generation)
                            }
                        },
                    ) { Text("Hapus", color = MaterialTheme.colorScheme.error) }
                },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccountRow(
    account: MoneyAccount,
    balance: BigInteger,
    busy: Boolean,
    onHistory: () -> Unit,
    onTransfer: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    LedgerRow(
        account.name,
        subtitle = if (account.id == DEFAULT_ACCOUNT_ID) "Akun bawaan" else "Akun pribadi",
        art = "account-wallet",
        onClick = onHistory,
    ) { MoneyText(balance, color = if (balance.signum() < 0) MaterialTheme.colorScheme.error else LocalContentColor.current) }
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(
            onClick = onHistory,
            modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Riwayat akun ${account.name}" },
        ) { Text("Riwayat") }
        TextButton(
            onClick = onTransfer,
            enabled = !busy,
            modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Transfer dari ${account.name}" },
        ) { Text("Transfer dari ${account.name}") }
        TextButton(
            onClick = onEdit,
            enabled = !busy,
            modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Edit akun ${account.name}" },
        ) { Text("Edit") }
        if (account.id != DEFAULT_ACCOUNT_ID) {
            TextButton(
                onClick = onDelete,
                enabled = !busy,
                modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Hapus akun ${account.name}" },
            ) { Text("Hapus", color = MaterialTheme.colorScheme.error) }
        }
    }
    Spacer(Modifier.height(12.dp))
}

@Composable
internal fun AccountForm(
    state: ScreenState,
    actions: AppActions,
    original: MoneyAccount?,
    onDismiss: () -> Unit,
    onCreated: ((String) -> Unit)? = null,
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
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .toggleable(value = negative, enabled = !state.busy, role = Role.Checkbox, onValueChange = { negative = it })
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Checkbox(checked = negative, onCheckedChange = null)
            Text("Saldo awal negatif", style = MaterialTheme.typography.bodyLarge)
        }
        Text(
            if (original == null) "Saldo awal boleh Rp0. Ini bukan transaksi baru."
            else "Mengubah saldo awal akan mengubah saldo akun, tanpa menambah atau menghapus transaksi.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
