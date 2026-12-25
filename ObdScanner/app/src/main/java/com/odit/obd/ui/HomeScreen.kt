package com.odit.obd.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.odit.obd.check.Battery
import com.odit.obd.check.BatteryLevel
import com.odit.obd.garage.DueDate
import com.odit.obd.garage.ServiceLevel
import com.odit.obd.obd.Readiness
import com.odit.obd.garage.daysLeftText

@Composable
fun HomeScreen(vm: MainViewModel, snackbar: SnackbarHostState, actions: AppActions) {
    var confirmClear by remember { mutableStateOf(false) }
    var confirmExit by remember { mutableStateOf(false) }
    var editVin by remember { mutableStateOf(false) }
    var editCar by remember { mutableStateOf(false) }

    Page(
        title = if (vm.demo) "Кола (демо)" else "Кола",
        busy = vm.busy,
        snackbar = snackbar,
        onBack = null,
        actions = {
            IconButton(onClick = { vm.refreshOverview() }, enabled = vm.vehicleReady && vm.busy == null) {
                Icon(Icons.Filled.Refresh, contentDescription = "Обнови")
            }
            IconButton(onClick = { confirmExit = true }) {
                Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = "Прекъсни връзката")
            }
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            VehicleCard(vm, onEditVin = { editVin = true }, onEditCar = { editCar = true })
            VinConflictCard(vm.overview.vinReport, vm.modules.modules)

            AnimatedVisibility(vm.vehicleError != null) {
                vm.vehicleError?.let { err -> NoCarCard(vm, err, actions.exportLog) }
            }

            val ready = vm.vehicleReady
            if (ready) CheckCard(vm)
            vm.car?.deadlines?.due()?.takeIf { it.isNotEmpty() }?.let { due -> DueCard(due) {
                val id = vm.car?.id
                if (id != null && vm.garageCars.any { it.id == id }) vm.openCar(id) else vm.open(Screen.GARAGE)
            } }

            SectionTitle("Диагностика")
            TwoCells(
                { Tile("Грешки на двигателя", "Четене по OBD2", Icons.Filled.ErrorOutline, Palette.Bad, ready, it) { vm.open(Screen.DTC) } },
                { Tile("Всички модули", "ABS, въздушни възглавници, табло…", Icons.Filled.Memory, Palette.Info, vm.adapterReady, it) { vm.open(Screen.MODULES) } },
            )
            TwoCells(
                {
                    Tile("Изтрий грешките", "На двигателя (OBD2)", Icons.Filled.CleaningServices, Palette.Warn, ready, it) {
                        if (ready) confirmClear = true else vm.open(Screen.DTC)
                    }
                },
                { Tile("Акумулатор", "Тест при палене", Icons.Filled.BatteryChargingFull, Palette.Primary, vm.adapterReady, it) { vm.open(Screen.BATTERY) } },
            )
            TwoCells(
                { Tile("Готовност", "Монитори преди ГТП", Icons.Filled.FactCheck, Palette.Ok, ready, it) { vm.open(Screen.READINESS) } },
                { Tile("Замразени данни", "Стойностите при грешката", Icons.Filled.AcUnit, Palette.Info, ready, it) { vm.open(Screen.FREEZE) } },
            )

            SectionTitle("Поддръжка")
            ServiceSummaryCard(vm.car) { vm.openService() }

            Hint(
                "Регенерацията на DPF, сервизният режим на спирачките и тестовете на компоненти са различни за всяка марка " +
                    "и не са включени — за тях използвайте уреда на производителя.",
                modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
            )
        }
    }

    if (editCar) {
        EditVehicleDialog(
            v = vm.vehicle,
            user = vm.car?.user ?: com.odit.obd.vehicle.UserVehicle(),
            title = vm.car?.title,
            onSave = { t, u -> vm.car?.id?.let { id -> vm.editGarageCar(id, t, u) } },
            onDismiss = { editCar = false },
        )
    }
    if (editVin) {
        VinDialog(
            initial = if (vm.overview.vinManual) vm.overview.vin.orEmpty() else "",
            onSave = { vm.setManualVin(it) },
            onDismiss = { editVin = false },
        )
    }
    if (confirmClear) ClearDialog(onConfirm = { confirmClear = false; vm.clearDtcs() }, onDismiss = { confirmClear = false })
    if (confirmExit) {
        AlertDialog(
            onDismissRequest = { confirmExit = false },
            containerColor = Palette.Surface,
            icon = { GlowIcon(Icons.AutoMirrored.Filled.ExitToApp, Palette.Muted) },
            title = { Text("Прекъсване на връзката?") },
            text = { Text("Връзката с адаптера ще се затвори. Данните за колата остават в гаража.") },
            confirmButton = { TextButton(onClick = { confirmExit = false; vm.disconnect() }) { Text("Прекъсни", color = Palette.Bad) } },
            dismissButton = { TextButton(onClick = { confirmExit = false }) { Text("Отказ", color = Palette.Muted) } },
        )
    }
}

/** The full check: one large button, and after it the verdict. */
@Composable
private fun CheckCard(vm: MainViewModel) {
    val c = vm.check
    val r = c.result
    val color = r?.verdict?.tone()?.color ?: Palette.Primary
    InfoCard(
        modifier = Modifier.clip(RoundedCornerShape(24.dp)).clickable { vm.open(Screen.CHECK) },
        color = color.copy(alpha = 0.10f),
        border = color.copy(alpha = 0.38f),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            GlowIcon(r?.verdict?.icon() ?: Icons.Filled.HealthAndSafety, color, size = 52.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text((r?.verdict?.title ?: "Пълна проверка").tidy(), style = MaterialTheme.typography.titleLarge, color = if (r != null) color else Palette.Text)
                Text((r?.summary ?: "Акумулатор, двигател, готовност и всички модули наведнъж.").tidy(), style = MaterialTheme.typography.bodyMedium, color = Palette.Muted)
            }
        }
        if (c.running) {
            FlowBar(c.progress, Modifier.fillMaxWidth())
        } else if (r == null) {
            PrimaryButton("Провери колата", onClick = { vm.open(Screen.CHECK); vm.runCheck() }, enabled = vm.busy == null, icon = Icons.Filled.PlayArrow, modifier = Modifier.fillMaxWidth())
        }
    }
}

/** Dates that are near or past. */
@Composable
fun DueCard(due: List<DueDate>, onClick: () -> Unit) {
    val late = due.any { it.level == ServiceLevel.OVERDUE }
    StatusCard(
        if (late) Tone.BAD else Tone.WARN,
        if (due.size == 1) due[0].kind.title else "Наближаващи срокове",
        if (due.size == 1) "${daysLeftText(due[0].daysLeft).replaceFirstChar { it.uppercase() }} (${day(due[0].date)})" else null,
        icon = Icons.Filled.Event,
        modifier = Modifier.clip(RoundedCornerShape(24.dp)).clickable(onClick = onClick),
    ) {
        if (due.size > 1) for (d in due) Text("${d.kind.title}: ${daysLeftText(d.daysLeft)}".tidy(), style = MaterialTheme.typography.bodyMedium)
    }
}

/** The car did not answer: why, what to try, and the VIN field right here. */
@Composable
private fun NoCarCard(vm: MainViewModel, err: String, onExportLog: () -> Unit) {
    var showAttempts by remember { mutableStateOf(false) }
    StatusCard(Tone.WARN, "Няма връзка с автомобила", err) {
        vm.connectDiagnosis?.let { Text(it.tidy(), style = MaterialTheme.typography.bodyMedium) }
        PrimaryButton("Опитай отново", onClick = { vm.retryVehicle() }, enabled = vm.busy == null, icon = Icons.Filled.Refresh, modifier = Modifier.fillMaxWidth())
        if (vm.overview.vin == null) {
            VinInlineEntry(
                vm,
                if (vm.vinChoices.isEmpty()) "Коя е колата? Въведете VIN — така се знаят марката, моделът и коя връзка да се опита първо:"
                else "Коя е колата? Въведете VIN или я изберете от гаража — така се знаят марката, моделът и коя връзка да се опита първо:",
            )
        }
        SecondaryButton(
            "Директна връзка (стари коли, K-line)",
            onClick = { vm.open(Screen.MODULES); vm.scanKLine() },
            enabled = vm.busy == null,
            modifier = Modifier.fillMaxWidth(),
        )
        Hint(
            "Директната връзка е експериментална: търси компютрите на колата един по един по стария K-line " +
                "протокол, когато колата няма OBD2. Чете и изтрива грешки, но без данни на живо.",
        )
        vm.adapterReport?.let { r -> for (line in r.verdict) Text(line.tidy(), style = MaterialTheme.typography.bodyMedium) }
        SecondaryButton(
            if (vm.adapterReport == null) "Провери адаптера (около 20 с)" else "Провери адаптера отново",
            onClick = { vm.runAdapterCheck() },
            enabled = vm.busy == null,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LinkButton("Изпрати лога", onClick = onExportLog)
            LinkButton(if (showAttempts) "Скрий подробностите" else "Подробности", onClick = { showAttempts = !showAttempts }, color = Palette.Muted)
        }
        AnimatedVisibility(showAttempts) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for (a in vm.connectAttempts) Hint("${a.protocol.title}: ${a.answer} (${seconds(a.ms)})")
            }
        }
    }
}

@Composable
fun ClearDialog(title: String = "Изтриване на грешките?", onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Palette.Surface,
        icon = { GlowIcon(Icons.Filled.CleaningServices, Palette.Warn) },
        title = { Text(title.tidy()) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (line in listOf(
                    "Запалването трябва да е включено, а двигателят — изгасен.",
                    "Изтриват се и замразените данни, а мониторите за готовност се нулират: преди ГТП " +
                        "колата трябва да се покара известно време.",
                    "Ако причината не е отстранена, грешката ще се появи отново.",
                )) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.padding(top = 8.dp).size(6.dp).clip(RoundedCornerShape(3.dp)).background(Palette.Warn))
                        Text(line.tidy(), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Изтрий", color = Palette.Bad) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отказ", color = Palette.Muted) } },
    )
}

@Composable
private fun VehicleCard(vm: MainViewModel, onEditVin: () -> Unit, onEditCar: () -> Unit) {
    val o = vm.overview
    var details by rememberSaveable { mutableStateOf(false) }
    InfoCard(color = Palette.SurfaceHigh.copy(alpha = 0.75f), border = Palette.Primary.copy(alpha = 0.25f)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            GlowIcon(Icons.Filled.DirectionsCar, Palette.Accent, size = 52.dp)
            Column(Modifier.weight(1f)) {
                val title = carTitle(vm.car, vm.vehicle) ?: if (vm.vehicleReady) "Автомобил" else "Адаптерът е свързан"
                Text(title.tidy(), style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                for (line in vehicleSubtitle(vm)) Hint(line)
                o.vin?.let { Text(it, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall, color = Palette.Muted) }
            }
            if (vm.car != null) {
                IconButton(onClick = onEditCar) { Icon(Icons.Filled.Edit, contentDescription = "Поправи данните", tint = Palette.Muted) }
            }
        }

        // The two things one wants to see at once: the engine lamp and the battery.
        val r = o.readiness
        val v = o.voltage
        when {
            r != null && v != null -> TwoCells({ LampStat(r, it) }, { VoltageStat(v, it) })
            r != null -> LampStat(r, Modifier.fillMaxWidth())
            v != null -> VoltageStat(v, Modifier.fillMaxWidth())
        }

        OnlineBusyNote(vm)
        if (o.vin == null && vm.vehicleReady && vm.busy == null) {
            KeyValue("VIN", "не е намерен")
            VinInlineEntry(
                vm,
                if (vm.vinChoices.isEmpty()) "Колата не съобщи VIN. Въведете го, за да се разпознае — има го на стикер в рамката на вратата и в талона:"
                else "Колата не съобщи VIN. Въведете го или изберете колата от гаража:",
            )
        }
        // Given by hand, or left from the car before the link dropped: it may be another one.
        if (o.vin != null && vm.busy == null && (o.vinManual || vm.vehicleError != null)) {
            if (!o.vinManual) Hint("Това е последната свързана кола. Ако адаптерът вече е в друга, изберете я:")
            LinkButton("Избери друга кола", onClick = { vm.chooseAnotherCar() }, icon = Icons.Filled.DirectionsCar)
        }
        CardDivider()
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { details = !details }.padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Данни за колата", style = MaterialTheme.typography.labelLarge, color = Palette.Muted, modifier = Modifier.weight(1f))
            Icon(
                if (details) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                contentDescription = if (details) "Скрий" else "Покажи", tint = Palette.Muted,
            )
        }
        if (details) {
            VehicleRows(vm.vehicle)
            o.vin?.let { KeyValue("VIN", it) }
            vinOrigin(o, vm.modules.modules)?.let { KeyValue("Източник на VIN", it) }
            if (vm.busy == null && o.vin != null && o.vinManual) LinkButton("Промени VIN", onClick = onEditVin)
            vm.protocol?.let { KeyValue("Протокол", it.title) }
            KeyValue("Адаптер", listOf(vm.adapterVersion, vm.linkDescription).filter { it.isNotBlank() }.joinToString(" · "))
        }
    }
}

/** Under the title: the model, then year and engine — or the state of the connection. */
private fun vehicleSubtitle(vm: MainViewModel): List<String> {
    if (!vm.vehicleReady && vm.overview.vin == null) return listOf(if (vm.conn is ConnState.Reconnecting) "Връзката се възстановява…" else "Колата още не отговаря")
    val v = vm.vehicle
    val year = v.year?.value?.toString() ?: v.modelYears
    return listOfNotNull(carModelLine(vm.car, v), listOfNotNull(year, v.engine?.value).joinToString(" · ").ifBlank { null })
}

@Composable
private fun LampStat(r: Readiness, modifier: Modifier) {
    MiniStat(
        if (r.milOn) "Лампата на двигателя свети" else "Лампата на двигателя не свети",
        if (r.milOn) errorsText(r.dtcCount) else "Без грешки",
        if (r.milOn) Palette.Bad else Palette.Ok,
        pulse = r.milOn, modifier = modifier,
    )
}

@Composable
private fun VoltageStat(volts: Double, modifier: Modifier) {
    val state = Battery.judge(volts, null)
    val text = when {
        volts >= Battery.CHARGING_FROM && state.level == BatteryLevel.GOOD -> "Зарежда се"
        volts >= Battery.CHARGING_FROM -> "Зареждане"
        state.level == BatteryLevel.GOOD -> "Акумулатор"
        else -> "Акумулаторът е слаб"
    }
    MiniStat(text, volts(volts), state.level.tone().color, icon = Icons.Filled.BatteryChargingFull, modifier = modifier)
}

/** A small framed figure: label, value, colour. */
@Composable
private fun MiniStat(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier,
    pulse: Boolean = false,
    icon: ImageVector? = null,
) {
    Column(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(color.copy(alpha = 0.10f))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (icon != null) Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
            else if (pulse) PulseDot(color, 8.dp)
            else Box(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(color))
            Text(value.tidy(), style = MaterialTheme.typography.titleMedium, color = color)
        }
        Text(label.tidy(), style = MaterialTheme.typography.bodySmall, color = Palette.Muted)
    }
}

@Composable
private fun Tile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    color: Color,
    enabled: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    InfoCard(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .clickable(onClick = onClick)
            .alpha(if (enabled) 1f else 0.45f),
        padding = 16.dp,
    ) {
        GlowIcon(icon, color, size = 46.dp)
        Text(title.tidy(), style = MaterialTheme.typography.titleMedium)
        Hint(subtitle)
    }
}
