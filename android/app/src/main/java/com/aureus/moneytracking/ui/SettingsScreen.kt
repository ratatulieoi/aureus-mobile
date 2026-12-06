package com.aureus.moneytracking.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

@Composable
internal fun SettingsScreen(theme: ThemeMode, onTheme: (ThemeMode) -> Unit,
    onCategories: () -> Unit, onBackup: () -> Unit) {
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PageHeading("Pengaturan")
        OutlinedButton(onClick = onCategories, modifier = Modifier.fillMaxWidth()) { Text("Kategori") }
        OutlinedButton(onClick = onBackup, modifier = Modifier.fillMaxWidth()) { Text("Backup & pulihkan") }
        HorizontalDivider(Modifier.padding(vertical = 12.dp))
        Text("Tampilan", style = MaterialTheme.typography.titleMedium)
        ThemeMode.entries.forEach { mode ->
            Row(Modifier.fillMaxWidth().selectable(selected = theme == mode, role = Role.RadioButton,
                onClick = { onTheme(mode) }).padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                RadioButton(selected = theme == mode, onClick = null)
                Text(mode.label)
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 12.dp))
        Text("Tentang Aureus", style = MaterialTheme.typography.titleMedium)
        Text("Catatan keuangan disimpan di perangkat ini. Tidak ada akun, sinkronisasi, analitik, atau pengiriman data ke server Aureus.")
        Text("Langganan dan aturan pengingat lama tetap tersimpan dalam data dan backup. Pencatatan otomatis tetap berjalan saat aplikasi dibuka. Pengingat yang sudah aktif mengikuti izin Android. Pengelolaannya tidak tersedia pada versi ini.",
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("Input suara memakai layanan pengenalan di perangkat. Layanan tersebut dapat memerlukan jaringan.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 24.dp))
    }
}

@Composable
internal fun BackupScreen(busy: Boolean, onImport: () -> Unit, onExport: () -> Unit, onArchive: () -> Unit) {
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        PageHeading("Backup & pulihkan", "Simpan salinan JSON sebelum mengganti atau memindahkan data.")
        Button(onClick = onExport, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Bagikan backup JSON") }
        Text("Backup versi 6.0 memuat transaksi, kategori, langganan, pengingat, dan preferensi pengingat. Pilih tempat penyimpanan melalui menu berbagi Android.")
        HorizontalDivider()
        OutlinedButton(onClick = onImport, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Pilih backup untuk dipulihkan") }
        Text("Mendukung versi 2.0 sampai 6.0. Anda dapat memeriksa jumlah catatan dan peringatan sebelum menyetujui penggantian. Data tidak digabungkan. Pengiriman pengingat dinonaktifkan setelah pemulihan.")
        HorizontalDivider()
        TextButton(onClick = onArchive, enabled = !busy) { Text("Bagikan arsip migrasi asli") }
        Text("Arsip menyimpan sumber lama tanpa mengubahnya. Arsip pemulihan berbeda dari backup 6.0 dan mungkin belum tersedia pada pemasangan baru.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 24.dp))
    }
}
