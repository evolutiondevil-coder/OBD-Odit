package com.odit.obd.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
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
    androidx.compose.foundation.layout.Box {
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
        if (!vm.splashDone) SplashScreen(onDone = { vm.finishSplash() })
    }
}
