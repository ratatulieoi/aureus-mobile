package com.aureus.moneytracking.ui.entry

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.aureus.moneytracking.contract.*
import com.aureus.moneytracking.domain.jsTrim
import com.aureus.moneytracking.ui.*
import com.aureus.moneytracking.ui.design.*
import kotlinx.coroutines.launch

@Composable
fun TransactionScreen(state: ScreenState, actions: AppActions, request: EntryRequest) = key(request.toString()) {
    val generation = rememberSaveable { state.ready.generation }
    val snapshot = state.snapshot
    val source = remember(snapshot, request) {
        when (request) {
            is EntryRequest.Edit -> snapshot.transactions.find { it.id == request.id }
            is EntryRequest.Repeat -> snapshot.transactions.find { it.id == request.id }
            else -> null
        }
    }
    val original = source.takeIf { request is EntryRequest.Edit }
    val originalDay = original?.date?.atZone(state.zone)?.toLocalDate()
    val seed: EntryForm? = when (request) {
        is EntryRequest.New -> EntryForm.new(request, state.today)
        is EntryRequest.Edit -> original?.let { it.form(it.date.atZone(state.zone).toLocalDate()) }
        is EntryRequest.Repeat -> source?.form(state.today)
        is EntryRequest.Favorite -> rememberSaveable(request.id, stateSaver = EntryForm.Saver) {
            mutableStateOf(snapshot.templates.find { it.id == request.id }?.form(state.today) ?: EntryForm.new(EntryRequest.New(), state.today))
        }.value
    }
    val originalInstant = rememberSaveable { original?.date?.toString().orEmpty() }
    if (seed == null || generation != state.ready.generation) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(horizontal = PageGutter)) {
            ScreenHeader("Transaksi", onBack = actions::back)
            InlineError("Data transaksi sudah berubah atau tidak tersedia. Kembali dan buka lagi.")
        }
    } else {
        var initial by rememberSaveable(stateSaver = EntryForm.Saver) { mutableStateOf<EntryForm>(seed) }
        var form by rememberSaveable(stateSaver = EntryForm.Saver) { mutableStateOf<EntryForm>(seed) }
        val stale = original != null && (original.date.toString() != originalInstant || seed.copy(date = initial.date) != initial)
        // A zone change must not move an untouched imported instant to another day.
        var datePicked by rememberSaveable { mutableStateOf(false) }
        fun displayedForm() = if (originalDay != null && !datePicked) form.copy(date = originalDay) else form
        val displayed = displayedForm()
        val enabled = !state.busy && !stale
        var picker by rememberSaveable { mutableStateOf<Picker?>(null) }
        var editingFee by rememberSaveable { mutableStateOf(false) }
        var amountRejected by rememberSaveable { mutableStateOf(false) }
        var feeRejected by rememberSaveable { mutableStateOf(false) }
        var descriptionFocused by remember { mutableStateOf(false) }
        val amountFocus = remember { FocusRequester() }
        val focus = LocalFocusManager.current
        val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
        val scroll = rememberScrollState()
        val scope = rememberCoroutineScope()
        fun focusAmount() {
            focus.clearFocus()
            editingFee = false
            amountFocus.requestFocus()
        }
        val voice = rememberEntryVoice(
            state, startOnOpen = request is EntryRequest.New && request.voice,
            onStart = ::focusAmount,
            onFields = { fields ->
                form = form.copy(amount = fields.amount?.toString().orEmpty(), description = fields.description)
                amountRejected = false
            },
        )
        LaunchedEffect(Unit) {
            if (enabled && picker == null && !descriptionFocused && !editingFee) amountFocus.requestFocus()
        }
        fun manual() {
            voice.cancel()
            focus.clearFocus()
        }
        fun pick(next: Picker) {
            if (!enabled) return
            manual()
            picker = next
        }
        fun manage(page: Page) {
            manual()
            picker = null
            actions.open(page)
        }
        fun back() {
            when {
                imeVisible -> focus.clearFocus()
                picker != null -> picker = null
                voice.active -> voice.cancel()
                state.busy -> Unit
                initial != form || datePicked && form.date != originalDay && original != null -> picker = Picker.Discard
                else -> actions.back()
            }
        }
        BackHandler(onBack = ::back)
        fun changeAmount(key: String) {
            if (!enabled) return
            voice.cancel()
            if (descriptionFocused) focus.clearFocus()
            val next = editAmount(if (editingFee) form.fee else form.amount, key)
            if (editingFee) {
                feeRejected = next == null
                if (next != null) form = form.copy(fee = next)
            } else {
                amountRejected = next == null
                if (next != null) form = form.copy(amount = next)
            }
        }
        fun draft(): TransactionDraft? {
            if (!enabled || voice.active || amountRejected || form.transfer && feeRejected) return null
            return displayedForm().draft(snapshot, original, state.today, originalDay)
        }
        fun save(another: Boolean) {
            val draft = draft() ?: return
            val submitted = form
            manual()
            actions.write(if (original == null) "Transaksi disimpan" else "Perubahan disimpan", onCommitted = {
                if (another) {
                    initial = submitted.copy(date = state.today, amount = "", description = "", fee = "")
                    form = initial
                    editingFee = false
                    feeRejected = false
                    scope.launch { scroll.scrollTo(0) }
                } else actions.back()
            }) {
                if (original != null) updateTransaction(original.id, draft, generation) else addTransaction(draft, generation)
            }
        }
        val currentDraft = draft()
        val canSave = currentDraft != null
        val pinned = currentDraft?.let { ready -> snapshot.templates.find { it.draft(ready.date) == ready } }
        val compact = LocalDensity.current.fontScale > 1.3f
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(horizontal = PageGutter)
                .onPreviewKeyEvent { event ->
                    val input = event.amountKey()
                    if (input != null && !descriptionFocused && enabled && picker == null) {
                        changeAmount(input)
                        true
                    } else false
                },
        ) {
            Column(Modifier.weight(1f).verticalScroll(scroll)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { manual(); actions.back() }, enabled = !state.busy) {
                        Icon(Icons.Outlined.Close, "Batal")
                    }
                    Text(if (original == null) "Transaksi baru" else "Edit transaksi",
                        Modifier.weight(1f).semantics { heading() }, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleLarge)
                    VoiceButton(
                        onClick = if (voice.listening) voice.stop else voice.start,
                        listening = voice.listening,
                        enabled = enabled && (voice.canStart || voice.listening),
                    )
                }
                if (stale) InlineError("Transaksi ini sudah berubah. Buka lagi sebelum mengedit.")
                VoiceStatus(voice)
                TypeSelector(form.type, enabled) { type ->
                    if (form.type != type) {
                        manual()
                        editingFee = false
                        form = form.changeType(type, snapshot.categories)
                    }
                }
                AmountLine(
                    form.amount, fee = false, active = !editingFee, enabled = enabled,
                    onSelect = { voice.cancel(); focusAmount() },
                    onClear = { manual(); form = form.copy(amount = ""); amountRejected = false },
                    modifier = Modifier.focusRequester(amountFocus),
                )
                if (form.transfer) {
                    AmountLine(
                        form.fee, fee = true, active = editingFee, enabled = enabled,
                        onSelect = { manual(); editingFee = true },
                        onClear = { manual(); form = form.copy(fee = ""); feeRejected = false },
                    )
                    Text("Biaya dipotong dari akun asal, di luar jumlah transfer.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                EntryDetails(state, displayed, original, { name ->
                    manual(); form = form.copy(category = name); focusAmount()
                }, {
                    form.toAccountId?.let { target -> form = form.copy(accountId = target, toAccountId = form.accountId) }
                }, ::pick, ::manage)
                if (amountRejected || form.transfer && feeRejected) {
                    InlineError(if (amountRejected) "Jumlah atau perhitungan terlalu panjang. Koreksi jumlah."
                        else "Biaya atau perhitungan terlalu panjang. Koreksi biaya.")
                }
                Spacer(Modifier.height(8.dp))
                val required = original != null && form.description.jsTrim().isEmpty()
                OutlinedTextField(
                    value = form.description,
                    onValueChange = { voice.cancel(); form = form.copy(description = it) },
                    modifier = Modifier.fillMaxWidth().testTag("entry.description").onFocusChanged {
                        descriptionFocused = it.isFocused
                        if (it.isFocused) voice.cancel()
                    },
                    label = { Text(if (original == null) "Deskripsi opsional" else "Deskripsi") },
                    placeholder = { Text(if (form.transfer) "Contoh: Isi saldo" else "Contoh: Makan siang") },
                    trailingIcon = {
                        Row {
                            IconButton(onClick = { pick(Picker.Patterns) }, enabled = enabled) {
                                Icon(Icons.Outlined.History, "Gunakan lagi")
                            }
                            IconButton(onClick = {
                                if (pinned != null) actions.write("Favorit dilepas") { deleteTemplate(pinned.id, it) }
                                else if (currentDraft != null) actions.write("Ditambahkan ke favorit") {
                                    if (original != null && initial == form) pinTransaction(original.id, it) else pinDraft(currentDraft, it)
                                }
                            }, enabled = canSave) {
                                Icon(if (pinned == null) Icons.Outlined.StarOutline else Icons.Outlined.Star,
                                    if (pinned == null) "Tambahkan ke favorit" else "Lepas dari favorit")
                            }
                        }
                    },
                    enabled = enabled, isError = required, maxLines = 4,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                )
                if (required) InlineError("Isi deskripsi transaksi.")
                Spacer(Modifier.height(10.dp))
                AmountPad(enabled, ::changeAmount)
                if (original != null) {
                    TextButton(onClick = { pick(Picker.Delete) }, enabled = enabled, modifier = Modifier.heightIn(min = 48.dp)) {
                        Icon(Icons.Outlined.DeleteOutline, null, tint = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.width(8.dp))
                        Text("Hapus transaksi", color = MaterialTheme.colorScheme.error)
                    }
                } else if (compact) SaveAnother(canSave) { save(true) }
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (original == null && !compact) SaveAnother(canSave, Modifier.weight(1.2f)) { save(true) }
                PrimaryButton("Simpan", onClick = { save(false) }, modifier = Modifier.weight(1f), enabled = canSave)
            }
        }
        fun dismiss() { picker = null }
        when (val open = picker) {
            Picker.Category, Picker.Source, Picker.Destination -> ChoiceSheet(
                open, state, form, original, { form = it; dismiss() }, ::manage, ::dismiss,
            )
            Picker.Date -> DateSheet(displayed, state.today, {
                datePicked = it != originalDay
                form = form.copy(date = if (datePicked) it else initial.date)
                dismiss()
            }, ::dismiss)
            Picker.Patterns -> PatternsSheet(state, form, {
                form = it
                amountRejected = false
                feeRejected = false
                dismiss()
                focusAmount()
                scope.launch { scroll.scrollTo(0) }
            }, ::dismiss)
            Picker.Delete, Picker.Discard -> {
                val deleting = open == Picker.Delete && original != null
                AlertDialog(
                    onDismissRequest = ::dismiss,
                    title = { Text(if (deleting) "Hapus transaksi?" else "Buang perubahan?") },
                    text = {
                        Text(
                            if (deleting && original != null) "${original.description}\n${rupiah(original.amount)} · ${dateLabel(initial.date)}"
                            else "Perubahan yang belum disimpan akan hilang.",
                            Modifier.verticalScroll(rememberScrollState()),
                        )
                    },
                    dismissButton = { TextButton(onClick = ::dismiss) { Text("Batal") } },
                    confirmButton = {
                        TextButton(
                            enabled = !state.busy && (!deleting || !stale),
                            onClick = {
                                dismiss()
                                manual()
                                if (deleting && original != null) {
                                    actions.write("Transaksi dihapus", onCommitted = actions::back) {
                                        deleteTransaction(original.id, generation)
                                    }
                                } else actions.back()
                            },
                        ) { Text(if (deleting) "Hapus" else "Buang", color = MaterialTheme.colorScheme.error) }
                    },
                )
            }
            null -> Unit
        }
    }
}

@Composable
private fun SaveAnother(enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = modifier.heightIn(min = 48.dp), enabled = enabled) {
        Text("Simpan dan lanjut", textAlign = TextAlign.Center)
    }
}
