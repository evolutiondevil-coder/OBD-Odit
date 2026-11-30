package com.odit.obd.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Warehouse
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.odit.obd.garage.CarRecord
import com.odit.obd.garage.ScanRecord
import com.odit.obd.vehicle.Confidence
import com.odit.obd.vehicle.Field
import com.odit.obd.vehicle.UserVehicle
import com.odit.obd.vehicle.VehicleIdentity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** "Golf V (вероятно)", "2008", "1.4 TSI (ръчно)". */
fun fieldText(f: Field<*>): String = when (f.confidence) {
    Confidence.CERTAIN -> f.value.toString()
    Confidence.PROBABLE -> "${f.value} (вероятно)"
    Confidence.ONLINE -> "${f.value} (онлайн, вероятно)"
    Confidence.USER -> "${f.value} (ръчно)"
}

/** Title for the vehicle card: only values that are not guesses (guesses are in the rows, marked). */
fun vehicleTitle(v: VehicleIdentity): String? =
    listOfNotNull(v.make?.takeIf { !it.probable }?.value, v.model?.takeIf { !it.probable }?.value)
        .joinToString(" ").ifBlank { null }

@Composable
fun VehicleRows(v: VehicleIdentity, showSources: Boolean = false) {
    if (v.make != null) KeyValue("Марка", fieldText(v.make)) else if (v.maker != null) KeyValue("Производител", v.maker)
    if (v.make == null && v.country != null) KeyValue("Държава", "${v.country} (по VIN)")
    v.model?.let {
        KeyValue("Модел", fieldText(it))
        if (showSources) KeyValue("", it.source)
    }
    when {
        v.year != null -> KeyValue("Година", fieldText(v.year))
        v.modelYears != null -> KeyValue("Година", "между ${v.modelYears} (по модела)")
        v.vin != null && v.make != null -> KeyValue("Година", "не се вижда от VIN")
    }
    if (showSources && v.yearNote != null) KeyValue("", v.yearNote)
    v.engine?.let { KeyValue("Двигател", fieldText(it)) }
    if (v.make != null && v.country != null) KeyValue("Произход", v.country)
}

/** What the user typed about a car: a name of their own and corrections to make, model, year and engine. */
class VehicleFormState(private val v: VehicleIdentity, user: UserVehicle, title: String?) {
    var title by mutableStateOf(title.orEmpty())
    var make by mutableStateOf(user.make ?: v.make?.value.orEmpty())
    var model by mutableStateOf(user.model ?: v.model?.value.orEmpty())
    var year by mutableStateOf((user.year ?: v.year?.value)?.toString().orEmpty())
    var engine by mutableStateOf(user.engine ?: v.engine?.value.orEmpty())

    /** Only values that differ from the automatic ones become corrections; an empty field clears one. */
    fun user(): UserVehicle {
        fun pick(text: String, auto: String?) = text.trim().takeIf { it.isNotEmpty() && it != auto }
        return UserVehicle(
            make = pick(make, v.make?.takeIf { it.confidence != Confidence.USER }?.value),
            model = pick(model, v.model?.takeIf { it.confidence != Confidence.USER }?.value),
            year = pick(year, v.year?.takeIf { it.confidence != Confidence.USER }?.value?.toString())?.toIntOrNull()
                ?.takeIf { it in 1950..2100 },
            engine = pick(engine, v.engine?.takeIf { it.confidence != Confidence.USER }?.value),
        )
    }

    fun title(): String? = title.trim().ifBlank { null }
}

@Composable
fun rememberVehicleForm(v: VehicleIdentity, user: UserVehicle, title: String?) =
    remember(v, user, title) { VehicleFormState(v, user, title) }

@Composable
fun VehicleFormFields(f: VehicleFormState) {
    OutlinedTextField(
        f.title, { f.title = it.take(40) }, label = { Text("Заглавие (по желание)") }, placeholder = { Text("напр. Колата на татко") },
        singleLine = true, colors = fieldColors(), modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(f.make, { f.make = it }, label = { Text("Марка") }, singleLine = true, colors = fieldColors(), modifier = Modifier.fillMaxWidth())
    OutlinedTextField(f.model, { f.model = it }, label = { Text("Модел") }, singleLine = true, colors = fieldColors(), modifier = Modifier.fillMaxWidth())
    OutlinedTextField(
        f.year, { f.year = it.filter { c -> c.isDigit() }.take(4) }, label = { Text("Година") }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), colors = fieldColors(), modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(f.engine, { f.engine = it }, label = { Text("Двигател (напр. 1.9 TDI)") }, singleLine = true, colors = fieldColors(), modifier = Modifier.fillMaxWidth())
}

private const val FORM_HINT = "Заглавието се показва вместо марката и модела. Останалите полета поправят разчетеното " +
    "от VIN и от интернет и имат предимство пред него. Празно поле връща автоматичната стойност."

@Composable
fun EditVehicleDialog(v: VehicleIdentity, user: UserVehicle, title: String?, onSave: (String?, UserVehicle) -> Unit, onDismiss: () -> Unit) {
    val f = rememberVehicleForm(v, user, title)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Palette.Surface,
        icon = { GlowIcon(Icons.Filled.Edit, Palette.Accent) },
        title = { Text("Данни за автомобила") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Hint(FORM_HINT)
                VehicleFormFields(f)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(f.title(), f.user())
                onDismiss()
            }) { Text("Запази", color = Palette.Primary) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отказ", color = Palette.Muted) } },
    )
}

/** The car's name: the user's own title, else make and model. */
fun carTitle(c: CarRecord?, v: VehicleIdentity): String? = c?.title ?: vehicleTitle(v)

private val dateFmt = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.US)

private fun historyText(h: ScanRecord): String {
    val what = when (h.kind) {
        ScanRecord.OBD -> "Грешки на двигателя"
        ScanRecord.MODULES -> "Сканиране на модулите"
        ScanRecord.CLEAR -> "Изтриване"
        ScanRecord.SERVICE -> return "${dateFmt.format(Date(h.time))} · Обслужване${h.note?.let { " ($it)" }.orEmpty()}"
        else -> h.kind
    }
    val codes = if (h.codes.isEmpty()) "няма грешки" else h.codes.joinToString(", ")
    return "${dateFmt.format(Date(h.time))} · $what${h.note?.let { " ($it)" }.orEmpty()}: $codes"
}

@Composable
fun GarageScreen(vm: MainViewModel, snackbar: SnackbarHostState) {
    var expanded by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf<CarRecord?>(null) }
    var editing by remember { mutableStateOf<String?>(null) }
    Page(title = "Гараж", busy = null, snackbar = snackbar, onBack = { vm.closeGarage() }) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 18.dp, end = 18.dp,
                top = padding.calculateTopPadding() + 6.dp, bottom = padding.calculateBottomPadding() + 28.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (vm.garageCars.isEmpty()) {
                item {
                    BigState(
                        Icons.Filled.Warehouse, Tone.INFO, "Гаражът е празен",
                        "Тук ще се появят колите, с които сте се свързвали: марка, модел, открити модули и история " +
                            "на сканиранията. Всичко се пази само на телефона.",
                    )
                }
            }
            items(vm.garageCars, key = { it.id }) { c ->
                val id = vm.identityOf(c)
                InfoCard(modifier = Modifier.clip(RoundedCornerShape(24.dp)).clickable { expanded = if (expanded == c.id) null else c.id }) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        GlowIcon(Icons.Filled.DirectionsCar, Palette.Accent)
                        Column(Modifier.weight(1f)) {
                            Text((carTitle(c, id) ?: c.name ?: "Автомобил").tidy(), style = MaterialTheme.typography.titleMedium)
                            if (c.title != null) vehicleTitle(id)?.let { Hint(it) }
                            Text(
                                c.vin ?: "без VIN",
                                fontFamily = FontFamily.Monospace,
                                color = Palette.Muted,
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Hint("Последно: " + dateFmt.format(Date(c.lastSeen)))
                        }
                        Icon(
                            if (expanded == c.id) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                            contentDescription = null,
                            tint = Palette.Muted,
                        )
                    }
                    if (expanded == c.id && editing == c.id) {
                        val f = rememberVehicleForm(id, c.user, c.title)
                        Hint(FORM_HINT)
                        VehicleFormFields(f)
                        FormButtons(
                            "Запази", true,
                            onSave = { vm.editGarageCar(c.id, f.title(), f.user()); editing = null },
                            onCancel = { editing = null },
                        )
                    } else if (expanded == c.id) {
                        VehicleRows(id)
                        c.protocol?.let { p -> com.odit.obd.elm.ObdProtocol.fromCode(p)?.let { KeyValue("Протокол", it.title) } }
                        if (c.modules.isNotEmpty()) {
                            KeyValue("Модули", c.modules.joinToString { it.name ?: it.ident ?: it.header })
                        }
                        KeyValue("Обслужване", serviceLine(c.service.status()))
                        LinkButton("Обслужване и напомняне", onClick = { vm.openService(c.id) }, icon = Icons.Filled.Build)
                        SectionTitle("История (${c.history.size})")
                        for (h in c.history.reversed().take(20)) {
                            Hint(historyText(h), color = Palette.Text)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            LinkButton("Редактирай", onClick = { editing = c.id }, icon = Icons.Filled.Edit)
                            LinkButton("Изтрий от гаража", onClick = { confirmDelete = c }, color = Palette.Bad, icon = Icons.Filled.Delete)
                        }
                    }
                }
            }
        }
    }
    confirmDelete?.let { c ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            containerColor = Palette.Surface,
            icon = { GlowIcon(Icons.Filled.Delete, Palette.Bad) },
            title = { Text("Изтриване от гаража?") },
            text = { Text("Изтриват се запомнените данни и историята за тази кола.") },
            confirmButton = { TextButton(onClick = { vm.deleteCar(c.id); confirmDelete = null }) { Text("Изтрий", color = Palette.Bad) } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Отказ", color = Palette.Muted) } },
        )
    }
}
