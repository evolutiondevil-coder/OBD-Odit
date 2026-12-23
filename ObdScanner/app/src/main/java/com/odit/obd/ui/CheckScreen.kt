package com.odit.obd.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.odit.obd.check.BatteryLevel
import com.odit.obd.check.CheckStep
import com.odit.obd.check.HealthResult
import com.odit.obd.check.Verdict
import com.odit.obd.obd.Dtc
import com.odit.obd.obd.DtcAdvisor
import com.odit.obd.obd.ObdSession
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val whenFmt = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.US)

fun Verdict.tone(): Tone = when (this) {
    Verdict.GOOD -> Tone.OK
    Verdict.ATTENTION, Verdict.INCOMPLETE -> Tone.WARN
    Verdict.SERIOUS, Verdict.STOP -> Tone.BAD
}

fun Verdict.icon(): ImageVector = when (this) {
    Verdict.GOOD -> Icons.Filled.CheckCircle
    Verdict.ATTENTION, Verdict.INCOMPLETE -> Icons.Filled.Warning
    Verdict.SERIOUS, Verdict.STOP -> Icons.Filled.Error
}

fun BatteryLevel.tone(): Tone = when (this) {
    BatteryLevel.GOOD -> Tone.OK
    BatteryLevel.WEAK -> Tone.WARN
    BatteryLevel.BAD -> Tone.BAD
}

private fun CheckStep.icon(): ImageVector = when (this) {
    CheckStep.BATTERY -> Icons.Filled.BatteryChargingFull
    CheckStep.ENGINE -> Icons.Filled.ErrorOutline
    CheckStep.READINESS -> Icons.Filled.FactCheck
    CheckStep.MODULES -> Icons.Filled.Memory
}

private fun CheckStep.what(): String = when (this) {
    CheckStep.BATTERY -> "Напрежение и зареждане"
    CheckStep.ENGINE -> "Запаметени, изчакващи и постоянни грешки"
    CheckStep.READINESS -> "Лампата на двигателя и мониторите за ГТП"
    CheckStep.MODULES -> "ABS, въздушни възглавници, табло и останалите"
}

@Composable
fun CheckScreen(vm: MainViewModel, snackbar: SnackbarHostState, actions: AppActions) {
    val c = vm.check
    Page(
        title = "Пълна проверка",
        busy = if (c.running) null else vm.busy,
        snackbar = snackbar,
        onBack = null,
        actions = { ShareAction(vm, actions, enabled = c.result != null && !c.running) },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = listPadding(padding),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            c.error?.let { item(key = "error") { StatusCard(Tone.BAD, "Проверката спря", it) } }
            val r = c.result
            when {
                c.running -> item(key = "running") { RunningCard(vm) }
                r != null -> result(vm, r, actions)
                !vm.vehicleReady -> item(key = "none") {
                    NeedsCar(vm, "Проверява акумулатора, двигателя, готовността за ГТП и всички модули наведнъж и казва накратко в какво състояние е колата.")
                }
                else -> item(key = "start") { StartCard(vm) }
            }
        }
    }
}

/** Shown on the tabs that need a connected car. */
@Composable
fun NeedsCar(vm: MainViewModel, what: String) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BigState(Icons.Filled.DirectionsCar, Tone.INFO, if (vm.adapterReady) "Колата не отговаря" else "Няма свързана кола", what)
        PrimaryButton(if (vm.adapterReady) "Към колата" else "Свържете се", onClick = { vm.open(Screen.HOME) }, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun StartCard(vm: MainViewModel) {
    InfoCard(color = Palette.Primary.copy(alpha = 0.08f), border = Palette.Primary.copy(alpha = 0.3f)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            GlowIcon(Icons.Filled.HealthAndSafety, Palette.Primary, size = 56.dp)
            Column(Modifier.weight(1f)) {
                Text("Състоянието на колата с едно натискане".tidy(), style = MaterialTheme.typography.titleMedium)
                Hint(if (vm.protocol?.isCan == true) "Отнема около половин минута." else "Отнема няколко секунди.")
            }
        }
        CardDivider()
        for (s in CheckStep.entries) InfoLine(s.icon(), Palette.Info, s.title, s.what())
        PrimaryButton("Започни проверката", onClick = { vm.runCheck() }, enabled = vm.busy == null, icon = Icons.Filled.PlayArrow, modifier = Modifier.fillMaxWidth())
        Hint("Запалването трябва да е включено. Проверката само чете — нищо не се изтрива и не се променя.")
    }
    vm.car?.lastCheck()?.let { last ->
        Hint(
            "Предишна проверка: ${whenFmt.format(Date(last.time))} — " + if (last.codes.isEmpty()) "без грешки." else last.codes.joinToString(", ") + ".",
            modifier = Modifier.padding(top = 10.dp, start = 4.dp, end = 4.dp),
        )
    }
}

@Composable
private fun RunningCard(vm: MainViewModel) {
    val c = vm.check
    InfoCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            LogoMark(44.dp, spinning = true)
            Column(Modifier.weight(1f)) {
                Text("Проверявам колата" + runningDots(), style = MaterialTheme.typography.titleMedium)
                Hint("Не изключвайте запалването.")
            }
        }
        FlowBar(c.progress, Modifier.fillMaxWidth())
        for (s in CheckStep.entries) {
            val now = c.step ?: return@InfoCard
            val done = s < now
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(26.dp), contentAlignment = Alignment.Center) {
                    when {
                        done -> Icon(Icons.Filled.CheckCircle, contentDescription = "Готово", tint = Palette.Ok)
                        s == now -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.5.dp, color = Palette.Primary)
                        else -> Box(Modifier.size(10.dp).clip(CircleShape).background(Palette.Outline))
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(s.title, style = MaterialTheme.typography.titleSmall, color = if (done || s == now) Palette.Text else Palette.Muted)
                    AnimatedVisibility(s == now) {
                        Hint(if (s == CheckStep.MODULES && vm.modules.scanning) "Намерени: ${vm.modules.modules.size} · адрес ${c.detail}" else s.what())
                    }
                }
            }
        }
        SecondaryButton("Спри", onClick = { vm.stopCheck() }, icon = Icons.Filled.Stop, modifier = Modifier.fillMaxWidth())
    }
}

/** A code of the result and the control unit it came from. */
private class Finding(val dtc: Dtc, val source: String)

private fun findings(r: HealthResult): List<Finding> {
    val sources = LinkedHashMap<String, MutableList<String>>()
    for (e in r.engine.orEmpty()) sources.getOrPut(e.dtc.code) { mutableListOf() } += ObdSession.ecuName(e.ecu)
    for (m in r.modules.orEmpty()) for (d in m.dtcs) sources.getOrPut(d.code) { mutableListOf() } += m.title
    return r.codes.sortedByDescending { DtcAdvisor.severityOf(it) }
        .map { Finding(it, sources[it.code].orEmpty().distinct().joinToString(", ")) }
}

private fun androidx.compose.foundation.lazy.LazyListScope.result(vm: MainViewModel, r: HealthResult, actions: AppActions) {
    val v = r.verdict
    item(key = "verdict") {
        AppearIn {
            InfoCard(color = v.tone().color.copy(alpha = 0.10f), border = v.tone().color.copy(alpha = 0.4f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    GlowIcon(v.icon(), v.tone().color, size = 64.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(v.title.tidy(), style = MaterialTheme.typography.headlineSmall, color = v.tone().color)
                        Text(r.summary.tidy(), style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Changes(vm, r)
                Hint(whenFmt.format(Date(r.time)))
            }
        }
    }
    item(key = "share") {
        TwoCells(
            { PrimaryButton("PDF отчет", onClick = actions.sharePdf, icon = Icons.Filled.PictureAsPdf, modifier = it) },
            { SecondaryButton("Като текст", onClick = { actions.shareText(vm.report().toText()) }, icon = Icons.Filled.Share, modifier = it) },
        )
    }
    if (r.advice.isNotEmpty()) {
        item(key = "advice") {
            InfoCard {
                Text("Какво да направите", style = MaterialTheme.typography.titleMedium)
                for (a in r.advice) Bullet(a, v.tone().color)
            }
        }
    }
    item(key = "parts") {
        InfoCard {
            r.battery?.let { b -> PartRow(CheckStep.BATTERY, volts(r.voltage!!) + " — " + b.text.replaceFirstChar { it.lowercase() }, b.level.tone()) }
            PartRow(
                CheckStep.ENGINE,
                r.engine?.let { if (it.isEmpty()) "Няма грешки" else errorsText(it.map { e -> e.dtc.code }.distinct().size) }
                    ?: (r.engineError ?: "Не можа да се прочете"),
                r.engine?.let { if (it.isEmpty()) Tone.OK else Tone.BAD } ?: Tone.WARN,
            )
            PartRow(
                CheckStep.READINESS,
                r.readiness?.let { rd ->
                    (if (rd.milOn) "Лампата на двигателя свети. " else "") +
                        if (rd.incomplete.isEmpty()) "Всички монитори са готови" else "Неготови монитори: ${rd.incomplete.size}"
                } ?: "Колата не върна данни",
                r.readiness?.let { if (it.milOn) Tone.BAD else if (it.incomplete.isEmpty()) Tone.OK else Tone.WARN } ?: Tone.WARN,
            )
            val faulty = r.modules.orEmpty().filter { it.dtcs.isNotEmpty() }
            PartRow(
                CheckStep.MODULES,
                r.modules?.let { modulesText(it.size) + if (faulty.isEmpty()) ", без грешки" else ", с грешки: " + faulty.joinToString(", ") { m -> m.title } }
                    ?: r.modulesNote.orEmpty(),
                if (r.modules == null) Tone.NEUTRAL else if (faulty.isEmpty()) Tone.OK else Tone.BAD,
            )
        }
    }
    val list = findings(r)
    if (list.isNotEmpty()) {
        item(key = "codes") { SectionTitle("Грешки (${list.size})") }
        items(list, key = { "f" + it.dtc.code }) { f ->
            DtcCard(f.dtc, f.source, actions.search, vm.vehicle.shortName.ifBlank { null })
        }
        if (vm.vehicleReady) {
            item(key = "clear") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Hint("След ремонт изтрийте грешките и направете нова проверка — тя ще покаже какво се е върнало.")
                    TwoCells(
                        { SecondaryButton("Двигател", onClick = { vm.open(Screen.DTC) }, icon = Icons.Filled.ErrorOutline, modifier = it) },
                        { SecondaryButton("Модули", onClick = { vm.open(Screen.MODULES) }, icon = Icons.Filled.Memory, modifier = it) },
                    )
                }
            }
        }
    }
    item(key = "again") {
        SecondaryButton("Провери отново", onClick = { vm.runCheck() }, enabled = vm.vehicleReady && vm.busy == null, icon = Icons.Filled.Refresh, modifier = Modifier.fillMaxWidth())
    }
}

/** New and gone codes since the last check of this car. */
@Composable
private fun Changes(vm: MainViewModel, r: HealthResult) {
    val before = vm.check.previous ?: return
    val (new, gone) = r.changes(before.codes)
    val date = day(before.time)
    if (new.isEmpty() && gone.isEmpty()) {
        Hint("Без промяна от предишната проверка ($date).")
        return
    }
    if (new.isNotEmpty()) Text("Нови от $date: ${new.joinToString(", ")}".tidy(), style = MaterialTheme.typography.bodyMedium, color = Palette.Bad)
    if (gone.isNotEmpty()) Text("Вече ги няма: ${gone.joinToString(", ")}".tidy(), style = MaterialTheme.typography.bodyMedium, color = Palette.Ok)
}

@Composable
private fun PartRow(step: CheckStep, text: String, tone: Tone) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        GlowIcon(step.icon(), tone.color, size = 38.dp)
        Column(Modifier.weight(1f)) {
            Text(step.title, style = MaterialTheme.typography.titleSmall)
            Text(text.tidy(), style = MaterialTheme.typography.bodyMedium, color = if (tone == Tone.BAD || tone == Tone.WARN) tone.color else Palette.Muted)
        }
    }
}
