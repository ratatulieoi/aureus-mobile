package com.aureus.moneytracking.ui.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.SystemUpdate
import com.aureus.moneytracking.ui.EntryRequest
import com.aureus.moneytracking.ui.subscriptions.DeliveryControl
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.aureus.moneytracking.contract.ThemeMode
import com.aureus.moneytracking.ui.AppActions
import com.aureus.moneytracking.ui.Page
import com.aureus.moneytracking.ui.ScreenState
import com.aureus.moneytracking.ui.design.*
import com.aureus.moneytracking.ui.updates.UpdateSettings

@Composable
fun SettingsScreen(state: ScreenState, actions: AppActions) {
    val data = state.snapshot
    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(horizontal = PageGutter)) {
        ScreenHeader("Pengaturan", onBack = actions::back)
        Destination("Akun", Icons.Outlined.AccountBalanceWallet, "${data.accounts.size} akun") { actions.open(Page.ACCOUNTS) }
        Destination("Anggaran", Icons.Outlined.Savings, "Mulai tanggal ${data.monthStartDay}") { actions.open(Page.BUDGETS) }
        Destination("Kelola kategori", Icons.Outlined.Category, "${data.categories.expense.size} pengeluaran, ${data.categories.income.size} pemasukan") { actions.open(Page.CATEGORIES) }
        Destination("Favorit", Icons.Outlined.StarOutline, "${data.templates.size} favorit") { actions.open(Page.FAVORITES) }
        Destination("Pengingat langganan", Icons.Outlined.Notifications, if (data.notifications.isNotEmpty()) "${data.notifications.size} aturan pengingat" else if (data.notificationPreferences.enabled) "Aktif" else "Nonaktif") { actions.open(Page.REMINDERS) }
        DeliveryControl(state, actions, daily = true)
        Spacer(Modifier.height(16.dp))
        Destination("Penyimpanan lokal", Icons.Outlined.SaveAlt, "Data Aureus dan CSV") { actions.open(Page.STORAGE) }
        PreferenceSwitch("Efek suara", data.soundEnabled, !state.busy) { value ->
            actions.write("") { setSoundEnabled(value, it) }
        }
        PreferenceSwitch("Animasi awan", data.cloudMotion, !state.busy) { value ->
            actions.write("") { setCloudMotion(value, it) }
        }
        Destination("Pembaruan", Icons.Outlined.SystemUpdate, state.update.available?.let { "Versi ${it.versionName} tersedia" }.orEmpty()) { actions.open(Page.UPDATES) }
        Destination("Tentang Aureus", Icons.Outlined.Info, "Versi ${state.update.installedVersion}") { actions.open(Page.ABOUT) }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun PreferenceSwitch(label: String, checked: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(checked, enabled, Role.Switch, onValueChange = change),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Switch(checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
internal fun UpdatesPage(state: ScreenState, actions: AppActions) {
    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(horizontal = PageGutter)) {
        ScreenHeader("Pembaruan", onBack = actions::back)
        UpdateSettings(state.update)
    }
}

@Composable
internal fun FavoritesPage(state: ScreenState, actions: AppActions) {
    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(horizontal = PageGutter)) {
        ScreenHeader("Favorit", onBack = actions::back)
        if (state.snapshot.templates.isEmpty()) SupportingText("Pilih transaksi di Riwayat untuk menambah favorit.")
        state.snapshot.templates.forEach { item ->
            LedgerRow(item.description, subtitle = rupiah(item.amount), art = categoryArt(state.snapshot, item.category, item.type),
                onClick = { actions.entry(EntryRequest.Favorite(item.id)) }) {
                IconButton(enabled = !state.busy, onClick = {
                    actions.write("Favorit dilepas") { deleteTemplate(item.id, it) }
                }) { Icon(Icons.Outlined.StarOutline, "Lepas ${item.description} dari favorit") }
            }
        }
        PrimaryButton("Tambah dari riwayat", { actions.showHistory(com.aureus.moneytracking.contract.HistoryQuery()) })
    }
}

@Composable
private fun Destination(title: String, icon: ImageVector, subtitle: String, open: () -> Unit) {
    LedgerRow(title, subtitle = subtitle, icon = icon, onClick = open) {
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun About(version: String, onBack: () -> Unit) {
    val context = LocalContext.current
    var linkError by remember { mutableStateOf(false) }
    fun open(url: String) {
        linkError = try {
            context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
            false
        } catch (_: ActivityNotFoundException) {
            true
        } catch (_: SecurityException) {
            true
        }
    }
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = PageGutter).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ScreenHeader("Tentang Aureus", onBack = onBack)
        Surface(shape = MaterialTheme.shapes.large, color = BrandInk) {
            Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                AwanArt("aureus", Modifier.size(52.dp))
                Column(Modifier.padding(start = 10.dp)) {
                    Text("Aureus", color = BrandLime, style = MaterialTheme.typography.headlineSmall)
                    Text("Versi $version", color = BrandPaper, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        SupportingText("Aureus adalah aplikasi sumber terbuka untuk mencatat keuangan pribadi.")

        SectionLabel("Data dan privasi", Modifier.padding(top = 12.dp))
        SupportingText(
            "Anda bisa mencatat transaksi tanpa internet. Aureus menyimpan data keuangan di perangkat ini. " +
                "Hubungkan folder lokal dan periksa status penyimpanan sebelum menghapus aplikasi.",
        )
        SupportingText("Saat memeriksa pembaruan, Aureus menghubungi GitHub tanpa mengirim data keuangan.")
        SupportingText(
            "Jika Anda memilih input suara, layanan pengenal ucapan di perangkat bisa mengirim audio ke server penyedia layanan.",
        )

        SectionLabel("Proyek dan pembuat", Modifier.padding(top = 12.dp))
        LedgerRow(
            "Aureus di GitHub", subtitle = "Kode sumber dan laporan masalah",
            onClick = { open("https://github.com/ratatulieoi/aureus-mobile") },
        ) { Icon(Icons.AutoMirrored.Outlined.OpenInNew, "Buka tautan eksternal") }
        LedgerRow("Instagram", subtitle = "@rmeydani_", onClick = { open("https://instagram.com/rmeydani_") }) {
            Icon(Icons.AutoMirrored.Outlined.OpenInNew, "Buka tautan eksternal")
        }
        if (linkError) InlineError("Tautan tidak bisa dibuka. Pastikan ada peramban di perangkat ini.")
    }
}

@Composable
internal fun SupportingText(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
