package com.aureus.moneytracking.ui

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import com.aureus.moneytracking.ui.settings.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.aureus.moneytracking.contract.LedgerState
import com.aureus.moneytracking.contract.ThemeMode
import com.aureus.moneytracking.storage.LocalStorage
import com.aureus.moneytracking.ui.accounts.AccountsScreen
import com.aureus.moneytracking.ui.accounts.BudgetsScreen
import com.aureus.moneytracking.ui.design.SkyTheme
import com.aureus.moneytracking.ui.design.InlineError
import com.aureus.moneytracking.ui.design.PageGutter
import com.aureus.moneytracking.ui.design.motionEnabled
import com.aureus.moneytracking.ui.dock.AddMode
import com.aureus.moneytracking.ui.dock.AddTypeChooser
import com.aureus.moneytracking.ui.dock.AureusDockScaffold
import com.aureus.moneytracking.ui.dock.DockTab
import com.aureus.moneytracking.ui.entry.TransactionScreen
import com.aureus.moneytracking.ui.history.HistoryScreen
import com.aureus.moneytracking.ui.history.ReportsScreen
import com.aureus.moneytracking.ui.home.HomeScreen
import com.aureus.moneytracking.ui.home.HomeData
import com.aureus.moneytracking.ui.history.HistoryView
import com.aureus.moneytracking.ui.history.MonthReport
import com.aureus.moneytracking.ui.settings.CategoriesScreen
import com.aureus.moneytracking.ui.settings.SettingsScreen
import com.aureus.moneytracking.ui.subscriptions.SubscriptionsScreen
import com.aureus.moneytracking.ui.updates.UpdateNotice
import com.aureus.moneytracking.ui.updates.UpdatePrompt
import com.aureus.moneytracking.update.UpdateState
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

@Composable
internal fun AureusApp(
    model: AureusViewModel,
    updates: StateFlow<UpdateState>,
    splashExit: Deferred<Unit>?,
    showApp: (lightStatus: Boolean, lightNavigation: Boolean) -> Unit,
) {
    val shell by model.state.collectAsStateWithLifecycle()
    val update by updates.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, shell.frame.clock) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            delay(LocalClock().untilMidnight() + 1)
            model.refresh()
        }
    }
    val ledger = shell.frame.ledger
    val route = shell.navigation
    val actions = remember(model, route?.generation, route?.screenKey) { model.actions(route) }
    val context = LocalContext.current
    val privacy = remember(context) { context.getSharedPreferences("display", android.content.Context.MODE_PRIVATE) }
    var hidden by remember(privacy) { mutableStateOf(privacy.getBoolean("hideAmounts", false)) }
    val night = shell.scheduledNight ?: when (shell.pendingTheme ?: (ledger as? LedgerState.Ready)?.snapshot?.theme) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM, null -> isSystemInDarkTheme()
    }
    SkyTheme(
        night = night,
        homeGeneration = route?.takeIf { it.visibleTab == DockTab.HOME && it.current == null }?.generation,
        hidden = hidden,
        enabled = !shell.busy && shell.pendingTheme == null && shell.failure == null && splashExit == null,
        onChange = { actions.setTheme(if (it) ThemeMode.DARK else ThemeMode.LIGHT) },
    ) { lightStatus, lightNavigation ->
        val storage = if (splashExit != null) {
            LocalStorage.get(LocalContext.current).status.collectAsStateWithLifecycle().value
        } else null
        val covered = splashExit != null && motionEnabled() && ledger !is LedgerState.Recovery &&
            shell.failure == null && shell.frame.warning == null && storage?.issue == null
        var screenReady by remember(splashExit, route?.generation) { mutableStateOf(false) }
        val onContent = { success: Boolean ->
            if (success) screenReady = true else showApp(lightStatus, lightNavigation)
        }
        if (!covered) SideEffect { showApp(lightStatus, lightNavigation) }
        val content = if (covered) Modifier.clearAndSetSemantics { hideFromAccessibility() } else Modifier
        Box(Modifier.fillMaxSize().onPreviewKeyEvent { event ->
            val key = event.nativeKeyEvent
            covered && (!key.isSystem || key.keyCode == KeyEvent.KEYCODE_BACK)
        }) {
            Column(content.fillMaxSize()) {
                if (shell.frame.warning != null && ledger is LedgerState.Ready) {
                    InlineError(
                        checkNotNull(shell.frame.warning),
                        Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                            .heightIn(max = 144.dp).verticalScroll(rememberScrollState()).padding(horizontal = PageGutter),
                        actions::retry,
                    )
                }
                when (ledger) {
                    LedgerState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                    is LedgerState.Recovery -> BackupPage(ledger, actions, shell.busy)
                    is LedgerState.Ready -> key(ledger.generation) {
                        val nav = checkNotNull(route)
                        val clock = shell.frame.clock
                        val state = ScreenState(
                            ledger, clock.now, clock.zone, nav.activeType, nav.period, nav.history(clock.month),
                            nav.reportMonth(clock.month), update, shell.busy, shell.frame.blocked, shell.pendingStreak ?: ledger.snapshot.showStreak,
                            automaticTheme = shell.scheduledNight != null, savingTheme = shell.pendingTheme != null,
                        )
                        LocalStorageGate(state, actions, onStoragePage = nav.current?.page == Page.STORAGE) {
                            Box(Modifier.fillMaxSize()) {
                                Screens(state, nav, actions, model::select, if (covered) onContent else null, hidden) {
                                    hidden = !hidden
                                    privacy.edit().putBoolean("hideAmounts", hidden).apply()
                                }
                                if (!covered && !shell.busy && shell.failure == null && nav.current?.entry == null) {
                                    if (nav.current?.page != Page.UPDATES) UpdateNotice(update)
                                    UpdatePrompt(update)
                                }
                            }
                        }
                    }
                }
            }
            if (covered) {
                val welcomeReady = ledger is LedgerState.Ready && storage?.choosingLocation == true
                LaunchIntro(checkNotNull(splashExit), welcomeReady || screenReady) { showApp(lightStatus, lightNavigation) }
            } else {
                FeedbackHost(model.commits, model.state, shell)
            }
            shell.failure?.let { error ->
                AlertDialog(
                    onDismissRequest = model::dismissFailure,
                    title = { Text("Perubahan belum dikonfirmasi") },
                    text = { Text(error, Modifier.verticalScroll(rememberScrollState())) },
                    confirmButton = { TextButton(onClick = model::dismissFailure) { Text("Tutup") } },
                )
            }
        }
    }
}

@Composable
private fun Screens(
    state: ScreenState, nav: Navigation, actions: AppActions, select: (tab: DockTab, fromDock: Boolean) -> Unit,
    onContent: ((success: Boolean) -> Unit)?, hidden: Boolean, onHide: () -> Unit,
) {
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    BackHandler(enabled = imeVisible || nav.canGoBack || state.busy) {
        if (imeVisible) {
            keyboard?.hide()
            focus.clearFocus(force = true)
        } else if (!state.busy) actions.back()
    }
    // Keep one result per tab in memory. Never put transactions in the saved-state Bundle.
    val book = state.snapshot
    val home = remember(book.transactions, book.categories, book.budgets, book.monthStartDay, state.today, state.zone, state.period) {
        mutableStateOf<Result<HomeData>?>(null)
    }
    if (onContent != null) {
        val homeSelected = nav.current == null && nav.visibleTab == DockTab.HOME
        val success = if (homeSelected) home.value?.isSuccess else true
        if (success != null) SideEffect { onContent(success) }
    }
    val history = remember(book.transactions, book.accounts, book.categories, state.today, state.zone, state.history) {
        mutableStateOf<Result<HistoryView>?>(null)
    }
    val report = remember(book.transactions, book.categories, book.budgets, book.monthStartDay, state.today, state.zone, state.reportMonth) {
        mutableStateOf<Result<MonthReport>?>(null)
    }
    val holder = rememberSaveableStateHolder()
    var previous by remember { mutableStateOf(nav.stack) }
    SideEffect {
        previous.filterNot { it in nav.stack }.forEach { holder.removeState(it.key.toString()) }
        previous = nav.stack
    }
    var previousRoute by remember { mutableStateOf(nav) }
    val motion = motionEnabled()
    val animateTab = remember(nav.screenKey, motion) {
        motion && nav.current?.entry == null && nav.current?.page == null &&
            previousRoute.visibleTab != nav.visibleTab
    }
    val animatePage = remember(nav.screenKey, motion) {
        motion && previousRoute.screenKey != nav.screenKey &&
            (nav.current != null || previousRoute.visibleTab == nav.visibleTab)
    }
    val transition = if (animateTab) {
        val scale = remember(nav.screenKey) { Animatable(1.008f) }
        LaunchedEffect(scale) {
            val duration = if (nav.visibleTab == DockTab.SUBSCRIPTIONS) 300 else 175
            scale.animateTo(1f, tween(duration, easing = LinearOutSlowInEasing))
        }
        Modifier.graphicsLayer {
            scaleX = scale.value
            scaleY = scaleX
        }
    } else if (animatePage) {
        val direction = remember(nav.screenKey) {
            if (previousRoute.stack.size > nav.stack.size || previousRoute.visibleTab.ordinal > nav.visibleTab.ordinal) -1 else 1
        }
        val progress = remember(nav.screenKey) { Animatable(0f) }
        LaunchedEffect(progress) { progress.animateTo(1f, tween(255)) }
        Modifier.graphicsLayer {
            translationX = direction * 18.dp.toPx() * (1f - progress.value)
            alpha = .55f + .45f * progress.value
        }
    } else Modifier
    SideEffect { previousRoute = nav }
    val destination = nav.current
    val entry = destination?.entry
    val page = destination?.page
    if (entry != null || page != null) {
        Box(Modifier.fillMaxSize().then(transition)) {
            holder.SaveableStateProvider(nav.screenKey) {
            when (page) {
                Page.SETTINGS -> SettingsScreen(state, actions)
                Page.STORAGE -> LocalStoragePanel(state, actions)
                Page.FAVORITES -> FavoritesPage(state, actions)
                Page.UPDATES -> UpdatesPage(state, actions)
                Page.ABOUT -> About(actions::back)
                Page.CATEGORIES -> CategoriesScreen(state, actions)
                Page.UNCATEGORIZED -> UncategorizedScreen(state, actions)
                Page.ACCOUNTS -> AccountsScreen(state, actions, hidden)
                Page.BUDGETS -> BudgetsScreen(state, actions, hidden)
                null -> TransactionScreen(state, actions, checkNotNull(entry))
            }
            }
        }
    } else {
        // The gesture only opens a chooser. Never restore a pending voice intent.
        var addMode by remember(nav.screenKey, state.busy) { mutableStateOf<AddMode?>(null) }
        AureusDockScaffold(
            selected = nav.visibleTab,
            onSelect = { focus.clearFocus(force = true); select(it, true) },
            onAdd = { focus.clearFocus(force = true); addMode = it },
            enabled = !state.busy,
            dynamicEffects = motion,
            addMenu = {
                addMode?.let { mode ->
                    AddTypeChooser(mode, onDismiss = { addMode = null }) { request ->
                        addMode = null
                        actions.entry(request)
                    }
                }
            },
        ) { clearance ->
            val tab = nav.visibleTab
            Box(Modifier.fillMaxSize().then(transition).pointerInput(tab, imeVisible) {
                if (imeVisible) return@pointerInput
                var distance = 0f
                detectHorizontalDragGestures(
                    onDragStart = { distance = 0f },
                    onDragEnd = {
                        val step = when {
                            distance < -64.dp.toPx() -> 1
                            distance > 64.dp.toPx() -> -1
                            else -> 0
                        }
                        if (step != 0) DockTab.entries.getOrNull(tab.ordinal + step)?.let { select(it, false) }
                    },
                ) { _, delta -> distance += delta }
            }) {
                holder.SaveableStateProvider(nav.screenKey) {
                    when (tab) {
                        DockTab.HOME -> HomeScreen(state, actions, clearance, hidden, home, onHide)
                        DockTab.HISTORY -> HistoryScreen(state, actions, clearance, history)
                        DockTab.SUBSCRIPTIONS -> SubscriptionsScreen(state, actions, clearance)
                        DockTab.REPORTS -> ReportsScreen(state, actions, clearance, report)
                    }
                }
            }
        }
    }
}
