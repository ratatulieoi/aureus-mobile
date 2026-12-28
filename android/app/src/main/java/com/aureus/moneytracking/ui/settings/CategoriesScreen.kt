package com.aureus.moneytracking.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.aureus.moneytracking.R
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
    val tap = rememberTapSound()
    LazyColumn(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHigh).safeDrawingPadding(),
        contentPadding = PaddingValues(start = PageGutter, end = PageGutter, bottom = 24.dp),
        state = list,
    ) {
        item {
            PreferenceHeader("Kategori", actions::back, "Tambah kategori", if (state.busy) null else ({ tap(); adding = true }))
            CategoryType(type, onSelect = { type = it })
            Spacer(Modifier.height(12.dp))
            if (names.isEmpty()) SupportingText("Belum ada kategori.")
        }
        itemsIndexed(names, key = { _, name -> name }) { index, name ->
            val top = if (index == 0) 21.dp else 0.dp
            val bottom = if (index == names.lastIndex) 21.dp else 0.dp
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(top, top, bottom, bottom))
                .background(MaterialTheme.colorScheme.surfaceContainerLowest).padding(horizontal = 16.dp)) {
                if (index > 0) HorizontalDivider()
                Row(Modifier.fillMaxWidth().motionClick(enabled = !state.busy) { tap(); editing = name }
                    .heightIn(min = 56.dp).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                    ArtBadge(categoryArt(state.snapshot, name, type), Modifier.size(36.dp))
                    Text(name, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                    Icon(painterResource(R.drawable.glyph_edit), "Edit kategori $name", Modifier.size(17.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    if (adding || editing != null) {
        AddCategory(state, actions, type, editing, onDelete = { deleting = editing }, onDismiss = { adding = false; editing = null }, onSaved = { savedType ->
            type = savedType
            editing = null
            if (adding) list.requestScrollToItem(Categories.list(state.snapshot.categories, savedType).size + 1)
            adding = false
        })
    }
    deleting?.let { name ->
        val budgeted = type == TransactionType.EXPENSE && state.snapshot.budgets.any { it.category == name }
        val affected = remember(state.snapshot.transactions, type, name) {
            state.snapshot.transactions.count { it.type == type && it.category == name }
        }
        val dismiss = { if (!state.busy) deleting = null }
        AlertDialog(
            onDismissRequest = dismiss,
            title = { Text(if (budgeted) "Masih ada anggaran" else "Hapus kategori $name?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (budgeted) Text("${type.label}: $name", style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (budgeted) "Hapus anggaran untuk kategori ini terlebih dahulu."
                        else if (affected > 0) "$affected transaksi akan menjadi Tanpa kategori. Saldo dan catatan tidak berubah."
                        else "Tidak ada transaksi yang memakai kategori ini. Favorit tetap tersimpan.",
                    )
                }
            },
            dismissButton = { MotionTextButton(onClick = { tap(); dismiss() }, enabled = !state.busy) { Text("Batal") } },
            confirmButton = {
                if (budgeted) {
                    MotionTextButton(onClick = { dismiss(); editing = null; actions.open(Page.BUDGETS) }) { Text("Buka anggaran") }
                } else {
                    MotionTextButton(
                        enabled = !state.busy && name in names,
                        onClick = {
                            val selected = type
                            actions.write("Kategori dihapus", onCommitted = { deleting = null; editing = null }) { generation ->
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

@Composable
private fun CategoryType(type: TransactionType, enabled: Boolean = true, onSelect: (TransactionType) -> Unit) {
    val tap = rememberTapSound()
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (option in listOf(TransactionType.EXPENSE, TransactionType.INCOME)) {
            val active = type == option
            val source = remember { MutableInteractionSource() }
            val tint = if (option == TransactionType.INCOME) Mist.incomeTab else Mist.expenseTab
            val background = selectionColor(when {
                isNight -> if (active) tint.first else MaterialTheme.colorScheme.surfaceContainer
                active -> Ink
                else -> MaterialTheme.colorScheme.surfaceVariant
            })
            val label = when {
                !isNight -> if (active) Color.White else Ink
                !active -> MaterialTheme.colorScheme.onSurfaceVariant
                else -> tint.second
            }
            Box(Modifier.weight(1f).pressMotion(source, enabled).clip(RoundedCornerShape(14.dp)).background(background)
                .selectable(active, source, LocalIndication.current, enabled, Role.RadioButton) { tap(); onSelect(option) }
                .heightIn(min = 44.dp).padding(5.dp), contentAlignment = Alignment.Center) {
                Text(option.label, style = MaterialTheme.typography.labelMedium, color = selectionColor(label))
            }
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
    onDelete: () -> Unit,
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
            if (original != null) RemoveButton(!state.busy, onDelete,
                Modifier.semantics { contentDescription = "Hapus kategori $original" })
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
        SectionLabel("Ikon kategori")
        ArtChooser(art) { art = it }
    }
    if (discard) {
        val tap = rememberTapSound()
        AlertDialog(
            onDismissRequest = { discard = false },
            title = { Text("Buang perubahan?") },
            text = { Text("Perubahan kategori belum disimpan.") },
            dismissButton = { MotionTextButton(onClick = { tap(); discard = false }) { Text("Lanjutkan mengisi") } },
            confirmButton = {
                MotionTextButton(onClick = { tap(); onDismiss() }) { Text("Buang", color = MaterialTheme.colorScheme.error) }
            },
        )
    }
}
