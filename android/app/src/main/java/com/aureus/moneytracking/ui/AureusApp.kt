package com.aureus.moneytracking.ui

import android.view.Window
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import com.aureus.moneytracking.ui.settings.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.aureus.moneytracking.contract.LedgerState
import com.aureus.moneytracking.ui.accounts.AccountsScreen
import com.aureus.moneytracking.ui.accounts.BudgetsScreen
import com.aureus.moneytracking.ui.design.AureusTheme
import com.aureus.moneytracking.ui.design.InlineError
import com.aureus.moneytracking.ui.design.PageGutter
import com.aureus.moneytracking.ui.design.motionEnabled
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
import com.aureus.moneytracking.ui.subscriptions.RemindersScreen
import com.aureus.moneytracking.ui.subscriptions.SubscriptionsScreen
import com.aureus.moneytracking.ui.updates.UpdatePrompt
import com.aureus.moneytracking.update.UpdateState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

@Composable
internal fun AureusApp(model: AureusViewModel, updates: StateFlow<UpdateState>, window: Window) {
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
    AureusTheme {
        val light = MaterialTheme.colorScheme.surface.luminance() > 0.5f
        SideEffect {
            WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = light
                isAppearanceLightNavigationBars = light
            }
        }
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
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
                        )
                        LocalStorageGate(state, actions) {
                            Box(Modifier.fillMaxSize()) {
                                Screens(state, nav, actions, model::select)
                                if (nav.current == null && nav.visibleTab == DockTab.HOME) DailyPrompt(state, actions)
                                if (!shell.busy && shell.failure == null && nav.current?.entry == null) UpdatePrompt(update)
                            }
                        }
                    }
                }
            }
            FeedbackHost(model.commits, model.state, shell)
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
private fun Screens(state: ScreenState, nav: Navigation, actions: AppActions, select: (DockTab) -> Unit) {
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    BackHandler(enabled = imeVisible || nav.canGoBack || state.busy) {
        if (imeVisible) {
            keyboard?.hide()
            focus.clearFocus(force = true)
        } else if (!state.busy) actions.back()
    }
    val context = LocalContext.current
    val privacy = remember(context) { context.getSharedPreferences("display", android.content.Context.MODE_PRIVATE) }
    var hidden by remember(privacy) { mutableStateOf(privacy.getBoolean("hideAmounts", false)) }
    // Keep one result per tab in memory. Never put transactions in the saved-state Bundle.
    val book = state.snapshot
    val home = remember(book.transactions, book.categories, book.budgets, book.monthStartDay, state.today, state.zone, state.period) {
        mutableStateOf<Result<HomeData>?>(null)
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
    val animatePage = remember(nav.screenKey, motion) {
        motion && previousRoute.screenKey != nav.screenKey &&
            (nav.current != null || previousRoute.visibleTab == nav.visibleTab)
    }
    val transition = if (animatePage) {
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
                Page.ABOUT -> About(state.update.installedVersion, actions::back)
                Page.CATEGORIES -> CategoriesScreen(state, actions)
                Page.UNCATEGORIZED -> UncategorizedScreen(state, actions)
                Page.REMINDERS -> RemindersScreen(state, actions)
                Page.ACCOUNTS -> AccountsScreen(state, actions, hidden)
                Page.BUDGETS -> BudgetsScreen(state, actions, hidden)
                null -> TransactionScreen(state, actions, checkNotNull(entry))
            }
            }
        }
    } else {
        AureusDockScaffold(
            selected = nav.visibleTab,
            onSelect = { focus.clearFocus(force = true); select(it) },
            onAdd = { focus.clearFocus(force = true); actions.entry(EntryRequest.New(state.activeType)) },
            dynamicEffects = motion,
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
                        if (step != 0) DockTab.entries.getOrNull(tab.ordinal + step)?.let(select)
                    },
                ) { _, delta -> distance += delta }
            }) {
                holder.SaveableStateProvider(nav.screenKey) {
                    when (tab) {
                        DockTab.HOME -> HomeScreen(state, actions, clearance, hidden, home) {
                            hidden = !hidden
                            privacy.edit().putBoolean("hideAmounts", hidden).apply()
                        }
                        DockTab.HISTORY -> HistoryScreen(state, actions, clearance, history)
                        DockTab.SUBSCRIPTIONS -> SubscriptionsScreen(state, actions, clearance)
                        DockTab.REPORTS -> ReportsScreen(state, actions, clearance, report)
                    }
                }
            }
        }
    }
}
