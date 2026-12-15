package com.aureus.moneytracking.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.aureus.moneytracking.contract.BackupValidationException
import com.aureus.moneytracking.contract.CategoryCatalog
import com.aureus.moneytracking.contract.TransactionType
import com.aureus.moneytracking.domain.Categories
import com.aureus.moneytracking.ui.AppActions
import com.aureus.moneytracking.ui.Page
import com.aureus.moneytracking.ui.ScreenState
import com.aureus.moneytracking.ui.design.*

@Composable
fun CategoriesScreen(state: ScreenState, actions: AppActions) {
    key(state.ready.generation) { CategoryList(state, actions) }
}

@Composable
private fun CategoryList(state: ScreenState, actions: AppActions) {
    var type by rememberSaveable {
        mutableStateOf(if (state.activeType == TransactionType.INCOME) TransactionType.INCOME else TransactionType.EXPENSE)
    }
    var adding by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    val names = Categories.list(state.snapshot.categories, type)
    val list = rememberLazyListState()
    LazyColumn(
        modifier = Modifier.fillMaxSize().safeDrawingPadding(),
        contentPadding = PaddingValues(start = PageGutter, end = PageGutter, bottom = 24.dp),
        state = list,
    ) {
        item {
            ScreenHeader("Kategori", onBack = actions::back)
            CategoryType(type, onSelect = { type = it })
            PrimaryButton("Tambah kategori", { adding = true }, Modifier.padding(vertical = 12.dp), enabled = !state.busy)
            if (names.isEmpty()) {
                SupportingText("Belum ada kategori ${type.label.lowercase()}. Tambahkan kategori untuk mencatat transaksi baru.")
            } else {
                SectionLabel("${names.size} kategori ${type.label.lowercase()}", Modifier.padding(top = 8.dp))
            }
        }
        items(names, key = { it }) { name ->
            LedgerRow(name, art = categoryArt(state.snapshot, name, type), onClick = { editing = name }) {
                IconButton(onClick = { deleting = name }, enabled = !state.busy) {
                    Icon(Icons.Outlined.DeleteOutline, "Hapus kategori $name", tint = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
    if (adding || editing != null) {
        AddCategory(state, actions, type, editing, onDismiss = { adding = false; editing = null }, onSaved = { savedType ->
            type = savedType
            adding = false
            editing = null
            list.requestScrollToItem(Categories.list(state.snapshot.categories, savedType).size + 1)
        })
    }
    deleting?.let { name ->
        val budgeted = type == TransactionType.EXPENSE && state.snapshot.budgets.any { it.category == name }
        val affected = remember(state.snapshot.transactions, type, name) {
            state.snapshot.transactions.count { it.type == type && it.category == name }
        }
        val dismiss = { deleting = null }
        AlertDialog(
            onDismissRequest = dismiss,
            title = { Text(if (budgeted) "Masih ada anggaran" else "Hapus kategori?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${type.label}: $name", style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (budgeted) "Hapus anggaran untuk kategori ini terlebih dahulu."
                        else if (affected > 0) "$affected transaksi akan masuk ke Tanpa kategori. Saldo dan catatan tidak berubah."
                        else "Kategori ini tidak akan muncul untuk transaksi baru. Favorit tetap tersimpan.",
                    )
                }
            },
            dismissButton = { TextButton(onClick = dismiss) { Text("Batal") } },
            confirmButton = {
                if (budgeted) {
                    TextButton(onClick = { dismiss(); actions.open(Page.BUDGETS) }) { Text("Buka anggaran") }
                } else {
                    TextButton(
                        enabled = !state.busy && name in names,
                        onClick = {
                            val selected = type
                            actions.write("Kategori dihapus", onCommitted = dismiss) { generation ->
                                removeCategory(selected, name, generation)
                            }
                        },
                    ) { Text("Hapus", color = MaterialTheme.colorScheme.error) }
                }
            },
        )
    }
}

private val TransactionType.label: String
    get() = if (this == TransactionType.INCOME) "Pemasukan" else "Pengeluaran"

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryType(type: TransactionType, enabled: Boolean = true, onSelect: (TransactionType) -> Unit) {
    FlowRow(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (option in listOf(TransactionType.EXPENSE, TransactionType.INCOME)) {
            FilterChip(
                selected = type == option,
                onClick = { onSelect(option) },
                enabled = enabled,
                label = { Text(option.label) },
                modifier = Modifier.heightIn(min = 48.dp),
            )
        }
    }
}

internal fun categoryError(catalog: CategoryCatalog, type: TransactionType, name: String): String? = try {
    Categories.add(catalog, type, name)
    null
} catch (invalid: BackupValidationException) {
    invalid.message?.substringAfter(": ") ?: "Nama kategori tidak valid."
}

@Composable
private fun AddCategory(
    state: ScreenState,
    actions: AppActions,
    initialType: TransactionType,
    original: String?,
    onDismiss: () -> Unit,
    onSaved: (TransactionType) -> Unit,
) {
    var type by rememberSaveable { mutableStateOf(initialType) }
    var name by rememberSaveable { mutableStateOf(original.orEmpty()) }
    val initialIcon = original?.let { categoryArt(state.snapshot, it, type) } ?: "other"
    var art by rememberSaveable { mutableStateOf(initialIcon) }
    val budgeted = original != null && type == TransactionType.EXPENSE && state.snapshot.budgets.any { it.category == original }
    var discard by rememberSaveable { mutableStateOf(false) }
    val catalog = state.snapshot.categories
    val error = remember(catalog, type, name) {
        if (name.isEmpty() || name == original) null else categoryError(catalog, type, name)
    }
    val dirty = name != original.orEmpty() || art != initialIcon
    AureusSheet(
        title = if (original == null) "Tambah kategori" else "Edit kategori",
        guardDismissal = dirty || state.busy,
        onDismiss = {
            if (!state.busy) {
                if (dirty) discard = true else onDismiss()
            }
        },
        footer = {
            PrimaryButton(
                "Simpan",
                enabled = !state.busy && name.isNotEmpty() && error == null,
                onClick = {
                    val selected = type
                    val value = name
                    val chosen = art
                    actions.write("Kategori disimpan", onCommitted = { onSaved(selected) }) { generation ->
                        saveCategory(selected, original, value, chosen, generation)
                    }
                },
            )
        },
    ) {
        if (original == null) CategoryType(type, enabled = !state.busy, onSelect = { type = it })
        val focus = LocalFocusManager.current
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            modifier = Modifier.fillMaxWidth(),
            enabled = !state.busy,
            singleLine = true,
            readOnly = budgeted,
            label = { Text("Nama kategori") },
            supportingText = { Text(error ?: if (budgeted) "Hapus anggaran untuk mengubah nama." else "Maksimal 100 karakter.") },
            isError = error != null,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        )
        ArtChooser(art) { art = it }
    }
    if (discard) {
        AlertDialog(
            onDismissRequest = { discard = false },
            title = { Text("Buang perubahan?") },
            text = { Text("Perubahan kategori belum disimpan.") },
            dismissButton = { TextButton(onClick = { discard = false }) { Text("Lanjutkan mengisi") } },
            confirmButton = {
                TextButton(onClick = onDismiss) { Text("Buang", color = MaterialTheme.colorScheme.error) }
            },
        )
    }
}
