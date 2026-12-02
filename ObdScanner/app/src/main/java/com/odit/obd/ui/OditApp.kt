package com.odit.obd.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView

/** How deep a screen is: going deeper slides in from the right, going back from the left. */
private fun Screen.depth(): Int = when (this) {
    Screen.CONNECT -> 0
    Screen.HOME -> 1
    Screen.SERVICE -> 3
    else -> 2
}

@Composable
fun OditApp(
    vm: MainViewModel,
    withBluetooth: (() -> Unit) -> Unit,
    onShare: (String) -> Unit,
    onSearch: (String) -> Unit,
    onExportLog: () -> Unit,
    onOpenUrl: (String) -> Unit = {},
    onInstallApk: (java.io.File) -> Unit = {},
) {
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(vm.message) {
        val m = vm.message ?: return@LaunchedEffect
        vm.message = null
        snackbar.showSnackbar(m.tidy())
    }

    // Keep the screen on while connected to a car.
    val view = LocalView.current
    val connected = vm.conn is ConnState.Connected
    DisposableEffect(connected) {
        view.keepScreenOn = connected
        onDispose { view.keepScreenOn = false }
    }

    BackHandler(enabled = vm.screen != Screen.CONNECT && vm.screen != Screen.HOME) {
        if (vm.screen == Screen.MODULES) vm.stopModuleScan()
        vm.back()
    }

    if (!vm.onlineAsked && vm.screen == Screen.CONNECT && vm.splashDone) OnlineIntroDialog(vm)

    // The start animation lies over the app while it plays, then fades into it.
    Box {
        AppBackground {
            AnimatedContent(
                targetState = vm.screen,
                transitionSpec = {
                    val forward = targetState.depth() >= initialState.depth()
                    val dir = if (forward) 1 else -1
                    (slideInHorizontally(tween(320)) { w -> dir * w / 4 } + fadeIn(tween(320)))
                        .togetherWith(slideOutHorizontally(tween(260)) { w -> -dir * w / 6 } + fadeOut(tween(200)))
                },
                label = "screens",
            ) { screen ->
                when (screen) {
                    Screen.CONNECT -> ConnectScreen(vm, snackbar, withBluetooth)
                    Screen.HOME -> HomeScreen(vm, snackbar, onExportLog)
                    Screen.DTC -> DtcScreen(vm, snackbar, onShare, onSearch)
                    Screen.MODULES -> ModulesScreen(vm, snackbar, onShare, onSearch)
                    Screen.LIVE -> LiveScreen(vm, snackbar)
                    Screen.READINESS -> ReadinessScreen(vm, snackbar)
                    Screen.FREEZE -> FreezeScreen(vm, snackbar)
                    Screen.INFO -> InfoScreen(vm, snackbar, onExportLog)
                    Screen.TERMINAL -> TerminalScreen(vm, snackbar, onExportLog)
                    Screen.GARAGE -> GarageScreen(vm, snackbar)
                    Screen.SERVICE -> ServiceScreen(vm, snackbar, onOpenUrl)
                    Screen.SETTINGS -> SettingsScreen(vm, snackbar, onOpenUrl, onInstallApk)
                }
            }
        }
        SystemBarBackgrounds()
        if (!vm.splashDone) SplashScreen(onDone = { vm.finishSplash() })
    }
}

/**
 * Solid backgrounds behind the phone's own bars. The app draws edge to edge, so without them the
 * navigation bar (back, home, recent apps) and the status bar were see-through and their buttons and
 * icons could vanish over a card. Now they sit on the theme's colours, the navigation bar set off by a
 * fine line, as in other apps; their icons are dark on the light theme and light on the dark ones.
 */
@Composable
private fun BoxScope.SystemBarBackgrounds() {
    Box(
        Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            .windowInsetsTopHeight(WindowInsets.statusBars)
            .background(Palette.BackgroundTop),
    )
    val bars = WindowInsets.navigationBars
    val hasBar = bars.getBottom(LocalDensity.current) > 0
    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
        if (hasBar) Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.Outline))
        Box(
            Modifier
                .fillMaxWidth()
                .windowInsetsBottomHeight(bars)
                .background(Palette.Surface),
        )
    }
}
