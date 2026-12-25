package com.odit.obd.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import com.odit.obd.garage.CarRecord
import com.odit.obd.obd.ObdSession
import com.odit.obd.uds.FoundModule
import com.odit.obd.vin.VinFound
import com.odit.obd.vin.VinParser
import com.odit.obd.vin.VinReport

fun vinSourceText(f: VinFound, modules: List<FoundModule> = emptyList()): String {
    val module = modules.firstOrNull { it.responseHeader == f.ecu }
    val ecu = when {
        f.ecu == "?" -> "неизвестен модул"
        module != null -> "${module.title} (${f.ecu})"
        else -> "${ObdSession.ecuName(f.ecu)} (${f.ecu})"
    }
    return "$ecu · ${f.method.title}"
}

/** Where the VIN shown came from, in one line. */
fun vinOrigin(o: Overview, modules: List<FoundModule> = emptyList()): String? = when {
    o.vinManual -> "въведен ръчно"
    else -> o.vinReport.found.firstOrNull { it.vin == o.vin }?.let { vinSourceText(it, modules) }
}

/** Warning shown when modules report different VINs. */
@Composable
fun VinConflictCard(report: VinReport, modules: List<FoundModule> = emptyList()) {
    if (!report.conflict) return
    StatusCard(
        Tone.WARN,
        "Различни VIN в модулите",
        "Обикновено това значи, че модул е сменен с такъв от друга кола или не е адаптиран.",
    ) {
        for (f in report.found) {
            Column {
                Text(f.vin, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
                Hint(vinSourceText(f, modules))
            }
        }
    }
}

@Composable
fun VinDialog(initial: String, onSave: (String) -> String?, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(initial) }
    var error by remember { mutableStateOf<String?>(null) }
    val clean = text.trim().uppercase()
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Palette.Surface,
        title = { Text("VIN (номер на рамата)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Hint(
                    "Използва се само ако колата не съобщава VIN. Има го на стикер в рамката на вратата, " +
                        "под предното стъкло и в талона.",
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.uppercase().filter { c -> c.isLetterOrDigit() }.take(17); error = null },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("${clean.length}/17") },
                    shape = RoundedCornerShape(16.dp),
                    colors = fieldColors(),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
                )
                error?.let { Text(it, color = Palette.Bad, style = MaterialTheme.typography.bodySmall) }
                if (VinParser.isValidFormat(clean) && !VinParser.checkDigitOk(clean)) {
                    Text(
                        "Контролната цифра (9-ти знак) не съвпада — нормално е за повечето европейски коли.",
                        color = Palette.Muted,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val e = onSave(clean)
                if (e == null) onDismiss() else error = e
            }) { Text("Запази", color = Palette.Primary) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отказ", color = Palette.Muted) } },
    )
}

/**
 * VIN field shown right where it is needed: when the car reported no VIN, or did not answer at all.
 * The VIN identifies the car (make, model, years) and brings back what the garage knows about it. Under
 * the field are the cars of the garage: one tap instead of copying 17 characters.
 */
@Composable
fun VinInlineEntry(vm: MainViewModel, hint: String) {
    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    Text(hint.tidy(), style = MaterialTheme.typography.bodyMedium)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it.uppercase().filter { c -> c.isLetterOrDigit() }.take(17); error = null },
            singleLine = true,
            modifier = Modifier.weight(1f),
            label = { Text("VIN ${text.length}/17") },
            shape = RoundedCornerShape(16.dp),
            colors = fieldColors(),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
        )
        PrimaryButton("Търси", onClick = { error = vm.setManualVin(text) }, enabled = text.length == 17, modifier = Modifier.padding(top = 8.dp))
    }
    error?.let { Text(it, color = Palette.Bad, style = MaterialTheme.typography.bodySmall) }
    GarageChoices(vm, text) { c -> error = c.vin?.let { vm.setManualVin(it) } }
}

/** How many garage cars are shown before "Покажи всички". */
private const val CHOICES_SHOWN = 4

/** The garage cars with a VIN; what is typed in the field narrows them down (by VIN or by name). */
@Composable
private fun GarageChoices(vm: MainViewModel, typed: String, onPick: (CarRecord) -> Unit) {
    val cars = vm.vinChoices
    if (cars.isEmpty()) {
        Hint("Колата ще остане в гаража и следващия път ще може да я изберете оттук, без да пишете номера.")
        return
    }
    var all by remember { mutableStateOf(false) }
    val fitting = if (typed.isEmpty()) cars else cars.filter { typed in it.vin.orEmpty() || typed in searchName(vm, it) }
    if (fitting.isEmpty()) {
        Hint("В гаража няма кола с този номер.")
        return
    }
    Text("Коли от гаража".tidy(), style = MaterialTheme.typography.titleSmall)
    for (c in if (all) fitting else fitting.take(CHOICES_SHOWN)) {
        key(c.id) { GarageChoice(vm, c, onClick = { onPick(c) }) }
    }
    if (fitting.size > CHOICES_SHOWN) {
        LinkButton(if (all) "Покажи по-малко" else "Покажи всички (${fitting.size})", onClick = { all = !all })
    }
}

/** Name of a car the way the VIN field spells things: capitals, letters and digits only. */
private fun searchName(vm: MainViewModel, c: CarRecord): String =
    listOfNotNull(c.title, vehicleTitle(vm.identityOf(c))).joinToString(" ").uppercase().filter { it.isLetterOrDigit() }

@Composable
private fun GarageChoice(vm: MainViewModel, c: CarRecord, onClick: () -> Unit) {
    val id = vm.identityOf(c)
    val name = carTitle(c, id) ?: c.name ?: "Автомобил"
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Palette.SurfaceHigh.copy(alpha = 0.7f))
            .border(1.dp, Palette.Outline.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
            .clickable(onClickLabel = "Избери", onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(Icons.Filled.DirectionsCar, contentDescription = null, tint = Palette.Accent, modifier = Modifier.size(24.dp))
        Column(Modifier.weight(1f)) {
            Text(name.tidy(), style = MaterialTheme.typography.titleSmall)
            carModelLine(c, id)?.takeIf { it != name }?.let { Hint(it) }
            // The number stays on one line also on a small phone with large text: the letters get smaller.
            Text(
                c.vin.orEmpty(), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall, color = Palette.Muted,
                maxLines = 1, softWrap = false,
                autoSize = TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = MaterialTheme.typography.bodySmall.fontSize, stepSize = 0.5.sp),
            )
            if (vm.sameProtocol(c)) Hint("Същият протокол", color = Palette.Primary)
        }
    }
}

/** "Проверка на адаптера": button and plain-words result. */
@Composable
fun AdapterCheckCard(vm: MainViewModel) {
    InfoCard {
        CardTitle(Icons.Filled.Build, "Проверка на адаптера", Palette.Primary)
        Hint(
            "Проверява кои команди знае адаптерът и дали в режим ELM327 има истински K-line (нужен за старите коли). " +
                "Най-точна е при включено запалване. Не записва нищо в колата.",
        )
        val r = vm.adapterReport
        if (r != null) {
            for (line in r.verdict) Text(line.tidy(), style = MaterialTheme.typography.bodyMedium)
            var details by remember { mutableStateOf(false) }
            LinkButton(if (details) "Скрий подробностите" else "Подробности", onClick = { details = !details }, color = Palette.Muted)
            if (details) {
                for (i in r.items) {
                    val mark = when (i.known) {
                        true -> "✓"
                        false -> "✗ не се поддържа"
                        null -> "—"
                    }
                    Hint("${i.title} (${i.command}): ${i.answer.take(60)} · ${i.ms} мс $mark")
                }
            }
        }
        PrimaryButton(
            if (r == null) "Провери адаптера" else "Провери отново",
            onClick = { vm.runAdapterCheck() },
            enabled = vm.busy == null && vm.adapterReady,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
