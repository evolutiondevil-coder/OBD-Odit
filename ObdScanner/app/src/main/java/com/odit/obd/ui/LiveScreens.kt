package com.odit.obd.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.odit.obd.check.BatteryTest
import com.odit.obd.obd.PidDef
import kotlin.math.roundToInt

@Composable
fun LiveScreen(vm: MainViewModel, snackbar: SnackbarHostState, actions: AppActions) {
    val l = vm.live
    Page(title = "Данни на живо", busy = vm.busy, snackbar = snackbar, onBack = null) { padding ->
        if (!vm.vehicleReady && l.supported.isEmpty()) {
            Column(Modifier.padding(listPadding(padding))) {
                NeedsCar(vm, "Обороти, температури, налягане, напрежение — с графики, най-ниски и най-високи стойности и запис в таблица.")
            }
            return@Page
        }
        if (l.loading) {
            Box(Modifier.padding(padding)) { CenteredLoading("Проверка кои параметри поддържа колата…") }
            return@Page
        }
        val pinned = l.pinned.mapNotNull { pid -> l.supported.firstOrNull { it.pid == pid } }
        val others = l.supported.filter { it.pid !in l.pinned }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding(padding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            l.error?.let { err -> item(key = "error") { StatusCard(Tone.BAD, "Грешка при четенето", err) } }
            if (pinned.isNotEmpty()) item(key = "live") { RecordBar(vm, actions) }
            items(pinned.chunked(2), key = { row -> row.joinToString { it.pid.toString() } }) { row ->
                TwoCells(
                    { m -> LiveTile(vm, row[0], m) },
                    { m -> if (row.size > 1) LiveTile(vm, row[1], m) else Spacer(m) },
                )
            }
            if (pinned.isNotEmpty()) item(key = "tap") { Hint("Докоснете стойност за голяма графика.") }
            if (others.isNotEmpty()) {
                item(key = "othersTitle") {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        SectionTitle("Други параметри")
                        Hint("Добавете с +. Колкото по-малко са показаните, толкова по-бързо се обновяват.")
                    }
                }
                items(others, key = { "o" + it.pid }) { def ->
                    InfoCard(modifier = Modifier.clip(RoundedCornerShape(24.dp)).clickable { l.togglePin(def.pid) }, padding = 14.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(def.name.tidy(), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            Icon(Icons.Filled.AddCircleOutline, contentDescription = "Добави", tint = Palette.Primary)
                        }
                    }
                }
            }
        }
    }
}

/** How fast values come, and the recording. */
@Composable
private fun RecordBar(vm: MainViewModel, actions: AppActions) {
    val l = vm.live
    val rec = l.recording
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PulseDot(if (l.silent) Palette.Warn else if (rec != null) Palette.Bad else Palette.Primary, 7.dp)
        Column(Modifier.weight(1f)) {
            if (l.silent) {
                Text("Колата не отговаря".tidy(), style = MaterialTheme.typography.titleSmall, color = Palette.Warn)
                Hint("Проверете контакта. Стойностите ще продължат сами.")
            } else if (rec != null) {
                Text("Записва се ${clockText(rec.lengthMs)}".tidy(), style = MaterialTheme.typography.titleSmall)
                Hint("Реда: ${rec.count}")
            } else {
                Text(if (l.rate != null) "Обновява се" else "Изчакване на колата", style = MaterialTheme.typography.titleSmall)
                Hint(l.rate?.let { "Около ${it.coerceAtLeast(1.0).roundToInt()} стойности в секунда" } ?: "Включено ли е запалването?")
            }
        }
        if (rec == null) {
            SecondaryButton("Запис", onClick = { l.startRecording() }, icon = Icons.Filled.FiberManualRecord, color = Palette.Bad, enabled = l.running)
        } else {
            SecondaryButton(
                "Спри",
                onClick = { vm.finishRecording()?.let { actions.shareTable(it) } ?: run { vm.message = "Още няма записани стойности." } },
                icon = Icons.Filled.Stop,
            )
        }
    }
}

private fun clockText(ms: Long): String = "%d:%02d".format(ms / 60_000, ms / 1000 % 60)

/** One live value: the number large, its last minute beside it, lowest and highest under it. */
@Composable
private fun LiveTile(vm: MainViewModel, def: PidDef, modifier: Modifier) {
    val s = vm.live.seriesOf(def)
    // With large text the number gets a little smaller, so that the unit still fits beside it.
    val large = LocalDensity.current.fontScale > 1.15f
    InfoCard(modifier = modifier.clip(RoundedCornerShape(24.dp)).clickable { vm.openChart(def.pid) }, padding = 14.dp) {
        Row(verticalAlignment = Alignment.Top) {
            Hint(def.name, modifier = Modifier.weight(1f))
            Icon(
                Icons.Filled.Close, contentDescription = "Премахни ${def.name}",
                tint = Palette.Muted,
                modifier = Modifier.size(22.dp).clip(CircleShape).clickable { vm.live.togglePin(def.pid) }.padding(2.dp),
            )
        }
        Spacer(Modifier.weight(1f))
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.alpha(if (s.missing) 0.45f else 1f)) {
            Text(s.number(), style = if (large) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium, color = Palette.Text, maxLines = 1)
            if (s.value != null) Text(def.unit, style = if (large) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium, color = Palette.Muted, maxLines = 1, softWrap = false, modifier = Modifier.padding(bottom = if (large) 2.dp else 4.dp))
        }
        Spark(s, Modifier.fillMaxWidth().height(34.dp))
        Text(
            if (s.min == null) " " else if (s.min == s.max) "без промяна" else "от ${s.number(s.min)} до ${s.number(s.max)}",
            style = MaterialTheme.typography.labelMedium, color = Palette.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

private val WINDOWS = listOf(30_000L to "30 с", 60_000L to "1 мин", 300_000L to "5 мин")

/** One value on the whole screen. */
@Composable
fun ChartScreen(vm: MainViewModel, snackbar: SnackbarHostState) {
    val l = vm.live
    val def = l.supported.firstOrNull { it.pid == l.focus }
    var window by rememberSaveable { mutableLongStateOf(60_000L) }
    Page(title = def?.name ?: "Графика", busy = vm.busy, snackbar = snackbar, onBack = { vm.back() }) { padding ->
        if (def == null) return@Page
        val s = l.seriesOf(def)
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BigNumber(s)
            InfoCard(padding = 12.dp) {
                LineChart(s, window, Modifier.height((LocalConfiguration.current.screenHeightDp * 0.42f).dp.coerceIn(170.dp, 340.dp)))
            }
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                WINDOWS.forEachIndexed { i, (ms, title) ->
                    SegmentedButton(
                        selected = window == ms,
                        onClick = { window = ms },
                        shape = SegmentedButtonDefaults.itemShape(i, WINDOWS.size),
                        colors = segmentColors(),
                        icon = {},
                    ) { Text(title.tidy(), style = MaterialTheme.typography.labelMedium, maxLines = 1) }
                }
            }
            InfoCard {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Figure("Най-ниска", s.number(s.min), def.unit, Modifier.weight(1f))
                    Figure("Най-висока", s.number(s.max), def.unit, Modifier.weight(1f))
                }
                LinkButton("Нулирай най-ниската и най-високата", onClick = { s.resetRange() }, icon = Icons.Filled.Refresh)
            }
            val others = l.pinned.filter { it != def.pid }.mapNotNull { p -> l.supported.firstOrNull { it.pid == p } }
            if (others.isNotEmpty()) {
                SectionTitle("Други стойности")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (o in others) Pill(o.name, false) { l.focus = o.pid }
                }
            }
            Hint("Плъзнете пръст по графиката, за да видите точната стойност в даден момент.", modifier = Modifier.padding(bottom = 12.dp))
        }
    }
}

@Composable
private fun BigNumber(s: LiveSeries) {
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(s.number(), style = MaterialTheme.typography.displaySmall, maxLines = 1)
        Text(s.def.unit, style = MaterialTheme.typography.titleMedium, color = Palette.Muted, modifier = Modifier.padding(bottom = 6.dp))
    }
}

@Composable
private fun Figure(label: String, value: String, unit: String, modifier: Modifier) {
    Column(modifier) {
        Hint(label)
        Text("$value $unit".trim().tidy(), style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
fun segmentColors() = SegmentedButtonDefaults.colors(
    activeContainerColor = Palette.Primary.copy(alpha = 0.2f),
    activeContentColor = Palette.Primary,
    activeBorderColor = Palette.Primary.copy(alpha = 0.6f),
    inactiveContainerColor = Color.Transparent,
    inactiveContentColor = Palette.Muted,
    inactiveBorderColor = Palette.Outline,
)

/** Watches the voltage while the user starts the engine. */
@Composable
fun BatteryScreen(vm: MainViewModel, snackbar: SnackbarHostState) {
    val run = vm.battery
    Page(
        title = "Акумулатор",
        busy = null,
        snackbar = snackbar,
        onBack = { vm.back() },
        actions = { IconButton(onClick = { vm.restartBatteryTest() }) { Icon(Icons.Filled.Refresh, contentDescription = "Започни отначало") } },
    ) { padding ->
        if (run == null || run.readings == 0) {
            Box(Modifier.padding(padding)) { CenteredLoading("Четене на напрежението…") }
            return@Page
        }
        val step = when {
            run.phase == BatteryTest.Phase.CRANKING -> "Двигателят се върти…"
            run.phase == BatteryTest.Phase.CHARGING && run.results.any { it.title.contains("работещ") } -> "Готово. Може да изгасите двигателя."
            run.phase == BatteryTest.Phase.CHARGING -> "Двигателят работи. Изчакайте няколко секунди."
            run.results.isEmpty() -> "Измервам при изгасен двигател…"
            else -> "Сега запалете двигателя."
        }
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StatusCard(Tone.INFO, step, icon = Icons.Filled.BatteryChargingFull)
            InfoCard(padding = 14.dp) {
                BigNumber(run.series)
                LineChart(run.series, 60_000, Modifier.height(220.dp))
            }
            AnimatedVisibility(run.results.isNotEmpty()) {
                InfoCard {
                    Text("Резултат", style = MaterialTheme.typography.titleMedium)
                    for (r in run.results) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Hint(r.title)
                                Text(r.state.text.tidy(), style = MaterialTheme.typography.bodyMedium)
                            }
                            Chip(volts(r.value), r.state.level.tone().color)
                        }
                    }
                }
            }
            Hint(
                "Напрежението се мери в диагностичната букса и е с няколко десети по-ниско от това на клемите. " +
                    "Адаптерът чете няколко пъти в секунда, затова много кратък спад при палене може да се пропусне. " +
                    "За точна оценка на стар акумулатор е нужен тест с товар.",
                modifier = Modifier.padding(bottom = 12.dp),
            )
        }
    }
}
