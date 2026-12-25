package com.odit.obd.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsEndWidth
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsStartWidth
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material.icons.filled.Warehouse
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.odit.obd.garage.ServiceLevel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.withTimeoutOrNull

/** What the screens ask of the phone: Bluetooth, sharing, the browser, the installer. */
class AppActions(
    val withBluetooth: (() -> Unit) -> Unit,
    val shareText: (String) -> Unit,
    /** Shares the current report as a PDF. */
    val sharePdf: () -> Unit,
    /** Shares a recording (CSV). */
    val shareTable: (String) -> Unit,
    val search: (String) -> Unit,
    val exportLog: () -> Unit,
    val openUrl: (String) -> Unit,
    val installApk: (java.io.File) -> Unit,
    /** Asks for the right to show notifications, if needed. */
    val allowNotifications: () -> Unit,
)

/** The bottom bar. */
private enum class Tab(val title: String, val icon: ImageVector, val screens: Set<Screen>) {
    CAR("Кола", Icons.Filled.DirectionsCar, setOf(Screen.HOME, Screen.CONNECT)),
    CHECK("Проверка", Icons.Filled.HealthAndSafety, setOf(Screen.CHECK)),
    LIVE("На живо", Icons.Filled.ShowChart, setOf(Screen.LIVE)),
    GARAGE("Гараж", Icons.Filled.Warehouse, setOf(Screen.GARAGE)),
    MORE("Още", Icons.Filled.MoreHoriz, setOf(Screen.SETTINGS)),
}

/**
 * A change of screens, in milliseconds: the old one fades away in FADE_OUT, the new one appears from FADE_START
 * on for FADE_IN. In the short time between them the layout may change without being seen.
 */
private const val FADE_OUT = 90
private const val FADE_START = 110
private const val FADE_IN = 220

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OditApp(vm: MainViewModel, actions: AppActions) {
    val snackbar = remember { SnackbarHostState() }
    val a11y = LocalAccessibilityManager.current
    // Not keyed on the message: emptying it would end this very effect, and the message with it (until
    // version 3.0.1 no message stayed for longer than a frame).
    LaunchedEffect(Unit) {
        snapshotFlow { vm.message }.filterNotNull().collectLatest { m ->
            // Long enough to read; people who asked the phone for more time get it.
            val ms = 2_500L + 55L * m.length
            vm.message = null
            withTimeoutOrNull(a11y?.calculateRecommendedTimeoutMillis(ms, containsText = true) ?: ms) {
                snackbar.showSnackbar(m.tidy(), duration = SnackbarDuration.Indefinite)
            }
        }
    }

    // Keep the screen on while connected to a car.
    val view = LocalView.current
    val connected = vm.conn is ConnState.Connected || vm.conn is ConnState.Reconnecting
    DisposableEffect(connected) {
        view.keepScreenOn = connected
        onDispose { view.keepScreenOn = false }
    }

    BackHandler(enabled = vm.screen != Screen.CONNECT && vm.screen != Screen.HOME) { vm.back() }

    if (!vm.onlineAsked && vm.screen == Screen.CONNECT && vm.splashDone) OnlineIntroDialog(vm)

    // The start animation lies over the app while it plays, then fades into it.
    Box {
        AppBackground {
            // On a phone turned on its side (in a holder in the car) the tabs stand at the side: a bar at the
            // bottom would leave little room for the content.
            val side = LocalConfiguration.current.let { it.screenWidthDp > it.screenHeightDp && it.screenHeightDp < 480 }
            Row(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
                if (side && vm.onTab) SideTabs(vm)
                Column(Modifier.weight(1f).imePadding()) {
                    val typing = WindowInsets.isImeVisible
                    // The bars at the bottom are drawn below, so the screens need no room for them.
                    Screens(
                        vm, snackbar, actions,
                        Modifier
                            .weight(1f)
                            .consumeWindowInsets(WindowInsets.navigationBars)
                            .consumeWindowInsets(WindowInsets.ime),
                    )
                    // The bar takes or gives back its room at once, in the moment when neither screen is seen:
                    // a bar that grows or shrinks would drag the screen along.
                    AnimatedVisibility(
                        vm.onTab && !typing && !side,
                        enter = expandVertically(snap(FADE_OUT)) + fadeIn(tween(FADE_IN, FADE_START)),
                        exit = shrinkVertically(snap(FADE_OUT)) + fadeOut(tween(FADE_OUT)),
                    ) {
                        BottomTabs(vm)
                    }
                    if (!typing) SystemNavigationBar()
                }
            }
            SideNavigationBar()
        }
        StatusBarBackground()
        if (!vm.splashDone) SplashScreen(onDone = { vm.finishSplash() })
    }
}

/**
 * The screens themselves. The old one fades away, then the new one appears in its place. Nothing slides, grows
 * or turns: movement in several directions at once was unpleasant to look at.
 */
@Composable
private fun Screens(vm: MainViewModel, snackbar: SnackbarHostState, actions: AppActions, modifier: Modifier) {
    AnimatedContent(
        targetState = vm.screen,
        transitionSpec = {
            ContentTransform(
                targetContentEnter = fadeIn(tween(FADE_IN, FADE_START, LinearOutSlowInEasing)),
                initialContentExit = fadeOut(tween(FADE_OUT, easing = FastOutLinearInEasing)),
                // Without this the frame around the screens would change its size with a movement of its own.
                sizeTransform = null,
            )
        },
        label = "screens",
        modifier = modifier,
    ) { screen ->
        when (screen) {
            Screen.CONNECT -> ConnectScreen(vm, snackbar, actions.withBluetooth)
            Screen.HOME -> HomeScreen(vm, snackbar, actions)
            Screen.CHECK -> CheckScreen(vm, snackbar, actions)
            Screen.DTC -> DtcScreen(vm, snackbar, actions)
            Screen.MODULES -> ModulesScreen(vm, snackbar, actions)
            Screen.LIVE -> LiveScreen(vm, snackbar, actions)
            Screen.CHART -> ChartScreen(vm, snackbar)
            Screen.BATTERY -> BatteryScreen(vm, snackbar)
            Screen.READINESS -> ReadinessScreen(vm, snackbar)
            Screen.FREEZE -> FreezeScreen(vm, snackbar)
            Screen.INFO -> InfoScreen(vm, snackbar, actions.exportLog)
            Screen.TERMINAL -> TerminalScreen(vm, snackbar, actions.exportLog)
            Screen.GARAGE -> GarageScreen(vm, snackbar)
            Screen.CAR -> CarScreen(vm, snackbar, actions)
            Screen.SERVICE -> ServiceScreen(vm, snackbar, actions.openUrl)
            Screen.SETTINGS -> SettingsScreen(vm, snackbar, actions)
        }
    }
}

/** The icon of a tab, with a dot when something there waits for the user: a date, a new version. */
@Composable
private fun TabIcon(vm: MainViewModel, tab: Tab) {
    val dot = when (tab) {
        Tab.GARAGE -> vm.garageCars.any { c ->
            c.deadlines.due().isNotEmpty() || c.service.status().level.let { it == ServiceLevel.SOON || it == ServiceLevel.OVERDUE }
        }
        Tab.MORE -> vm.updates.state.let { it is UpdateState.Available || it is UpdateState.Ready }
        else -> false
    }
    BadgedBox(badge = { if (dot) Badge(containerColor = if (tab == Tab.GARAGE) Palette.Warn else Palette.Primary) }) {
        Icon(tab.icon, contentDescription = null)
    }
}

@Composable
private fun BottomTabs(vm: MainViewModel) {
    Column {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.Outline))
        BoxWithConstraints {
            // One size for all the names, small enough for the longest to fit whole on a narrow phone.
            val style = MaterialTheme.typography.labelMedium
            val measurer = rememberTextMeasurer()
            val room = with(LocalDensity.current) { ((maxWidth - 40.dp) / Tab.entries.size).toPx() }
            val widest = Tab.entries.maxOf { measurer.measure(it.title, style, maxLines = 1).size.width }
            val size = style.fontSize * minOf(1f, room / widest)
            NavigationBar(containerColor = Palette.Surface, tonalElevation = 0.dp, windowInsets = WindowInsets(0)) {
                for (tab in Tab.entries) {
                    NavigationBarItem(
                        selected = vm.screen in tab.screens,
                        onClick = { vm.open(tab.screens.first()) },
                        icon = { TabIcon(vm, tab) },
                        label = { Text(tab.title, style = style, fontSize = size, maxLines = 1, softWrap = false) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Palette.Primary,
                            selectedTextColor = Palette.Primary,
                            indicatorColor = Palette.Primary.copy(alpha = 0.16f),
                            unselectedIconColor = Palette.Muted,
                            unselectedTextColor = Palette.Muted,
                        ),
                        modifier = Modifier.testTag("tab_" + tab.name),
                    )
                }
            }
        }
    }
}

@Composable
private fun SideTabs(vm: MainViewModel) {
    Row(Modifier.fillMaxHeight()) {
        Column(
            Modifier.fillMaxHeight().width(92.dp).background(Palette.Surface).windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Vertical))
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.SpaceEvenly,
        ) {
            for (tab in Tab.entries) {
                NavigationRailItem(
                    selected = vm.screen in tab.screens,
                    onClick = { vm.open(tab.screens.first()) },
                    icon = { TabIcon(vm, tab) },
                    label = { Text(tab.title, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false) },
                    colors = NavigationRailItemDefaults.colors(
                        selectedIconColor = Palette.Primary,
                        selectedTextColor = Palette.Primary,
                        indicatorColor = Palette.Primary.copy(alpha = 0.16f),
                        unselectedIconColor = Palette.Muted,
                        unselectedTextColor = Palette.Muted,
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("tab_" + tab.name),
                )
            }
        }
        Box(Modifier.fillMaxHeight().width(1.dp).background(Palette.Outline))
    }
}

/**
 * A solid background behind the phone's own navigation bar (back, home, recent apps), set off by a fine
 * line. The app draws edge to edge, and see-through buttons vanished over the cards.
 */
@Composable
private fun SystemNavigationBar() {
    val bars = WindowInsets.navigationBars
    if (bars.getBottom(LocalDensity.current) == 0) return
    Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.Outline))
    Box(Modifier.fillMaxWidth().windowInsetsBottomHeight(bars).background(Palette.BackgroundTop))
}

/** The same when the phone is turned and its buttons stand at the side. */
@Composable
private fun BoxScope.SideNavigationBar() {
    val bars = WindowInsets.navigationBars
    Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().windowInsetsEndWidth(bars).background(Palette.BackgroundTop))
    Box(Modifier.align(Alignment.CenterStart).fillMaxHeight().windowInsetsStartWidth(bars).background(Palette.BackgroundTop))
}

/** The same for the bar with the clock. */
@Composable
private fun BoxScope.StatusBarBackground() {
    Box(
        Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            .windowInsetsTopHeight(WindowInsets.statusBars)
            .background(Palette.BackgroundTop),
    )
}
