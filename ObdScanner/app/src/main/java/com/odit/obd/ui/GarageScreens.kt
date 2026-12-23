package com.odit.obd.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.ConfirmationNumber
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warehouse
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DatePickerState
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.odit.obd.garage.CarRecord
import com.odit.obd.garage.DeadlineKind
import com.odit.obd.garage.DueDate
import com.odit.obd.garage.ScanRecord
import com.odit.obd.garage.ServiceLevel
import com.odit.obd.garage.daysLeftText
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private val timeFmt = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.US)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GarageScreen(vm: MainViewModel, snackbar: SnackbarHostState) {
    Page(title = "Гараж", busy = null, snackbar = snackbar, onBack = null) { padding ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding(padding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (vm.garageCars.isEmpty()) {
                item {
                    BigState(
                        Icons.Filled.Warehouse, Tone.INFO, "Гаражът е празен",
                        "Тук ще се появят колите, с които сте се свързвали: проверки, открити модули, обслужване и срокове " +
                            "за преглед, застраховки и винетка. Всичко се пази само на телефона.",
                    )
                }
            }
            items(vm.garageCars, key = { it.id }) { c ->
                val id = vm.identityOf(c)
                val connected = vm.car?.id == c.id && vm.adapterReady
                InfoCard(modifier = Modifier.clip(RoundedCornerShape(24.dp)).clickable { vm.openCar(c.id) }) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        GlowIcon(Icons.Filled.DirectionsCar, if (connected) Palette.Primary else Palette.Accent, size = 48.dp)
                        Column(Modifier.weight(1f)) {
                            Text((carTitle(c, id) ?: c.name ?: "Автомобил").tidy(), style = MaterialTheme.typography.titleMedium)
                            if (c.title != null) vehicleTitle(id)?.let { Hint(it) }
                            Text(c.vin ?: "без VIN", fontFamily = FontFamily.Monospace, color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
                            Hint(if (connected) "Свързана сега" else "Последно: " + timeFmt.format(Date(c.lastSeen)), color = if (connected) Palette.Primary else Palette.Muted)
                        }
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = Palette.Muted)
                    }
                    val due = c.deadlines.due()
                    val service = c.service.status()
                    val serviceDue = service.level == ServiceLevel.SOON || service.level == ServiceLevel.OVERDUE
                    if (due.isNotEmpty() || serviceDue) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            for (d in due) Chip("${d.kind.title}: ${daysLeftText(d.daysLeft)}", d.level.tone().color)
                            if (serviceDue) Chip("Обслужване: " + serviceLine(service).replaceFirstChar { it.lowercase() }, service.level.tone().color)
                        }
                    }
                }
            }
        }
    }
}

/** One car of the garage: who it is, its dates, service and everything done to it. */
@Composable
fun CarScreen(vm: MainViewModel, snackbar: SnackbarHostState, actions: AppActions) {
    val c = vm.openCar
    var editing by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var pick by remember { mutableStateOf<DeadlineKind?>(null) }
    val identity = c?.let { vm.identityOf(it) }
    Page(
        title = identity?.let { carTitle(c, it) } ?: "Автомобил",
        busy = null,
        snackbar = snackbar,
        onBack = { vm.back() },
        actions = {
            IconButton(onClick = { editing = !editing }, enabled = c != null) { Icon(Icons.Filled.Edit, contentDescription = "Редактирай") }
            IconButton(onClick = { confirmDelete = true }, enabled = c != null) { Icon(Icons.Filled.Delete, contentDescription = "Изтрий от гаража") }
        },
    ) { padding ->
        if (c == null || identity == null) return@Page
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (editing) {
                InfoCard {
                    val f = rememberVehicleForm(identity, c.user, c.title)
                    CardTitle(Icons.Filled.Edit, "Данни за автомобила", Palette.Accent)
                    Hint(FORM_HINT)
                    VehicleFormFields(f)
                    FormButtons("Запази", true, onSave = { vm.editGarageCar(c.id, f.title(), f.user()); editing = false }, onCancel = { editing = false })
                }
            }

            SectionTitle("Срокове")
            InfoCard(padding = 6.dp) {
                val dates = c.deadlines.all().associateBy { it.kind }
                for (kind in DeadlineKind.entries) DeadlineRow(kind, dates[kind]) { pick = kind }
            }
            if (c.deadlines.dates.isNotEmpty() && vm.reminders) Hint("Телефонът ще ви напомни 14, 7, 3 и 1 ден по-рано.", modifier = Modifier.padding(horizontal = 4.dp))

            SectionTitle("Поддръжка")
            ServiceSummaryCard(c) { vm.openService(c.id) }

            SectionTitle("Автомобил")
            InfoCard {
                KeyValue("VIN", c.vin ?: "няма")
                VehicleRows(identity)
                c.protocol?.let { p -> com.odit.obd.elm.ObdProtocol.fromCode(p)?.let { KeyValue("Протокол", it.title) } }
                if (c.modules.isNotEmpty()) KeyValue("Модули (${c.modules.size})", c.modules.joinToString { it.name ?: it.ident ?: it.header })
                KeyValue("Последно свързване", timeFmt.format(Date(c.lastSeen)))
            }

            SectionTitle("История (${c.history.size})")
            if (c.history.isEmpty()) {
                Hint("Проверките, изтриванията и обслужванията ще се записват тук.")
            } else {
                InfoCard {
                    var all by remember { mutableStateOf(false) }
                    val shown = c.history.reversed().take(if (all) Int.MAX_VALUE else 8)
                    shown.forEachIndexed { i, h ->
                        if (i > 0) CardDivider()
                        HistoryRow(h)
                    }
                    if (c.history.size > 8) LinkButton(if (all) "Покажи по-малко" else "Покажи всичко", onClick = { all = !all })
                }
            }
        }
    }

    pick?.let { kind ->
        DeadlineDialog(
            kind, c?.deadlines?.dates?.get(kind),
            onSave = { date ->
                c?.let { vm.setDeadline(it.id, kind, date) }
                pick = null
                if (date != null) actions.allowNotifications()
            },
            onDismiss = { pick = null },
        )
    }
    if (confirmDelete && c != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = Palette.Surface,
            icon = { GlowIcon(Icons.Filled.Delete, Palette.Bad) },
            title = { Text("Изтриване от гаража?") },
            text = { Text("Изтриват се запомнените данни, сроковете и историята за тази кола.") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; vm.deleteCar(c.id) }) { Text("Изтрий", color = Palette.Bad) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Отказ", color = Palette.Muted) } },
        )
    }
}

private fun DeadlineKind.icon(): ImageVector = when (this) {
    DeadlineKind.INSPECTION -> Icons.Filled.FactCheck
    DeadlineKind.INSURANCE -> Icons.Filled.Shield
    DeadlineKind.VIGNETTE -> Icons.Filled.ConfirmationNumber
    DeadlineKind.CASCO -> Icons.Filled.Security
}

@Composable
private fun DeadlineRow(kind: DeadlineKind, due: DueDate?, onClick: () -> Unit) {
    val color = due?.level?.tone()?.color ?: Palette.Muted
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable(onClick = onClick).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        GlowIcon(kind.icon(), color, size = 40.dp)
        Column(Modifier.weight(1f)) {
            Text(kind.title, style = MaterialTheme.typography.titleSmall)
            Hint(due?.let { daysLeftText(it.daysLeft).replaceFirstChar { ch -> ch.uppercase() } } ?: kind.hint, color = if (due != null && due.level != ServiceLevel.OK) color else Palette.Muted)
        }
        Text(due?.let { day(it.date) } ?: "Добави", style = MaterialTheme.typography.labelLarge, color = if (due == null) Palette.Primary else Palette.Text)
    }
}

/** The calendar works with midnight in UTC; the garage keeps noon of the same day here. */
internal fun utcDay(local: Long): Long {
    val c = Calendar.getInstance().apply { timeInMillis = local }
    return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { clear(); set(c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)) }.timeInMillis
}

internal fun localDay(utc: Long): Long {
    val c = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = utc }
    return Calendar.getInstance().apply { clear(); set(c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH), 12, 0) }.timeInMillis
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DeadlineDialog(kind: DeadlineKind, current: Long?, onSave: (Long?) -> Unit, onDismiss: () -> Unit) {
    // In Bulgarian whatever the phone's language, like the rest of the app: the week starts on Monday.
    val state = remember { DatePickerState(locale = Locale("bg", "BG"), initialSelectedDateMillis = utcDay(current ?: System.currentTimeMillis())) }
    val colors = DatePickerDefaults.colors(containerColor = Palette.Surface)
    DatePickerDialog(
        onDismissRequest = onDismiss,
        colors = colors,
        confirmButton = {
            TextButton(onClick = { state.selectedDateMillis?.let { onSave(localDay(it)) } }, enabled = state.selectedDateMillis != null) { Text("Запази", color = Palette.Primary) }
        },
        dismissButton = {
            Row {
                if (current != null) TextButton(onClick = { onSave(null) }) { Text("Премахни", color = Palette.Bad) }
                TextButton(onClick = onDismiss) { Text("Отказ", color = Palette.Muted) }
            }
        },
    ) {
        DatePicker(
            state, colors = colors, showModeToggle = false,
            title = { Text(kind.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp)) },
            headline = {
                val fmt = SimpleDateFormat("d MMMM yyyy", Locale("bg", "BG")).apply { timeZone = TimeZone.getTimeZone("UTC") }
                Text(
                    state.selectedDateMillis?.let { fmt.format(Date(it)) } ?: "Изберете дата",
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(start = 24.dp, end = 12.dp, bottom = 12.dp),
                )
            },
        )
    }
}

@Composable
private fun HistoryRow(h: ScanRecord) {
    val (icon, title) = when (h.kind) {
        ScanRecord.CHECK -> Icons.Filled.HealthAndSafety to "Пълна проверка"
        ScanRecord.OBD -> Icons.Filled.ErrorOutline to "Грешки на двигателя"
        ScanRecord.MODULES -> Icons.Filled.Memory to "Сканиране на модулите"
        ScanRecord.CLEAR -> Icons.Filled.CleaningServices to "Изтрити грешки"
        ScanRecord.SERVICE -> Icons.Filled.Build to "Обслужване"
        else -> Icons.Filled.Event to h.kind
    }
    val color: Color = when {
        h.kind == ScanRecord.SERVICE -> Palette.Accent
        h.kind == ScanRecord.CLEAR -> Palette.Info
        h.codes.isEmpty() -> Palette.Ok
        else -> Palette.Bad
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        GlowIcon(icon, color, size = 34.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            if (h.kind != ScanRecord.SERVICE) {
                Text((if (h.codes.isEmpty()) "Няма грешки" else h.codes.joinToString(", ")).tidy(), style = MaterialTheme.typography.bodyMedium)
            }
            Hint(listOfNotNull(timeFmt.format(Date(h.time)), h.note).joinToString(" · "))
        }
    }
}
