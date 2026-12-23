package com.aureus.moneytracking.ui.subscriptions

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aureus.moneytracking.contract.AppNotification
import com.aureus.moneytracking.contract.NotificationDraft
import com.aureus.moneytracking.contract.Subscription
import com.aureus.moneytracking.domain.jsTrim
import com.aureus.moneytracking.ui.AppActions
import com.aureus.moneytracking.ui.ScreenState
import com.aureus.moneytracking.ui.design.*
import com.aureus.moneytracking.ui.settings.PreferenceHeader
import com.aureus.moneytracking.ui.settings.PreferencePanel

@Composable
fun RemindersScreen(state: ScreenState, actions: AppActions) = key(state.ready.generation) {
    val rules = state.snapshot.notifications
    val tap = rememberTapSound()
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    LazyColumn(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHigh).safeDrawingPadding(),
        contentPadding = PaddingValues(start = PageGutter, end = PageGutter, bottom = 24.dp),
    ) {
        item {
            PreferenceHeader("Pengingat langganan", actions::back)
            PreferencePanel { DeliveryControl(state, actions) }
            if (rules.isNotEmpty()) {
                SectionLabel("Jadwal khusus", Modifier.padding(top = 20.dp))
                Note("Untuk langganan yang dipilih, jadwal ini menggantikan pengingat dua hari sebelum jatuh tempo.")
            }
        }
        items(rules, key = { it.id }) { rule ->
            val count = rule.subscriptionIds.size
            LedgerRow(
                title = "H-${groupDigits(rule.daysBefore.toString())} · ${rule.time}",
                subtitle = "${rule.title}\n" + if (count == 0) "Pilih langganan" else "$count langganan",
                onClick = { tap(); editing = rule.id },
                modifier = Modifier.padding(top = 4.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MotionTextButton(tapSound = true, onClick = { editing = rule.id }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Ubah") }
                    MotionIconButton(tapSound = true, onClick = { deleting = rule.id }, enabled = !state.busy) {
                        Icon(Icons.Outlined.DeleteOutline, "Hapus pengingat ${rule.title}, H-${groupDigits(rule.daysBefore.toString())} pukul ${rule.time}", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
    val selected = rules.find { it.id == editing }
    if (selected != null) {
        ReminderEditor(state, actions, selected, close = { editing = null })
    }
    val rule = rules.find { it.id == deleting }
    if (rule != null) {
        val close = { deleting = null }
        ConfirmRemoval(
            title = "Hapus pengingat?",
            detail = "${rule.title}\nH-${groupDigits(rule.daysBefore.toString())} pukul ${rule.time}\n\nAureus akan menghapus jadwal ini untuk semua langganan yang dipilih. Langganan dan transaksi tetap tersimpan.",
            busy = state.busy, dismiss = close,
        ) {
            actions.write("Pengingat dihapus", onCommitted = close) { generation -> deleteNotification(rule.id, generation) }
        }
    }
}

private const val DEFAULT_TITLE = "Pengingat {name}"
private const val DEFAULT_MESSAGE = "Siapkan Rp {amount} untuk {name}."

@Composable
private fun ReminderEditor(state: ScreenState, actions: AppActions, original: AppNotification?, close: () -> Unit) {
    val generation = rememberSaveable { state.ready.generation }
    var title by rememberSaveable { mutableStateOf(original?.title ?: DEFAULT_TITLE) }
    var message by rememberSaveable { mutableStateOf(original?.message ?: DEFAULT_MESSAGE) }
    var days by rememberSaveable { mutableStateOf((original?.daysBefore ?: 3).toString()) }
    var time by rememberSaveable { mutableStateOf(original?.time ?: "08:00") }
    var assigning by rememberSaveable { mutableStateOf(false) }
    val initial = original?.subscriptionIds.orEmpty()
    var assignments by rememberSaveable { mutableStateOf<ArrayList<String>?>(null) }
    val selected = assignments ?: initial
    val before = days.toIntOrNull()?.takeIf { it in 0..36_600 && days.all(Char::isDigit) }
    val validTitle = title.jsTrim().length in 1..100
    val validMessage = message.jsTrim().length in 1..500
    val enabled = !state.busy && generation == state.ready.generation
    val dirty = title != (original?.title ?: DEFAULT_TITLE) || message != (original?.message ?: DEFAULT_MESSAGE) ||
        days != (original?.daysBefore ?: 3).toString() || time != (original?.time ?: "08:00") || selected != initial
    EditorSheet(
        title = if (original == null) "Tambah pengingat" else "Ubah pengingat",
        busy = state.busy, dirty = dirty,
        valid = enabled && validTitle && validMessage && before != null,
        close = close,
        save = save@{
            if (!enabled || before == null || !validTitle || !validMessage) return@save
            val draft = NotificationDraft(title, message, before, time, selected.toList())
            actions.write("Pengingat disimpan", onCommitted = close) {
                if (original == null) addNotification(draft, generation)
                else updateNotification(original.id, draft, generation)
            }
        },
    ) {
        val focus = LocalFocusManager.current
        val tap = rememberTapSound()
        if (state.snapshot.subscriptions.isEmpty()) {
            SectionLabel("Belum ada langganan")
            Note("Simpan jadwal ini dulu. Setelah menambah langganan, buka lagi pengingat ini untuk memilihnya.")
        } else {
            LedgerRow(
                "Pilih langganan",
                subtitle = if (selected.isEmpty()) "Belum ada yang dipilih. Pengingat belum akan dikirim."
                    else "${selected.size} langganan dipilih",
                onClick = if (enabled) ({ tap(); focus.clearFocus(); assigning = true }) else null,
            ) { AssignmentPreview(state.snapshot.subscriptions, selected) }
        }
        RollingNumberField(
            days, { days = it }, Modifier.fillMaxWidth(), enabled = enabled,
            label = { Text("Hari lebih awal") }, singleLine = true, isError = before == null,
            supportingText = {
                Text(when (before) {
                    null -> "Isi 0 sampai 36.600 hari."
                    0 -> "Pada hari jatuh tempo."
                    else -> "Isi 0 jika ingin diingatkan pada hari jatuh tempo."
                })
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        )
        TimeField(time, enabled) { time = it }
        if (before != null) {
            val whenDue = if (before == 0) "Pada hari jatuh tempo" else "${groupDigits(before.toString())} hari sebelum jatuh tempo"
            RollingText("$whenDue, pukul $time waktu setempat.", style = MaterialTheme.typography.titleSmall)
        }
        OutlinedTextField(
            title, { title = it }, Modifier.fillMaxWidth(), enabled = enabled,
            label = { Text("Judul") }, isError = !validTitle, singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
        )
        if (!validTitle) InlineError("Isi judul, maksimal 100 karakter.")
        OutlinedTextField(
            message, { message = it }, Modifier.fillMaxWidth(), enabled = enabled,
            label = { Text("Pesan") }, isError = !validMessage, minLines = 3,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
        if (!validMessage) InlineError("Isi pesan, maksimal 500 karakter.")
        Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.small).padding(12.dp)) {
            Note("Di judul dan pesan, Aureus akan mengganti teks berikut:")
            Text("{name} · Nama layanan\n{amount} · Biaya tanpa Rp\n{due} · Sisa waktu sampai jatuh tempo", style = MaterialTheme.typography.bodyMedium)
        }
        if (!state.snapshot.notificationPreferences.enabled) Note("Pengiriman dijeda. Menyimpan jadwal tidak mengaktifkan notifikasi.")
    }
    if (assigning && enabled) {
        AssignmentPicker(state.snapshot.subscriptions, selected, close = { assigning = false }) {
            assignments = it
            assigning = false
        }
    }
}

@Composable
private fun AssignmentPreview(subscriptions: List<Subscription>, selected: List<String>) {
    val colors = MaterialTheme.colorScheme
    val size = with(LocalDensity.current) { 25.sp.toDp().coerceAtLeast(34.dp) }
    val shape = RoundedCornerShape(size * .35f)
    val frame = Modifier.background(colors.surfaceContainerLow, RoundedCornerShape(size * .35f + 2.dp)).padding(2.dp)
    BoxWithConstraints {
        // Leave room for the chevron and a count that grows with the user's font size.
        val limit = when {
            maxWidth < size * 4 -> 1
            maxWidth < size * 5 -> 2
            else -> 3
        }
        val preview = remember(subscriptions, selected, limit) {
            selected.take(limit).mapNotNull { id -> subscriptions.firstOrNull { it.id == id } }
        }
        val more = selected.size - preview.size
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (preview.isNotEmpty()) {
                Row(
                    Modifier.weight(1f, fill = false).clearAndSetSemantics {
                        stateDescription = preview.joinToString { it.name } + if (more > 0) " dan $more lainnya" else ""
                    },
                    horizontalArrangement = Arrangement.spacedBy(-size * .3f),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    preview.forEach { item ->
                        key(item.id) {
                            Box(Modifier.revealPanel(item.id).then(frame)) {
                                ServiceBadge(item.name, item.icon, size, item.tone())
                            }
                        }
                    }
                    if (more > 0) {
                        Box(frame.background(colors.secondaryContainer, shape).sizeIn(minWidth = size, minHeight = size)
                            .padding(horizontal = 7.dp), contentAlignment = Alignment.Center) {
                            RollingText("+$more", style = MaterialTheme.typography.labelMedium, color = colors.onSecondaryContainer)
                        }
                    }
                }
            }
            Icon(Icons.Outlined.ChevronRight, null)
        }
    }
}

@Composable
private fun AssignmentPicker(
    subscriptions: List<Subscription>,
    initial: List<String>,
    close: () -> Unit,
    apply: (ArrayList<String>) -> Unit,
) {
    var draft by rememberSaveable { mutableStateOf<ArrayList<String>?>(null) }
    val selected = draft ?: initial
    val ids = remember(selected) { selected.toSet() }
    val tap = rememberTapSound()
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Pilih langganan") },
        text = {
            LazyColumn(Modifier.fillMaxWidth()) {
                items(subscriptions, key = { it.id }) { item ->
                    val checked = item.id in ids
                    val source = remember { MutableInteractionSource() }
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).pressMotion(source).toggleable(
                            value = checked, interactionSource = source, indication = LocalIndication.current, role = Role.Checkbox,
                            onValueChange = { checkedNow ->
                                tap()
                                draft = ArrayList(draft ?: initial).apply {
                                    if (checkedNow) add(item.id) else remove(item.id)
                                }
                            },
                        ).padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Checkbox(checked, onCheckedChange = null)
                        Column {
                            Text(item.name, style = MaterialTheme.typography.titleMedium)
                            Note("${rupiah(item.amount)} · ${dateLabel(item.nextPaymentDate)}")
                        }
                    }
                }
            }
        },
        dismissButton = { MotionTextButton(tapSound = true, onClick = close) { Text("Batal") } },
        confirmButton = { MotionTextButton(tapSound = true, onClick = { apply(ArrayList(selected)) }) { Text("Terapkan") } },
    )
}
