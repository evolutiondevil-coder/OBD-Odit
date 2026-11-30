package com.odit.obd.ui

import android.os.Build
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warehouse
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.odit.obd.bt.FoundDevice
import com.odit.obd.sim.DemoScenario

@Composable
fun ConnectScreen(vm: MainViewModel, snackbar: SnackbarHostState, withBluetooth: (() -> Unit) -> Unit) {
    var pickDemo by remember { mutableStateOf(false) }
    if (pickDemo) DemoDialog(vm, onDismiss = { pickDemo = false })
    val connecting = vm.conn is ConnState.Connecting

    Scaffold(
        containerColor = Color.Transparent,
        snackbarHost = {
            SnackbarHost(snackbar) { Snackbar(it, shape = RoundedCornerShape(18.dp), containerColor = Palette.SurfaceHigh, contentColor = Palette.Text) }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 18.dp, end = 18.dp,
                top = padding.calculateTopPadding() + 18.dp,
                bottom = padding.calculateBottomPadding() + 28.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item { Hero(spinning = connecting || vm.scanning) }
            (vm.update as? MainViewModel.UpdateState.Available)?.let { u ->
                item {
                    StatusCard(
                        Tone.OK, "Нова версия ${u.release.version}",
                        "Може да се изтегли и инсталира от приложението.",
                        icon = Icons.Filled.Settings,
                    ) {
                        PrimaryButton("Към обновяването", onClick = { vm.open(Screen.SETTINGS) }, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
            item { StatusCard(vm) }

            val last = vm.lastDevice
            if (last != null && !connecting) {
                item {
                    InfoCard {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            GlowIcon(Icons.Filled.BluetoothConnected, Palette.Primary)
                            Column(Modifier.weight(1f)) {
                                Hint("Последният адаптер")
                                Text(last.name, style = MaterialTheme.typography.titleMedium)
                                Hint(last.address)
                            }
                        }
                        PrimaryButton(
                            "Свържи",
                            onClick = { withBluetooth { vm.connect(last.address, last.name) } },
                            enabled = !connecting,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            item { SectionTitle("Търсене на адаптер") }
            item {
                InfoCard {
                    Hint("Вид връзка")
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        LinkMode.entries.forEachIndexed { i, mode ->
                            SegmentedButton(
                                selected = vm.linkMode == mode,
                                onClick = { vm.chooseLinkMode(mode) },
                                shape = SegmentedButtonDefaults.itemShape(i, LinkMode.entries.size),
                                colors = SegmentedButtonDefaults.colors(
                                    activeContainerColor = Palette.Primary.copy(alpha = 0.2f),
                                    activeContentColor = Palette.Primary,
                                    activeBorderColor = Palette.Primary.copy(alpha = 0.6f),
                                    inactiveContainerColor = Color.Transparent,
                                    inactiveContentColor = Palette.Muted,
                                    inactiveBorderColor = Palette.Outline,
                                ),
                                // No tick: the colour shows the choice, and "Класически" fits on one line.
                                icon = {},
                            ) { Text(mode.title, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false) }
                        }
                    }
                    if (vm.scanning) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Radar(Modifier.size(56.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Търсене" + runningDots(), style = MaterialTheme.typography.titleMedium)
                                Hint(if (vm.devices.isEmpty()) "Търся устройства наблизо" else "Намерени: ${vm.devices.size}")
                            }
                        }
                        SecondaryButton("Спри търсенето", onClick = { vm.stopScan() }, modifier = Modifier.fillMaxWidth())
                    } else {
                        PrimaryButton(
                            "Търси адаптери",
                            onClick = { withBluetooth { vm.startScan() } },
                            enabled = !connecting,
                            icon = Icons.Filled.Search,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            items(vm.devices, key = { it.address }) { d ->
                AppearIn {
                    DeviceRow(d, enabled = !connecting) { withBluetooth { vm.connect(d.address, d.name, d.seenBle) } }
                }
            }

            item { HowToCard() }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (vm.garageCars.isNotEmpty()) {
                        SecondaryButton(
                            "Гараж (${vm.garageCars.size})",
                            onClick = { vm.open(Screen.GARAGE) },
                            icon = Icons.Filled.Warehouse,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    SecondaryButton(
                        "Демо режим",
                        onClick = { pickDemo = true },
                        icon = Icons.Filled.Science,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            item {
                SecondaryButton(
                    "Настройки и информация",
                    onClick = { vm.open(Screen.SETTINGS) },
                    icon = Icons.Filled.Settings,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun Hero(spinning: Boolean) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        LogoMark(104.dp, spinning = spinning)
        Spacer(Modifier.height(4.dp))
        Text("Check OBD", style = MaterialTheme.typography.displaySmall, color = Palette.Text)
        Text(
            "Грешки, данни на живо и модули — с вашия OBD2 адаптер",
            style = MaterialTheme.typography.bodyMedium,
            color = Palette.Muted,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 24.dp),
        )
    }
}

@Composable
private fun StatusCard(vm: MainViewModel) {
    when (val c = vm.conn) {
        is ConnState.Connecting -> StatusCard(Tone.INFO, c.step.trimEnd('…') + runningDots(), icon = Icons.Filled.Bluetooth) {
            LinkButton("Отказ", onClick = { vm.disconnect() }, color = Palette.Muted)
        }
        is ConnState.Failed -> StatusCard(Tone.BAD, "Неуспешна връзка", c.message)
        else -> if (!vm.bluetoothAvailable) StatusCard(Tone.BAD, "Този телефон няма Bluetooth.")
    }
}

/** Waves spreading from the phone while it looks for adapters. */
@Composable
private fun Radar(modifier: Modifier) {
    val t = rememberInfiniteTransition(label = "radar")
    val p by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1_600, easing = LinearEasing)), label = "p")
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            for (i in 0..2) {
                val f = (p + i / 3f) % 1f
                drawCircle(Palette.Primary.copy(alpha = (1f - f) * 0.7f), radius = size.minDimension / 2 * f, style = Stroke(2.dp.toPx()))
            }
        }
        Box(Modifier.size(22.dp).clip(CircleShape).background(Palette.Primary), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Bluetooth, contentDescription = null, tint = Palette.OnPrimary, modifier = Modifier.size(14.dp))
        }
    }
}

/** Signal strength as 1–4 bars. */
@Composable
private fun SignalBars(rssi: Int) {
    val bars = when {
        rssi > -60 -> 4
        rssi > -70 -> 3
        rssi > -80 -> 2
        else -> 1
    }
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        for (i in 1..4) {
            Box(
                Modifier
                    .width(4.dp)
                    .height((5 + i * 4).dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (i <= bars) Palette.Primary else Palette.Outline),
            )
        }
    }
}

@Composable
private fun DeviceRow(d: FoundDevice, enabled: Boolean, onClick: () -> Unit) {
    InfoCard(
        modifier = Modifier.clip(RoundedCornerShape(24.dp)).clickable(enabled = enabled, onClick = onClick),
        color = if (d.looksLikeObd) Palette.SurfaceHigh else Palette.Surface,
        border = if (d.looksLikeObd) Palette.Primary.copy(alpha = 0.45f) else Palette.Outline.copy(alpha = 0.7f),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            GlowIcon(Icons.Filled.Bluetooth, if (d.looksLikeObd) Palette.Primary else Palette.Info, size = 42.dp)
            Column(Modifier.weight(1f)) {
                Text(d.name, style = MaterialTheme.typography.titleMedium)
                Hint(d.address)
            }
            d.rssi?.let { SignalBars(it) }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = Palette.Muted)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (d.looksLikeObd) Chip("OBD адаптер", Palette.Ok)
            if (d.seenBle) Chip("BLE", Palette.Info, dot = false)
            if (d.seenClassic) Chip("Класически", Palette.Info, dot = false)
            if (d.bonded) Chip("Сдвоен", Palette.Muted, dot = false)
        }
    }
}

@Composable
private fun HowToCard() {
    InfoCard(color = Palette.Background.copy(alpha = 0.6f)) {
        Text("Как да се свържа", style = MaterialTheme.typography.titleMedium)
        val steps = listOf(
            "Включете адаптера в OBD буксата — обикновено е под волана.",
            "Завъртете ключа на позиция ON или запалете двигателя.",
            "Натиснете „Търси адаптери“ и изберете своя. MUCAR BT200 обикновено се казва „MUCAR…“ или „BT200…“.",
            "Затворете приложенията MUCAR и DollarFix: адаптерът работи само с едно приложение наведнъж.",
        )
        steps.forEachIndexed { i, s ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                Box(
                    Modifier.size(26.dp).clip(CircleShape).background(Palette.Primary.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) { Text("${i + 1}", color = Palette.Primary, style = MaterialTheme.typography.labelMedium) }
                Text(s.tidy(), style = MaterialTheme.typography.bodyMedium, color = Palette.Text, modifier = Modifier.weight(1f))
            }
        }
        Hint("Ако телефонът поиска ПИН код, опитайте 1234 или 0000.")
        if (Build.VERSION.SDK_INT <= 30) {
            Hint("На тази версия на Android включете и „Местоположение“, иначе търсенето не намира устройства.", color = Palette.Warn)
        }
    }
}

@Composable
private fun DemoDialog(vm: MainViewModel, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Palette.Surface,
        icon = { GlowIcon(Icons.Filled.Science, Palette.Accent) },
        title = { Text("Демо автомобил") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Hint("Пробвайте приложението без кола — с измислен автомобил.")
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { vm.demoOnline = !vm.demoOnline },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = vm.demoOnline,
                        onCheckedChange = { vm.demoOnline = it },
                        colors = CheckboxDefaults.colors(checkedColor = Palette.Primary, checkmarkColor = Palette.OnPrimary),
                    )
                    Text("Симулирай интернет (онлайн помощ)", style = MaterialTheme.typography.bodyMedium)
                }
                for (sc in DemoScenario.entries) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Palette.SurfaceHigh.copy(alpha = 0.6f))
                            .clickable { onDismiss(); vm.connectDemo(sc) }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(Icons.Filled.DirectionsCar, contentDescription = null, tint = Palette.Accent, modifier = Modifier.size(22.dp))
                        Column(Modifier.weight(1f)) {
                            Text(sc.title.tidy(), fontWeight = FontWeight.SemiBold)
                            Hint(sc.description)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Затвори", color = Palette.Muted) } },
    )
}
