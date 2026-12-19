package com.aureus.moneytracking.ui.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.aureus.moneytracking.R
import com.aureus.moneytracking.contract.UNCATEGORIZED
import com.aureus.moneytracking.ui.EntryRequest
import com.aureus.moneytracking.ui.subscriptions.DeliveryControl
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.aureus.moneytracking.ui.AppActions
import com.aureus.moneytracking.ui.Page
import com.aureus.moneytracking.ui.ScreenState
import com.aureus.moneytracking.ui.design.*
import com.aureus.moneytracking.ui.updates.UpdateSettings

@Composable
fun SettingsScreen(state: ScreenState, actions: AppActions) {
    val data = state.snapshot
    val pending = remember(data.transactions) { data.transactions.count { it.category == null } }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHigh).safeDrawingPadding()
        .verticalScroll(rememberScrollState()).padding(horizontal = PageGutter).padding(bottom = 30.dp)) {
        PreferenceHeader("Pengaturan", actions::back)
        PreferenceGroup {
            Destination("Akun", R.drawable.awan_account_wallet, data.accounts.size.toString()) { actions.open(Page.ACCOUNTS) }
            Destination("Anggaran", R.drawable.glyph_budget, "Mulai tgl ${data.monthStartDay}") { actions.open(Page.BUDGETS) }
            Destination("Kategori", R.drawable.glyph_tag, (data.categories.expense.size + data.categories.income.size).toString()) { actions.open(Page.CATEGORIES) }
            Destination(UNCATEGORIZED, R.drawable.glyph_tag, "$pending transaksi", notice = pending > 0) {
                actions.open(Page.UNCATEGORIZED)
            }
            Destination("Favorit", R.drawable.glyph_star, data.templates.size.takeIf { it > 0 }?.toString()) { actions.open(Page.FAVORITES) }
            Destination("Pengingat langganan", R.drawable.glyph_bell,
                if (data.notifications.isNotEmpty()) "${data.notifications.size} aturan pengingat"
                else if (data.notificationPreferences.enabled) "Aktif" else "Nonaktif") { actions.open(Page.REMINDERS) }
            DeliveryControl(state, actions, daily = true)
        }
        Spacer(Modifier.height(12.dp))
        PreferenceGroup {
            Destination("Penyimpanan lokal", R.drawable.glyph_folder) { actions.open(Page.STORAGE) }
            PreferenceSwitch("Efek suara", data.soundEnabled, !state.busy) { value ->
                actions.write("") { setSoundEnabled(value, it) }
            }
            HorizontalDivider()
            val tap = rememberTapSound()
            PreferenceSwitch("Animasi awan", data.cloudMotion, !state.busy) { value ->
                tap()
                actions.write("") { setCloudMotion(value, it) }
            }
            HorizontalDivider()
            Destination("Pembaruan", R.drawable.glyph_repeat, state.update.available?.let { "Tersedia" }, notice = state.update.available != null) { actions.open(Page.UPDATES) }
            Destination("Tentang Aureus", R.drawable.glyph_info, state.update.installedVersion, divider = false) { actions.open(Page.ABOUT) }
        }
    }
}

@Composable
internal fun PreferenceHeader(title: String, onBack: () -> Unit, addLabel: String? = null, add: (() -> Unit)? = null) {
    val width = LocalConfiguration.current.screenWidthDp
    Row(Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 19.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        MotionIconButton(onClick = onBack, modifier = Modifier.size(44.dp).background(Color.White, CircleShape)) {
            Icon(painterResource(R.drawable.glyph_back), "Kembali")
        }
        Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineMedium,
            fontSize = (width * .063f).coerceIn(20.25f, 27.75f).sp, lineHeight = 1.17.em, letterSpacing = (-.043).em)
        if (addLabel != null) MotionIconButton(onClick = { add?.invoke() }, enabled = add != null,
            modifier = Modifier.size(44.dp).background(Color.White, CircleShape)) {
            Icon(painterResource(R.drawable.glyph_plus), addLabel)
        }
    }
}

@Composable
internal fun PreferencePanel(content: @Composable ColumnScope.() -> Unit) {
    val resize = if (motionEnabled()) Modifier.animateContentSize(tween(180)) else Modifier
    Column(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(21.dp)).then(resize).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
}

@Composable
internal fun PreferenceGroup(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(21.dp))
        .padding(horizontal = 16.dp, vertical = 3.dp), content = content)
}

@Composable
internal fun Destination(title: String, icon: Int, detail: String? = null, divider: Boolean = true, notice: Boolean = false, open: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).motionClick(onClick = open).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
        Icon(painterResource(icon), null, Modifier.size(20.dp),
            tint = if (icon == R.drawable.awan_account_wallet) Color.Unspecified else MaterialTheme.colorScheme.primary)
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
        if (detail != null) {
            if (notice) Box(Modifier.size(8.dp).background(Color(0xFFDC2638), CircleShape))
            Text(detail, Modifier.widthIn(max = 100.dp), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(painterResource(R.drawable.glyph_right), null, Modifier.size(16.dp), MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (divider) HorizontalDivider()
}

@Composable
internal fun UpdatesPage(state: ScreenState, actions: AppActions) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHigh).safeDrawingPadding()
        .verticalScroll(rememberScrollState()).padding(horizontal = PageGutter).padding(bottom = 30.dp)) {
        PreferenceHeader("Pembaruan", actions::back)
        UpdateSettings(state.update)
    }
}

@Composable
internal fun FavoritesPage(state: ScreenState, actions: AppActions) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHigh).safeDrawingPadding()
        .verticalScroll(rememberScrollState()).padding(horizontal = PageGutter).padding(bottom = 30.dp)) {
        PreferenceHeader("Favorit", actions::back)
        if (state.snapshot.templates.isEmpty()) SupportingText("Ketuk bintang pada transaksi untuk menyimpannya di sini.")
        else PreferenceGroup {
            state.snapshot.templates.forEach { item ->
                LedgerRow(item.description, subtitle = rupiah(item.amount), art = categoryArt(state.snapshot, item.category, item.type),
                    onClick = { actions.entry(EntryRequest.Favorite(item.id)) }) {
                    MotionIconButton(enabled = !state.busy, onClick = {
                        actions.write("Favorit dilepas") { deleteTemplate(item.id, it) }
                    }) { Icon(painterResource(R.drawable.glyph_starred), "Lepas ${item.description} dari favorit", tint = Color.Unspecified) }
                }
            }
        }
        PrimaryButton("Tambah dari riwayat", { actions.showHistory(com.aureus.moneytracking.contract.HistoryQuery()) }, Modifier.padding(top = 12.dp))
    }
}

@Composable
internal fun About(version: String, onBack: () -> Unit) {
    val context = LocalContext.current
    var linkError by remember { mutableStateOf(false) }
    val tap = rememberTapSound()
    fun open(url: String) {
        tap()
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
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHigh).safeDrawingPadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = PageGutter).padding(bottom = 30.dp),
    ) {
        PreferenceHeader("Tentang Aureus", onBack)
        PreferencePanel {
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
}

@Composable
internal fun SupportingText(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
