package com.aureus.moneytracking.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.aureus.moneytracking.contract.LedgerSnapshot
import com.aureus.moneytracking.contract.Transaction
import com.aureus.moneytracking.contract.TransactionDraft
import com.aureus.moneytracking.contract.TransactionType
import com.aureus.moneytracking.domain.LedgerQueries
import com.aureus.moneytracking.domain.VoiceParser
import com.aureus.moneytracking.platform.AndroidVoiceInput
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class EntryRequest(val transaction: Transaction? = null, val type: TransactionType = TransactionType.EXPENSE,
    val category: String? = null, val fixedCategory: Boolean = false)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TransactionSheet(request: EntryRequest, snapshot: LedgerSnapshot, busy: Boolean, error: String?,
    onDismiss: () -> Unit, onSave: (String?, TransactionDraft) -> Unit, onDelete: (String) -> Unit) {
    val original = request.transaction
    val zone = ZoneId.systemDefault()
    var type by rememberSaveable { mutableStateOf(original?.type ?: request.type) }
    var category by rememberSaveable { mutableStateOf(original?.category ?: request.category.orEmpty()) }
    var amount by rememberSaveable { mutableStateOf(original?.amount?.toString().orEmpty()) }
    var description by rememberSaveable { mutableStateOf(original?.description.orEmpty()) }
    var dateText by rememberSaveable { mutableStateOf((original?.date?.atZone(zone)?.toLocalDate() ?: LocalDate.now()).toString()) }
    val date = LocalDate.parse(dateText)
    var localError by remember { mutableStateOf<String?>(null) }
    var categoryOpen by remember { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var voiceOpen by remember { mutableStateOf(false) }
    var voiceActive by remember { mutableStateOf(false) }
    var voicePermissionPending by remember { mutableStateOf(false) }
    var voiceMessage by remember { mutableStateOf("Ucapkan jumlah dan deskripsi, misalnya 'dua puluh ribu makan siang'.") }
    var transcript by remember { mutableStateOf("") }
    var voiceAmount by remember { mutableStateOf<Long?>(null) }
    var voiceDescription by remember { mutableStateOf("") }
    val context = LocalContext.current
    var keyboard by remember { mutableStateOf<androidx.compose.ui.platform.SoftwareKeyboardController?>(null) }
    var imeVisible by remember { mutableStateOf(false) }
    val latestBusy by rememberUpdatedState(busy)
    val focus = remember { FocusRequester() }
    val voice = remember { AndroidVoiceInput(context) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(voice, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                voice.cancel()
                voiceActive = false
                voicePermissionPending = false
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); voice.close() }
    }
    val categories = remember(snapshot.categories, type, original) {
        val catalog = if (type == TransactionType.INCOME) snapshot.categories.income else snapshot.categories.expense
        if (original?.type == type && original.category !in catalog) catalog + original.category else catalog
    }
    val recent by produceState<List<Transaction>>(emptyList(), snapshot, type, category) {
        value = withContext(Dispatchers.Default) { LedgerQueries.recent(snapshot, type, category) }
    }
    fun receive(event: AndroidVoiceInput.Event) {
        when (event) {
            AndroidVoiceInput.Event.Listening -> { voiceActive = true; voiceMessage = "Mendengarkan…" }
            AndroidVoiceInput.Event.Processing -> voiceMessage = "Menunggu hasil pengenalan…"
            is AndroidVoiceInput.Event.Error -> { voiceActive = false; voiceMessage = event.message }
            is AndroidVoiceInput.Event.Transcript -> {
                transcript = event.text
                val parsed = VoiceParser.parse(event.text, Instant.now(), ZoneId.systemDefault())
                if (parsed.amount != null) voiceAmount = parsed.amount
                if (parsed.description.isNotBlank()) voiceDescription = parsed.description
                if (event.isFinal) {
                    voiceActive = false
                    voiceMessage = parsed.warning ?: "Periksa jumlah dan deskripsi sebelum menyimpan."
                }
            }
        }
    }
    fun startVoice() {
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return
        keyboard?.hide()
        if (!voiceOpen) {
            transcript = ""
            voiceAmount = null
            voiceDescription = ""
        }
        voiceOpen = true
        voiceActive = true
        voiceMessage = "Menyiapkan mikrofon…"
        voice.start(::receive)
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val requested = voicePermissionPending
        voicePermissionPending = false
        if (requested && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            if (granted) startVoice() else {
                voiceOpen = true
                voiceActive = false
                voiceMessage = "Izin mikrofon tidak diberikan. Anda tetap bisa mengetik jumlah dan deskripsi."
            }
        }
    }
    fun requestVoice() {
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startVoice()
        else {
            voicePermissionPending = true
            permission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    ModalBottomSheet(onDismissRequest = {
        if (imeVisible) keyboard?.hide() else if (!busy) onDismiss()
    },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true,
            confirmValueChange = { next ->
                if (next == androidx.compose.material3.SheetValue.Hidden && imeVisible) { keyboard?.hide(); false } else !latestBusy
            }),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val sheetKeyboard = LocalSoftwareKeyboardController.current
            val sheetImeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
            SideEffect { keyboard = sheetKeyboard; imeVisible = sheetImeVisible }
            LaunchedEffect(Unit) { if (original == null) focus.requestFocus() }
            Text(if (original == null) "Catat transaksi" else "Ubah catatan", style = MaterialTheme.typography.titleLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TransactionType.entries.forEach { choice ->
                    FilterChip(selected = choice == type, enabled = !busy && !request.fixedCategory,
                        onClick = { if (type != choice) { type = choice; category = "" } }, label = { Text(choice.label()) })
                }
            }
            OutlinedTextField(value = amount, onValueChange = { amount = it.filter { char -> char in '0'..'9' }; localError = null },
                label = { Text("Jumlah Rupiah") }, prefix = { Text("Rp ") },
                enabled = !busy, singleLine = true, visualTransformation = RupiahGrouping,
                textStyle = MaterialTheme.typography.headlineLarge,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth().focusRequester(focus))
            Column {
                OutlinedButton(onClick = { categoryOpen = true }, enabled = !busy && !request.fixedCategory,
                    modifier = Modifier.fillMaxWidth()) { Text(if (category.isEmpty()) "Pilih kategori" else "Kategori: $category") }
                DropdownMenu(expanded = categoryOpen, onDismissRequest = { categoryOpen = false }) {
                    categories.forEach { choice -> DropdownMenuItem(text = { Text(choice) }, onClick = { category = choice; categoryOpen = false }) }
                    if (categories.isEmpty()) DropdownMenuItem(text = { Text("Tambahkan kategori di Pengaturan") }, enabled = false, onClick = {})
                }
            }
            if (request.fixedCategory) Text("${type.label()} · $category", style = MaterialTheme.typography.bodyMedium)
            OutlinedTextField(value = description, onValueChange = { description = it; localError = null },
                label = { Text("Deskripsi") }, enabled = !busy, minLines = 2, maxLines = 5,
                supportingText = { Text("${description.length}/500 karakter") },
                modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { keyboard?.hide() }))
            DateButton(date, !busy) { dateText = it.toString(); localError = null }
            OutlinedButton(onClick = { requestVoice() }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Isi dengan suara") }
            if (recent.isNotEmpty()) {
                Text("Pakai catatan sebelumnya", style = MaterialTheme.typography.titleMedium)
                Text("Hanya jumlah dan deskripsi yang disalin.", style = MaterialTheme.typography.labelSmall)
                recent.forEach { previous ->
                    TextButton(onClick = { amount = previous.amount.toString(); description = previous.description },
                        enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                        Text("${rupiah(previous.amount)} · ${previous.description}")
                    }
                }
            }
            ErrorNotice(localError ?: error)
            Button(enabled = !busy && !voiceActive, onClick = {
                val parsed = amount.toLongOrNull()
                localError = when {
                    parsed == null || parsed !in 1L..999_999_999_999_999L -> "Isi jumlah dari Rp 1 sampai Rp 999.999.999.999.999."
                    category.isBlank() -> "Pilih kategori terlebih dahulu."
                    description.isBlank() -> "Isi deskripsi transaksi."
                    description.trim().length > 500 -> "Deskripsi paling panjang 500 karakter."
                    date.isAfter(LocalDate.now()) && date != original?.date?.atZone(ZoneId.systemDefault())?.toLocalDate() ->
                        "Tanggal baru atau tanggal yang diubah tidak boleh melewati hari ini."
                    else -> null
                }
                if (localError == null && parsed != null) onSave(original?.id, TransactionDraft(type, parsed, category, description, date))
            }, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "Menyimpan…" else "Simpan") }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = onDismiss, enabled = !busy) { Text("Batal") }
                if (original != null) TextButton(onClick = { confirmDelete = true }, enabled = !busy) {
                    Text("Hapus catatan", color = MaterialTheme.colorScheme.error)
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
    if (confirmDelete && original != null) AlertDialog(onDismissRequest = { if (!busy) confirmDelete = false },
        title = { Text("Hapus catatan ini?") },
        text = { Column { Text("${original.description}\n${rupiah(original.amount)}\nTindakan ini tidak dapat dibatalkan."); ErrorNotice(error) } },
        confirmButton = { TextButton(onClick = { onDelete(original.id) }, enabled = !busy) { Text("Hapus", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }, enabled = !busy) { Text("Batal") } })
    if (voiceOpen) AlertDialog(onDismissRequest = { voice.cancel(); voiceActive = false; voiceOpen = false },
        title = { Text("Catat dengan suara") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Layanan pengenalan suara di perangkat dapat memakai jaringan. Jenis, kategori, dan tanggal tidak berubah.")
                Text(voiceMessage)
                if (transcript.isNotBlank()) Text("Terdengar: $transcript")
                Text("Jumlah dikenali: ${voiceAmount?.let(::rupiah) ?: "belum dikenali"}\nDeskripsi: $voiceDescription")
                if (voiceActive) TextButton(onClick = { voice.stop(); voiceMessage = "Menunggu hasil pengenalan…" }) { Text("Selesai bicara") }
                else TextButton(onClick = { requestVoice() }) { Text("Coba lagi") }
            }
        }, confirmButton = { TextButton(onClick = {
            voice.cancel()
            voiceAmount?.let { amount = it.toString() }
            if (voiceDescription.isNotBlank()) description = voiceDescription
            voiceActive = false
            voiceOpen = false
        }) { Text(if (voiceActive) "Lanjut ketik manual" else "Gunakan dan periksa") } },
        dismissButton = { TextButton(onClick = { voice.cancel(); voiceActive = false; voiceOpen = false }) { Text("Batal") } })
}

private object RupiahGrouping : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        val formatted = buildString {
            raw.forEachIndexed { index, char ->
                if (index > 0 && (raw.length - index) % 3 == 0) append('.')
                append(char)
            }
        }
        return TransformedText(AnnotatedString(formatted), object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int = offset +
                (1 until raw.length).count { it <= offset && (raw.length - it) % 3 == 0 }
            override fun transformedToOriginal(offset: Int): Int = formatted.take(offset).count { it != '.' }
        })
    }
}
