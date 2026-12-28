package com.aureus.moneytracking.ui.home

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.res.painterResource
import com.aureus.moneytracking.R
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.aureus.moneytracking.contract.TransactionType.*
import com.aureus.moneytracking.domain.Categories
import com.aureus.moneytracking.ui.AppActions
import com.aureus.moneytracking.ui.EntryRequest
import com.aureus.moneytracking.ui.Page
import com.aureus.moneytracking.ui.ScreenState
import com.aureus.moneytracking.ui.design.*
import com.aureus.moneytracking.ui.settings.categoryError

@Composable
internal fun CategoryPicker(state: ScreenState, actions: AppActions, voice: Boolean, toggleVoice: () -> Unit, dismiss: () -> Unit) {
    val tap = rememberTapSound()
    val type = if (state.activeType == INCOME) INCOME else EXPENSE
    var adding by rememberSaveable { mutableStateOf(false) }
    fun start(name: String, mic: Boolean) {
        dismiss()
        actions.entry(EntryRequest.New(type, name, voice = mic))
    }
    if (adding) {
        var name by rememberSaveable { mutableStateOf("") }
        var icon by rememberSaveable { mutableStateOf("other") }
        val error = if (name.isEmpty()) null else categoryError(state.snapshot.categories, type, name)
        AureusSheet("Tambah kategori", onDismiss = { if (!state.busy) adding = false }, guardDismissal = state.busy,
            footer = {
                PrimaryButton("Simpan", enabled = !state.busy && name.isNotEmpty() && error == null, onClick = {
                    val category = Categories.normalize(name)
                    val art = icon
                    actions.write("Kategori disimpan", onCommitted = { start(category, voice) }) { generation ->
                        saveCategory(type, null, category, art, generation)
                    }
                })
            }) {
            OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), enabled = !state.busy, singleLine = true,
                label = { Text("Nama kategori") }, isError = error != null,
                supportingText = { Text(error ?: "Maksimal 100 karakter.") })
            SectionLabel("Ikon kategori")
            ArtChooser(icon) { icon = it }
        }
        return
    }
    val link = if (isNight) Mist.link else MaterialTheme.colorScheme.primary
    AureusSheet(if (voice) "Catat dengan suara" else "Pilih kategori", onDismiss = dismiss) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            MotionChoice("Pengeluaran", type == EXPENSE, Modifier.weight(1f), Mist.expenseTab) { actions.setActiveType(EXPENSE) }
            MotionChoice("Pemasukan", type == INCOME, Modifier.weight(1f), Mist.incomeTab) { actions.setActiveType(INCOME) }
            val mic = remember { MutableInteractionSource() }
            IconToggleButton(voice, { tap(); toggleVoice() }, modifier = Modifier.pressMotion(mic), interactionSource = mic) {
                Icon(painterResource(R.drawable.glyph_mic), "Catat dengan suara",
                    tint = if (isNight && !voice) link else LocalContentColor.current)
            }
        }
        val categories = Categories.list(state.snapshot.categories, type)
        for (line in (categories + "").chunked(3)) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                for (name in line) {
                    val create = name.isEmpty()
                    val source = remember { MutableInteractionSource() }
                    Column(Modifier.weight(1f).pressMotion(source, !state.busy)
                        .combinedClickable(source, LocalIndication.current, role = Role.Button, enabled = !state.busy,
                        onLongClickLabel = if (create) null else "Catat $name dengan suara",
                        onLongClick = if (create) null else ({ start(name, true) }),
                        onClick = { if (create) { tap(); adding = true } else start(name, voice) }).padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        if (create) {
                            Icon(painterResource(R.drawable.glyph_plus), null, Modifier.size(56.dp).background(MaterialTheme.colorScheme.surfaceVariant,
                                RoundedCornerShape(18.dp)).padding(16.dp), tint = link)
                        } else ArtBadge(categoryArt(state.snapshot, name, type), Modifier.size(56.dp))
                        Text(if (create) "Tambah kategori" else name, textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
                            color = if (create) link else MaterialTheme.colorScheme.onSurface)
                    }
                }
                repeat(3 - line.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        val manage = remember { MutableInteractionSource() }
        Button(onClick = { dismiss(); actions.open(Page.CATEGORIES) }, interactionSource = manage,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).pressMotion(manage),
            shape = MaterialTheme.shapes.medium, colors = ButtonDefaults.buttonColors(
                containerColor = if (isNight) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.surfaceVariant,
                contentColor = MaterialTheme.colorScheme.onSurface)) {
            Icon(painterResource(R.drawable.glyph_tag), null, Modifier.size(17.dp))
            Text("Kelola kategori", Modifier.padding(start = 8.dp))
        }
    }
}
