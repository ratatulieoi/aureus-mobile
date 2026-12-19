package com.aureus.moneytracking.ui.entry

import androidx.compose.ui.res.painterResource
import com.aureus.moneytracking.R

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.material3.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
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
        val tap = rememberTapSound()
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
            onStart = {
                focusAmount()
                scope.launch { scroll.scrollTo(0) }
            },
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
            if (picker != next) tap()
            manual()
            picker = next
        }
        fun manage(page: Page) {
            manual()
            picker = null
            actions.open(page)
        }
        fun close() {
            manual()
            actions.back()
        }
        BackHandler {
            when {
                imeVisible -> focus.clearFocus()
                picker != null -> picker = null
                !state.busy -> close()
            }
        }
        fun changeAmount(key: String) {
            if (!enabled) return
            voice.cancel()
            if (descriptionFocused) focus.clearFocus()
            val current = if (editingFee) form.fee else form.amount
            val next = editAmount(current, key)
            if (next != null && next != current) tap()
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
            actions.write(if (original == null) "Transaksi disimpan" else "Perubahan disimpan", transactionSave = true, onCommitted = {
                if (another) {
                    initial = submitted.copy(date = state.today, amount = "", description = "", fee = "")
                    form = initial
                    editingFee = false
                    feeRejected = false
                    scope.launch { scroll.scrollTo(0) }
                } else actions.closeSavedTransaction()
            }) {
                if (original != null) updateTransaction(original.id, draft, generation) else addTransaction(draft, generation)
            }
        }
        val currentDraft = draft()
        val canSave = currentDraft != null
        val pinned = currentDraft?.let { ready -> snapshot.templates.find { it.draft(ready.date) == ready } }
        val compact = LocalDensity.current.fontScale > 1.3f || LocalConfiguration.current.screenWidthDp < 340
        val keypadRowMinimum = with(LocalDensity.current) {
            MaterialTheme.typography.titleLarge.lineHeight.toDp() + 8.dp
        }.coerceAtLeast(48.dp)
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
            // This viewport is the space left after safe drawing, IME and the measured footer.
            BoxWithConstraints(Modifier.weight(1f).padding(top = 8.dp)) {
                val viewportHeight = maxHeight
                Layout(
                    modifier = Modifier.fillMaxWidth().verticalScroll(scroll),
                    content = {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            val closeSource = remember { MutableInteractionSource() }
                            FilledIconButton(onClick = ::close, enabled = !state.busy,
                                interactionSource = closeSource, modifier = Modifier.pressMotion(closeSource, !state.busy),
                                colors = IconButtonDefaults.filledIconButtonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurface)) {
                                Icon(painterResource(R.drawable.glyph_close), "Batal")
                            }
                            Text(if (original == null) "Catat transaksi" else "Edit transaksi",
                                Modifier.weight(1f).semantics { heading() }, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleLarge)
                            val mic = remember { MutableInteractionSource() }
                            val micEnabled = enabled && (voice.canStart || voice.listening)
                            FilledIconButton(
                                onClick = { tap(); if (voice.listening) voice.stop() else voice.start() },
                                interactionSource = mic, enabled = micEnabled,
                                modifier = Modifier.pressMotion(mic, micEnabled).semantics {
                                    if (voice.listening) stateDescription = "Sedang mendengarkan"
                                },
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = selectionColor(if (voice.listening) MaterialTheme.colorScheme.error else Color(0xFFFFCA49)),
                                    contentColor = if (voice.listening) MaterialTheme.colorScheme.onError else Ink,
                                ),
                            ) {
                                if (voice.listening) Icon(Icons.Outlined.Stop, "Berhenti mendengarkan")
                                else Icon(painterResource(R.drawable.glyph_mic), "Catat dengan suara")
                            }
                        }
                        if (stale) InlineError("Transaksi ini sudah berubah. Buka lagi sebelum mengedit.")
                        VoiceStatus(voice)
                        TypeSelector(form.type, enabled) { type ->
                            if (form.type != type) {
                                tap()
                                manual()
                                editingFee = false
                                form = form.changeType(type, snapshot.categories)
                            }
                        }
                        AmountLine(
                            form.amount, fee = false, active = !editingFee, enabled = enabled,
                            onSelect = { if (editingFee || descriptionFocused) tap(); voice.cancel(); focusAmount() },
                            onClear = { if (form.amount.isNotEmpty()) tap(); manual(); form = form.copy(amount = ""); amountRejected = false },
                            modifier = Modifier.focusRequester(amountFocus),
                        )
                        EntryDetails(state, displayed, original, { name ->
                            if (name != form.category) tap()
                            manual(); form = form.copy(category = name); focusAmount()
                        }, {
                            form.toAccountId?.let { target ->
                                if (target != form.accountId) tap()
                                form = form.copy(accountId = target, toAccountId = form.accountId)
                            }
                        }, editingFee, { if (!editingFee || descriptionFocused) tap(); manual(); editingFee = true },
                            { if (form.fee.isNotEmpty()) tap(); manual(); form = form.copy(fee = ""); feeRejected = false }, ::pick)
                        if (amountRejected || form.transfer && feeRejected) {
                            InlineError(if (amountRejected) "Jumlah atau perhitungan terlalu panjang. Koreksi jumlah."
                                else "Biaya atau perhitungan terlalu panjang. Koreksi biaya.")
                        }
                        val required = original != null && form.description.jsTrim().isEmpty()
                        TextField(
                            value = form.description,
                            onValueChange = { voice.cancel(); form = form.copy(description = it) },
                            modifier = Modifier.fillMaxWidth().testTag("entry.description").onFocusChanged {
                                descriptionFocused = it.isFocused
                                if (it.isFocused) voice.cancel()
                            },
                            placeholder = { Text(if (original == null) "Tambah catatan" else "Catatan") },
                            leadingIcon = { Icon(painterResource(R.drawable.glyph_edit), null, Modifier.size(18.dp)) },
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                                disabledContainerColor = Color.Transparent, errorContainerColor = Color.Transparent,
                                unfocusedIndicatorColor = MaterialTheme.colorScheme.outlineVariant,
                            ),
                            trailingIcon = {
                                Row {
                                    MotionIconButton(onClick = { pick(Picker.Patterns) }, enabled = enabled) {
                                        Icon(painterResource(R.drawable.glyph_repeat), "Gunakan lagi")
                                    }
                                    MotionIconButton(onClick = {
                                        if (pinned != null) actions.write("Favorit dilepas") { deleteTemplate(pinned.id, it) }
                                        else if (currentDraft != null) actions.write("Ditambahkan ke favorit") {
                                            if (original != null && initial == form) pinTransaction(original.id, it) else pinDraft(currentDraft, it)
                                        }
                                    }, enabled = canSave, modifier = Modifier.semantics {
                                        contentDescription = if (pinned == null) "Tambahkan ke favorit" else "Lepas dari favorit"
                                    }) {
                                        Crossfade(pinned != null, animationSpec = tween(if (motionEnabled()) 120 else 0), label = "Favorit") { saved ->
                                            Icon(painterResource(if (saved) R.drawable.glyph_starred else R.drawable.glyph_star),
                                                null, tint = Color.Unspecified)
                                        }
                                    }
                                }
                            },
                            enabled = enabled, isError = required, maxLines = 4,
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                        )
                        if (required) InlineError("Isi catatan")
                        AmountPad(enabled, ::changeAmount)
                    },
                ) { measurables, constraints ->
                    val fields = measurables.dropLast(1).map {
                        it.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
                    }
                    val visibleFields = fields.filter { it.height > 0 }
                    val fieldsHeight = visibleFields.sumOf { it.height }
                    val gapCount = visibleFields.size
                    val keypadMinimum = (keypadRowMinimum * 4 + 18.dp).roundToPx()
                    val available = viewportHeight.roundToPx()
                    val gap = ((available - fieldsHeight - keypadMinimum) / gapCount.coerceAtLeast(1))
                        .coerceIn(4.dp.roundToPx(), 12.dp.roundToPx())
                    val keypadHeight = (available - fieldsHeight - gap * gapCount)
                        .coerceIn(keypadMinimum, maxOf(keypadMinimum, (69.dp * 4 + 18.dp).roundToPx()))
                    val keypad = measurables.last().measure(
                        constraints.copy(minHeight = keypadHeight, maxHeight = keypadHeight),
                    )
                    // Let the scroll container handle overflow instead of shrinking controls or hiding rows.
                    layout(constraints.maxWidth, fieldsHeight + gap * gapCount + keypad.height) {
                        var y = 0
                        visibleFields.forEach { field ->
                            field.placeRelative(0, y)
                            y += field.height + gap
                        }
                        keypad.placeRelative(0, y)
                    }
                }
            }
            val saveButton: @Composable (Modifier) -> Unit = { modifier ->
                val saveSource = remember { MutableInteractionSource() }
                Button(onClick = { save(false) }, enabled = canSave, interactionSource = saveSource,
                    modifier = modifier.heightIn(min = 50.dp).pressMotion(saveSource, canSave),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.onSurface,
                        contentColor = MaterialTheme.colorScheme.surface,
                        disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        disabledContentColor = MaterialTheme.colorScheme.onSurface)) {
                    Text(AnnotatedString(if (original == null) "Simpan" else "Simpan perubahan"),
                        Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                }
            }
            if (compact) Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (original == null) SaveAnother(canSave, Modifier.fillMaxWidth()) { save(true) }
                else MotionTextButton(onClick = { pick(Picker.Delete) }, enabled = enabled) { Text("Hapus transaksi", color = MaterialTheme.colorScheme.error) }
                saveButton(Modifier.fillMaxWidth())
            } else Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (original == null) SaveAnother(canSave, Modifier.weight(1.15f)) { save(true) }
                else MotionIconButton(onClick = { pick(Picker.Delete) }, enabled = enabled) {
                    Icon(painterResource(R.drawable.glyph_trash), "Hapus transaksi", tint = MaterialTheme.colorScheme.error)
                }
                saveButton(Modifier.weight(1f))
            }
        }
        fun dismiss() { picker = null }
        when (val open = picker) {
            Picker.Category, Picker.Source, Picker.Destination -> ChoiceSheet(
                open, state, actions, form, original, { form = it; dismiss() }, ::manage, ::dismiss,
            )
            Picker.Date -> DateSheet(displayed, state.today, {
                datePicked = it != originalDay
                form = form.copy(date = if (datePicked) it else initial.date)
                dismiss()
            }, ::dismiss)
            Picker.Patterns -> PatternsSheet(state, form, {
                if (form != it) tap()
                form = it
                amountRejected = false
                feeRejected = false
                dismiss()
                focusAmount()
                scope.launch { scroll.scrollTo(0) }
            }, ::dismiss)
            Picker.Delete -> if (original != null) {
                AlertDialog(
                    onDismissRequest = ::dismiss,
                    title = { Text("Hapus transaksi?") },
                    text = {
                        Text(
                            "${original.description}\n${rupiah(original.amount)} · ${dateLabel(initial.date)}",
                            Modifier.verticalScroll(rememberScrollState()),
                        )
                    },
                    dismissButton = { MotionTextButton(onClick = { tap(); dismiss() }) { Text("Batal") } },
                    confirmButton = {
                        MotionTextButton(enabled = enabled, onClick = {
                            dismiss()
                            manual()
                            actions.write("Transaksi dihapus", onCommitted = actions::back) {
                                deleteTransaction(original.id, generation)
                            }
                        }) { Text("Hapus", color = MaterialTheme.colorScheme.error) }
                    },
                )
            }
            null -> Unit
        }
    }
}

@Composable
private fun SaveAnother(enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    MotionTextButton(onClick = onClick, modifier = modifier.heightIn(min = 50.dp), enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.textButtonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurface)) {
        Text(AnnotatedString("Simpan dan lanjut"), Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
    }
}
