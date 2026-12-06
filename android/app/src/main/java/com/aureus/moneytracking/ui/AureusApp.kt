package com.aureus.moneytracking.ui

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aureus.moneytracking.R
import com.aureus.moneytracking.contract.LedgerRepository
import com.aureus.moneytracking.contract.LedgerState
import com.aureus.moneytracking.contract.TransactionType
import kotlinx.coroutines.flow.collect

private enum class Destination(val label: String) { OVERVIEW("Ringkasan"), HISTORY("Riwayat"), SETTINGS("Pengaturan") }
private enum class Utility { CATEGORIES, BACKUP }

@Composable
fun AureusApp(repository: LedgerRepository) {
    val context = LocalContext.current
    val factory = remember(repository) { object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = AureusViewModel(repository, context.applicationContext) as T
    } }
    val model: AureusViewModel = viewModel(factory = factory)
    val theme by model.theme.collectAsStateWithLifecycle()
    AureusTheme(theme) { AureusContent(model) }
}

@Composable
private fun AureusContent(model: AureusViewModel) {
    val context = LocalContext.current
    val view = LocalView.current
    val lightBars = MaterialTheme.colorScheme.background.luminance() > 0.5f
    SideEffect {
        (context as? Activity)?.window?.let { window ->
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = lightBars
                isAppearanceLightNavigationBars = lightBars
            }
        }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(model, lifecycle, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) model.foreground()
            if (event == Lifecycle.Event.ON_STOP) model.background()
        }
        lifecycle.addObserver(observer)
        val clockReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) model.foreground()
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_DATE_CHANGED)
        }
        ContextCompat.registerReceiver(context, clockReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { lifecycle.removeObserver(observer); context.unregisterReceiver(clockReceiver); model.background() }
    }
    val state by model.ledger.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    val error by model.error.collectAsStateWithLifecycle()
    val theme by model.theme.collectAsStateWithLifecycle()
    val now by model.now.collectAsStateWithLifecycle()
    val zone by model.zone.collectAsStateWithLifecycle()
    val deliveryWarning by model.deliveryWarning.collectAsStateWithLifecycle()
    val renewalWarning by model.renewalWarning.collectAsStateWithLifecycle()
    val preview by model.preview.collectAsStateWithLifecycle()
    val share by model.shareIntent.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var destination by remember { mutableStateOf(Destination.OVERVIEW) }
    var utility by remember { mutableStateOf<Utility?>(null) }
    val entry by model.entry.collectAsStateWithLifecycle()
    var activeType by remember { mutableStateOf(TransactionType.EXPENSE) }
    val backupPicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) result.data?.data?.let(model::readBackup)
    }
    fun pickBackup() {
        try { backupPicker.launch(model.importIntent()) }
        catch (_: Exception) { model.reportFileFailure() }
    }
    LaunchedEffect(share) {
        share?.let { intent ->
            try { context.startActivity(intent) } catch (_: Exception) { model.reportFileFailure() }
            model.consumeShare()
        }
    }
    LaunchedEffect(model) { model.message.collect { snackbar.showSnackbar(it) } }
    val keyboard = LocalSoftwareKeyboardController.current
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    BackHandler(enabled = entry == null && preview == null && (imeVisible || utility != null)) {
        if (imeVisible) keyboard?.hide() else { utility = null; model.clearError() }
    }
    val ready = state as? LedgerState.Ready
    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (ready != null && utility == null) NavigationBar {
                Destination.entries.forEachIndexed { index, target ->
                    NavigationBarItem(selected = target == destination, onClick = {
                        if (target != destination && target == Destination.OVERVIEW) activeType = TransactionType.EXPENSE
                        destination = target
                        model.clearError()
                    },
                        icon = { Text(listOf("≡", "◷", "☷")[index], modifier = Modifier.clearAndSetSemantics {}) },
                        label = { Text(target.label) })
                }
            }
        },
    ) { padding ->
        Surface(Modifier.fillMaxSize().padding(padding)) {
            Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Image(painterResource(R.mipmap.ic_launcher_foreground), contentDescription = "Logo Aureus", modifier = Modifier.size(40.dp))
                    Text("Aureus", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    if (utility != null) TextButton(onClick = { utility = null; model.clearError() }) { Text("Kembali") }
                    else if (ready != null) Button(onClick = { model.openEntry(EntryRequest(type = activeType)) }, enabled = !busy) { Text("Catat") }
                }
                HorizontalDivider()
                if (deliveryWarning != null) {
                    Text(deliveryWarning.orEmpty(), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
                    TextButton(onClick = model::retryDelivery) { Text("Coba lagi pengingat") }
                    HorizontalDivider()
                }
                if (renewalWarning != null) {
                    Text(renewalWarning.orEmpty(), style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(vertical = 8.dp))
                    TextButton(onClick = model::refresh) { Text("Coba baca ulang") }
                }
                Box(Modifier.weight(1f)) {
                    if (ready == null) MigrationScreen(state, busy, error, model::refresh, model::acceptMigration, ::pickBackup, model::exportArchive)
                    else when (utility) {
                        Utility.CATEGORIES -> CategoryScreen(ready.snapshot.categories, busy, error, model::addCategory, model::removeCategory)
                        Utility.BACKUP -> BackupScreen(busy, ::pickBackup, model::exportBackup, model::exportArchive)
                        null -> when (destination) {
                            Destination.OVERVIEW -> OverviewScreen(ready.snapshot, now, zone,
                                onType = { activeType = it }) { type, category ->
                                model.openEntry(EntryRequest(type = type, category = category, fixedCategory = category != null))
                            }
                            Destination.HISTORY -> HistoryScreen(ready.snapshot, zone) { transaction ->
                                model.openEntry(EntryRequest(transaction = transaction))
                            }
                            Destination.SETTINGS -> SettingsScreen(theme, model::setTheme,
                                { model.clearError(); utility = Utility.CATEGORIES }, { model.clearError(); utility = Utility.BACKUP })
                        }
                    }
                }
            }
        }
    }
    entry?.let { request ->
        if (ready != null) TransactionSheet(request, ready.snapshot, busy, error,
            onDismiss = model::closeEntry,
            onSave = { id, draft -> model.save(id, draft, model::closeEntry) },
            onDelete = { id -> model.delete(id, model::closeEntry) })
    }
    preview?.let { RestoreConfirmation(it, ready?.snapshot, busy, error, model::dismissPreview, model::restore) }
}
