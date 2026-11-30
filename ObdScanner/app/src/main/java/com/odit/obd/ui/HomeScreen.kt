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
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material.icons.filled.Terminal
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

@Composable
fun HomeScreen(vm: MainViewModel, snackbar: SnackbarHostState, onExportLog: () -> Unit) {
    var confirmClear by remember { mutableStateOf(false) }
    var confirmExit by remember { mutableStateOf(false) }
    var editVin by remember { mutableStateOf(false) }
    var editCar by remember { mutableStateOf(false) }

    Page(
        title = if (vm.demo) "Автомобил (демо)" else "Автомобил",
        busy = vm.busy,
        snackbar = snackbar,
        onBack = null,
        actions = {
            IconButton(onClick = { vm.refreshOverview() }, enabled = vm.vehicleReady) {
                Icon(Icons.Filled.Refresh, contentDescription = "Обнови")
            }
            IconButton(onClick = { vm.open(Screen.SETTINGS) }) {
                Icon(Icons.Filled.Settings, contentDescription = "Настройки")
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
                vm.vehicleError?.let { err -> NoCarCard(vm, err, onExportLog) }
            }

            SectionTitle("Диагностика")
            val ready = vm.vehicleReady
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
                { Tile("Данни на живо", "Обороти, температура…", Icons.Filled.ShowChart, Palette.Primary, ready, it) { vm.open(Screen.LIVE) } },
            )
            SectionTitle("Още")
            TwoCells(
                { Tile("Готовност", "Монитори преди ГТП", Icons.Filled.FactCheck, Palette.Ok, ready, it) { vm.open(Screen.READINESS) } },
                { Tile("Замразени данни", "Стойностите при грешката", Icons.Filled.AcUnit, Palette.Info, ready, it) { vm.open(Screen.FREEZE) } },
            )
            TwoCells(
                { Tile("Информация", "VIN, адаптер, настройки", Icons.Filled.Info, Palette.Accent, true, it) { vm.open(Screen.INFO) } },
                { Tile("Терминал", "Команди към адаптера", Icons.Filled.Terminal, Palette.Muted, true, it) { vm.open(Screen.TERMINAL) } },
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

/** The car did not answer: why, what to try, and the VIN field right here. */
@Composable
private fun NoCarCard(vm: MainViewModel, err: String, onExportLog: () -> Unit) {
    var showAttempts by remember { mutableStateOf(false) }
    StatusCard(Tone.WARN, "Няма връзка с автомобила", err) {
        vm.connectDiagnosis?.let { Text(it.tidy(), style = MaterialTheme.typography.bodyMedium) }
        if (vm.overview.vin == null) {
            VinInlineEntry(vm, "Въведете VIN, за да се разпознае колата (марка, модел, години) и да се опита подходящата връзка:")
        }
        PrimaryButton("Опитай отново", onClick = { vm.retryVehicle() }, enabled = vm.busy == null, icon = Icons.Filled.Refresh, modifier = Modifier.fillMaxWidth())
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
    InfoCard(color = Palette.SurfaceHigh.copy(alpha = 0.75f), border = Palette.Primary.copy(alpha = 0.25f)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            GlowIcon(Icons.Filled.DirectionsCar, Palette.Accent, size = 52.dp)
            Column(Modifier.weight(1f)) {
                val title = carTitle(vm.car, vm.vehicle) ?: if (vm.vehicleReady) "Автомобил" else "Адаптерът е свързан"
                Text(title.tidy(), style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (vm.car?.title != null) vehicleTitle(vm.vehicle)?.let { Hint(it) }
                Hint(if (vm.demo) "Демо режим" else if (vm.vehicleReady) "Свързан" else "Колата още не отговаря")
            }
            if (vm.car != null) {
                IconButton(onClick = onEditCar) { Icon(Icons.Filled.Edit, contentDescription = "Поправи данните", tint = Palette.Muted) }
            }
        }

        // The two things one wants to see at once: the engine lamp and the battery.
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            o.readiness?.let { r ->
                MiniStat(
                    if (r.milOn) "Лампата на двигателя свети" else "Лампата на двигателя не свети",
                    if (r.milOn) errorsText(r.dtcCount) else "Няма запаметени грешки",
                    if (r.milOn) Palette.Bad else Palette.Ok,
                    pulse = r.milOn,
                    modifier = Modifier.weight(1f),
                )
            }
            o.voltage?.let { v ->
                val color = when {
                    v < 11.8 -> Palette.Bad
                    v < 12.2 -> Palette.Warn
                    else -> Palette.Ok
                }
                MiniStat("Акумулатор", volts(v), color, icon = Icons.Filled.BatteryChargingFull, modifier = Modifier.weight(1f))
            }
        }

        OnlineBusyNote(vm)
        VehicleRows(vm.vehicle)
        if (o.vin != null) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Hint("VIN")
                Text(
                    o.vin,
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Palette.Background.copy(alpha = 0.6f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
                vinOrigin(o, vm.modules.modules)?.let { Hint(it) }
            }
        } else if (vm.vehicleReady && vm.busy == null) {
            KeyValue("VIN", "не е намерен")
            VinInlineEntry(vm, "Колата не съобщи VIN. Въведете го, за да се разпознае — има го на стикер в рамката на вратата и в талона:")
        }
        if (vm.busy == null && o.vin != null && o.vinManual) LinkButton("Промени VIN", onClick = onEditVin)
        vm.protocol?.let { KeyValue("Протокол", it.title) }
        KeyValue("Адаптер", listOf(vm.adapterVersion, vm.linkDescription).filter { it.isNotBlank() }.joinToString(" · "))
    }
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
