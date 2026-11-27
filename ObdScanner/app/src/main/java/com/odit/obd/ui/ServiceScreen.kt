package com.odit.obd.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.odit.obd.garage.CarRecord
import com.odit.obd.garage.OdoSource
import com.odit.obd.garage.ResetGuide
import com.odit.obd.garage.ServiceLevel
import com.odit.obd.garage.ServicePlan
import com.odit.obd.garage.ServiceStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val NBSP = ' '
private val dayFmt = SimpleDateFormat("dd.MM.yyyy", Locale.US).apply { isLenient = false }

/** "12 345 км" with the Bulgarian thousands space, kept on one line. */
fun km(n: Int): String = String.format(Locale("bg"), "%,d", n).replace(' ', NBSP).replace(' ', NBSP) + NBSP + "км"

fun days(n: Int): String = if (n == 1) "1${NBSP}ден" else "$n${NBSP}дни"

fun months(n: Int): String = if (n == 1) "1${NBSP}месец" else "$n${NBSP}месеца"

fun day(t: Long): String = dayFmt.format(Date(t))

private fun parseDay(s: String): Long? = runCatching { dayFmt.parse(s.trim())?.time }.getOrNull()

private fun digits(s: String, max: Int = 7) = s.filter { it.isDigit() }.take(max)

fun ServiceLevel.tone(): Tone = when (this) {
    ServiceLevel.NOT_SET -> Tone.NEUTRAL
    ServiceLevel.OK -> Tone.OK
    ServiceLevel.SOON -> Tone.WARN
    ServiceLevel.OVERDUE -> Tone.BAD
}

/** One line: "след 1 200 км или 18 дни", "просрочено с 5 дни". */
fun serviceLine(st: ServiceStatus): String {
    if (st.level == ServiceLevel.NOT_SET) return "Не е настроено"
    val parts = mutableListOf<String>()
    if (st.level == ServiceLevel.OVERDUE) {
        st.kmLeft?.takeIf { it <= 0 }?.let { parts += if (it == 0) "днес" else "с " + km(-it) }
        st.daysLeft?.takeIf { it <= 0 }?.let { parts += if (it == 0) "днес" else "с " + days(-it) }
        return if (parts == listOf("днес") || parts.distinct() == listOf("днес")) "Обслужване днес" else "Просрочено " + parts.distinct().joinToString(" и ")
    }
    st.kmLeft?.let { parts += km(it) }
    st.daysLeft?.let { parts += days(it) }
    return if (parts.isEmpty()) "Въведете пробега" else "След " + parts.joinToString(" или ")
}

/** How much of the interval is gone (by km or by time, whichever is further). */
private fun used(p: ServicePlan, now: Long = System.currentTimeMillis()): Float? {
    val byKm = p.nextKm?.let { n -> p.odoKm?.let { o -> val start = n - p.intervalKm; (o - start).toFloat() / p.intervalKm } }
    val byTime = p.nextDate?.let { n ->
        val start = ServicePlan.addMonths(n, -p.intervalMonths)
        (now - start).toFloat() / (n - start).coerceAtLeast(1)
    }
    return listOfNotNull(byKm, byTime).maxOrNull()?.coerceIn(0f, 1f)
}

/** The card on the car screen: tap to open the service screen. */
@Composable
fun ServiceSummaryCard(c: CarRecord?, onClick: () -> Unit) {
    val st = (c?.service ?: ServicePlan()).status()
    val tone = st.level.tone()
    InfoCard(
        modifier = Modifier.clip(RoundedCornerShape(24.dp)).clickable(onClick = onClick),
        color = if (st.level == ServiceLevel.SOON || st.level == ServiceLevel.OVERDUE) tone.color.copy(alpha = 0.10f) else Palette.Surface,
        border = if (st.level == ServiceLevel.SOON || st.level == ServiceLevel.OVERDUE) tone.color.copy(alpha = 0.35f) else Palette.Outline.copy(alpha = 0.7f),
        padding = 16.dp,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            GlowIcon(Icons.Filled.Build, if (st.level == ServiceLevel.NOT_SET) Palette.Accent else tone.color, size = 46.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Обслужване", style = MaterialTheme.typography.titleMedium)
                Text(
                    (if (st.level == ServiceLevel.NOT_SET) "Напомняне и нулиране на таблото" else serviceLine(st)).tidy(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (st.level == ServiceLevel.NOT_SET) Palette.Muted else tone.color,
                )
            }
        }
    }
}

@Composable
fun ServiceScreen(vm: MainViewModel, snackbar: SnackbarHostState, onOpenUrl: (String) -> Unit) {
    val c = vm.serviceCar
    var editing by remember { mutableStateOf<Editor?>(null) }
    val identity = c?.let { vm.identityOf(it) }
    val best = remember(identity) { ResetGuide.best(identity?.make?.value, identity?.model?.value, identity?.year?.value) }
    var guideId by remember { mutableStateOf<String?>(null) }
    val guide = ResetGuide.byId(guideId) ?: best

    Page(title = "Обслужване", busy = null, snackbar = snackbar, onBack = { vm.back() }) { padding ->
        if (c == null) {
            Column(Modifier.padding(padding).padding(18.dp)) {
                BigState(Icons.Filled.Build, Tone.INFO, "Няма избран автомобил", "Свържете се с колата или я изберете от гаража.")
            }
            return@Page
        }
        val p = c.service
        val st = p.status()
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            identity?.let { vehicleTitle(it) }?.let { Hint(it, color = Palette.Muted) }

            // ---- status
            AppearIn(0) {
                if (st.level == ServiceLevel.NOT_SET) {
                    StatusCard(
                        Tone.INFO, "Напомнянето не е настроено",
                        "Въведете кога е било последното обслужване и през колко километра и месеца се прави — " +
                            "приложението ще ви предупреди навреме. Ако таблото вече показва съобщение, въведете него.",
                        icon = Icons.Filled.Build,
                    ) {
                        if (editing != Editor.PLAN) {
                            PrimaryButton("Настрой", onClick = { editing = Editor.PLAN }, icon = Icons.Filled.Tune, modifier = Modifier.fillMaxWidth())
                        }
                    }
                } else {
                    val tone = st.level.tone()
                    StatusCard(
                        tone,
                        serviceLine(st),
                        listOfNotNull(
                            p.nextKm?.let { "При " + km(it) },
                            p.nextDate?.let { "до " + day(it) },
                        ).joinToString(" или ").replaceFirstChar { it.uppercase() } + " — каквото дойде първо." +
                            if (st.kmLeft == null && p.nextKm != null) " Въведете пробега, за да се смятат и километрите." else "",
                        icon = if (st.level == ServiceLevel.OK) Icons.Filled.CheckCircle else Icons.Filled.Build,
                    ) {
                        used(p)?.let { FlowBar(it, Modifier.fillMaxWidth(), color = tone.color) }
                        if (p.dueKm != null || p.dueDate != null) {
                            Hint("Следва съобщението на таблото.")
                        }
                    }
                }
            }

            // ---- odometer
            AppearIn(1) {
                InfoCard {
                    CardTitle(Icons.Filled.Speed, "Километраж", Palette.Info)
                    if (p.odoKm != null) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(km(p.odoKm), style = MaterialTheme.typography.headlineSmall)
                            when (p.odoSource) {
                                OdoSource.CAR -> Chip("от колата", Palette.Ok)
                                OdoSource.ESTIMATE -> Chip("изчислен", Palette.Info)
                                else -> Chip("въведен", Palette.Muted)
                            }
                        }
                        p.odoDate?.let { Hint("Към " + day(it)) }
                    }
                    Hint(
                        when {
                            vm.serviceCarConnected && vm.carHasOdometer -> "Колата съобщава километража си по OBD — обновява се при всяко свързване."
                            p.odoSource == OdoSource.ESTIMATE ->
                                "Въведеният пробег плюс изминатото според компютъра на двигателя. Сверявайте го понякога с таблото."
                            vm.serviceCarConnected && vm.distanceCounter != null ->
                                "Колата не съобщава километража, но брои изминатото — въведете пробега от таблото веднъж и " +
                                    "приложението ще го движи само при всяко свързване."
                            p.odoKm == null -> "Въведете пробега от таблото."
                            else -> "Тази кола не съобщава километраж по OBD — обновявайте го от таблото."
                        },
                    )
                    if (editing == Editor.ODO) {
                        NumberForm(
                            text = "Километрите от таблото в момента.",
                            label = "Километри",
                            initial = p.odoKm,
                            onSave = { it?.let { k -> vm.setOdometer(k) }; editing = null },
                            onCancel = { editing = null },
                        )
                    } else {
                        SecondaryButton(
                            if (p.odoKm == null) "Въведи пробега" else "Обнови пробега",
                            onClick = { editing = Editor.ODO },
                            icon = Icons.Filled.Speed,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            // ---- what the cluster says
            AppearIn(2) {
                InfoCard {
                    CardTitle(Icons.Filled.Dashboard, "Съобщение на таблото", Palette.Accent)
                    Hint(
                        "Ако таблото показва „SERVICE DUE IN 30 DAYS“, „Обслужване след 1500 км“ или подобно, въведете го — " +
                            "напомнянето ще следва таблото. Стандартният OBD не дава достъп до брояча в таблото.",
                    )
                    if (editing == Editor.CLUSTER) {
                        ClusterForm(p.odoKm != null, onSave = { d, k -> vm.setFromCluster(d, k); editing = null }, onCancel = { editing = null })
                    } else {
                        SecondaryButton("Въведи от таблото", onClick = { editing = Editor.CLUSTER }, icon = Icons.Filled.Dashboard, modifier = Modifier.fillMaxWidth())
                    }
                    if (p.dueKm != null || p.dueDate != null) {
                        LinkButton("Махни съобщението на таблото", onClick = { vm.clearClusterValues() }, color = Palette.Muted)
                    }
                }
            }

            // ---- interval
            AppearIn(3) {
                InfoCard {
                    CardTitle(Icons.Filled.Event, "Интервал", Palette.Primary)
                    KeyValue("На всеки", km(p.intervalKm) + " или " + months(p.intervalMonths))
                    KeyValue(
                        "Последно",
                        when {
                            p.lastKm != null && p.lastDate != null -> km(p.lastKm) + ", " + day(p.lastDate)
                            p.lastKm != null -> km(p.lastKm)
                            p.lastDate != null -> day(p.lastDate)
                            else -> "не е въведено"
                        },
                    )
                    if (editing == Editor.PLAN) {
                        PlanForm(p, guide, onSave = { a, b, d, e -> vm.saveServiceSettings(a, b, d, e); editing = null }, onCancel = { editing = null })
                    } else {
                        SecondaryButton("Настрой", onClick = { editing = Editor.PLAN }, icon = Icons.Filled.Tune, modifier = Modifier.fillMaxWidth())
                    }
                }
            }

            if (editing == Editor.DONE) {
                InfoCard {
                    CardTitle(Icons.Filled.CheckCircle, "Обслужването е направено", Palette.Primary)
                    NumberForm(
                        text = "Пробег при обслужването (може да остане празно). Новото напомняне се смята от днес.",
                        label = "Километри",
                        initial = p.odoKm,
                        allowEmpty = true,
                        confirm = "Запомни",
                        onSave = { vm.serviceDone(it); editing = null },
                        onCancel = { editing = null },
                    )
                }
            } else {
                PrimaryButton(
                    "Обслужването е направено",
                    onClick = { editing = Editor.DONE },
                    icon = Icons.Filled.CheckCircle,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            // ---- reset the cluster
            SectionTitle("Нулиране на таблото")
            AppearIn(4) { GuideCard(guide, onOpenUrl) }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (g in ResetGuide.all) {
                    Pill(g.title.substringBefore(" (").substringBefore(" —").tidy(), g.id == guide.id) { guideId = g.id }
                }
            }
            Hint(
                "Защо не с бутон от приложението: нулирането по OBD става с команда към таблото, която всяка марка " +
                    "пази в своята сервизна програма. Тя не е публична, а грешна команда може да повреди таблото, " +
                    "затова Odit не изпраща такава.",
                modifier = Modifier.padding(top = 4.dp, bottom = 16.dp),
            )
        }
    }
}

private enum class Editor { ODO, CLUSTER, PLAN, DONE }

/** Cancel and save under a form. */
@Composable
private fun FormButtons(confirm: String, enabled: Boolean, onSave: () -> Unit, onCancel: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        SecondaryButton("Отказ", onClick = onCancel, modifier = Modifier.weight(1f), color = Palette.Muted)
        PrimaryButton(confirm, onClick = onSave, enabled = enabled, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun GuideCard(g: ResetGuide, onOpenUrl: (String) -> Unit) {
    InfoCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(g.title.tidy(), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            if (g.sure) Chip("по книжката", Palette.Ok) else Chip("проверете", Palette.Warn)
        }
        g.steps.forEachIndexed { i, step ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                Surface(shape = CircleShape, color = Palette.Primary.copy(alpha = 0.16f), modifier = Modifier.size(26.dp)) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Text("${i + 1}", style = MaterialTheme.typography.labelMedium, color = Palette.Primary, fontWeight = FontWeight.Bold)
                    }
                }
                Text(step.tidy(), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            }
        }
        g.note?.let { Hint(it) }
        if (g.sources.isNotEmpty()) {
            Text("Източници", style = MaterialTheme.typography.labelMedium, color = Palette.Muted)
            for (url in g.sources) {
                LinkButton(
                    url.substringAfter("://").substringBefore("/").removePrefix("www."),
                    onClick = { onOpenUrl(url) },
                    icon = Icons.AutoMirrored.Filled.OpenInNew,
                    color = Palette.Info,
                )
            }
        }
    }
}

@Composable
private fun NumberForm(
    text: String,
    label: String,
    initial: Int?,
    allowEmpty: Boolean = false,
    confirm: String = "Запази",
    onSave: (Int?) -> Unit,
    onCancel: () -> Unit,
) {
    var value by remember { mutableStateOf(initial?.toString().orEmpty()) }
    val n = value.toIntOrNull()
    Hint(text)
    OutlinedTextField(
        value, { value = digits(it) }, label = { Text(label) }, singleLine = true, suffix = { Text("км") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), colors = fieldColors(), modifier = Modifier.fillMaxWidth(),
    )
    FormButtons(confirm, n != null || (allowEmpty && value.isEmpty()), onSave = { onSave(n) }, onCancel = onCancel)
}

@Composable
private fun ClusterForm(hasOdometer: Boolean, onSave: (Int?, Int?) -> Unit, onCancel: () -> Unit) {
    var d by remember { mutableStateOf("") }
    var k by remember { mutableStateOf("") }
    val dn = d.toIntOrNull()
    val kn = k.toIntOrNull()
    Hint("Например при „SERVICE DUE IN 30 DAYS“ въведете 30 в полето за дните. Попълнете едното или двете.")
    OutlinedTextField(
        d, { d = digits(it, 4) }, label = { Text("Оставащи дни") }, singleLine = true, suffix = { Text("дни") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), colors = fieldColors(), modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        k, { k = digits(it, 6) }, label = { Text("Оставащи километри") }, singleLine = true, suffix = { Text("км") },
        enabled = hasOdometer,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), colors = fieldColors(), modifier = Modifier.fillMaxWidth(),
    )
    if (!hasOdometer) Hint("За километрите първо въведете пробега на колата.")
    FormButtons("Запази", dn != null || (hasOdometer && kn != null), onSave = { onSave(dn, if (hasOdometer) kn else null) }, onCancel = onCancel)
}

@Composable
private fun PlanForm(p: ServicePlan, guide: ResetGuide, onSave: (Int, Int, Int?, Long?) -> Unit, onCancel: () -> Unit) {
    val fresh = p.lastKm == null && p.lastDate == null
    var ikm by remember { mutableStateOf((if (fresh) guide.intervalKm else p.intervalKm).toString()) }
    var imo by remember { mutableStateOf((if (fresh) guide.intervalMonths else p.intervalMonths).toString()) }
    var lkm by remember { mutableStateOf(p.lastKm?.toString().orEmpty()) }
    var ldate by remember { mutableStateOf(p.lastDate?.let { day(it) }.orEmpty()) }
    val ikmN = ikm.toIntOrNull()?.takeIf { it in 1_000..100_000 }
    val imoN = imo.toIntOrNull()?.takeIf { it in 1..48 }
    val dateN = parseDay(ldate)
    val dateOk = ldate.isBlank() || dateN != null
    Hint("Точният интервал е в сервизната книжка (зависи от двигателя и маслото).")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (v in listOf(10_000, 15_000, 20_000, 30_000)) {
            Pill("${v / 1000}${NBSP}хил.${NBSP}км", ikm == v.toString()) { ikm = v.toString() }
        }
    }
    OutlinedTextField(
        ikm, { ikm = digits(it, 6) }, label = { Text("На всеки") }, singleLine = true, suffix = { Text("км") },
        isError = ikmN == null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), colors = fieldColors(), modifier = Modifier.fillMaxWidth(),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (v in listOf(12, 24)) Pill(months(v), imo == v.toString()) { imo = v.toString() }
    }
    OutlinedTextField(
        imo, { imo = digits(it, 2) }, label = { Text("Или на всеки") }, singleLine = true, suffix = { Text("месеца") },
        isError = imoN == null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), colors = fieldColors(), modifier = Modifier.fillMaxWidth(),
    )
    Text("Последно обслужване", style = MaterialTheme.typography.labelMedium, color = Palette.Muted)
    OutlinedTextField(
        lkm, { lkm = digits(it) }, label = { Text("Пробег") }, singleLine = true, suffix = { Text("км") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), colors = fieldColors(), modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        ldate, { ldate = it.filter { ch -> ch.isDigit() || ch == '.' }.take(10) }, label = { Text("Дата (дд.мм.гггг)") }, singleLine = true,
        isError = !dateOk,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), colors = fieldColors(), modifier = Modifier.fillMaxWidth(),
    )
    LinkButton("Днес", onClick = { ldate = day(System.currentTimeMillis()) })
    FormButtons(
        "Запази",
        ikmN != null && imoN != null && dateOk,
        onSave = { if (ikmN != null && imoN != null) onSave(ikmN, imoN, lkm.toIntOrNull(), dateN) },
        onCancel = onCancel,
    )
}

/** A small choice pill. */
@Composable
private fun Pill(text: String, on: Boolean, onClick: () -> Unit) {
    Surface(
        shape = CircleShape,
        color = if (on) Palette.Primary.copy(alpha = 0.18f) else Palette.SurfaceHigh.copy(alpha = 0.6f),
        border = androidx.compose.foundation.BorderStroke(1.dp, if (on) Palette.Primary.copy(alpha = 0.5f) else Palette.Outline),
        modifier = Modifier.clip(CircleShape).clickable(onClick = onClick),
    ) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            style = MaterialTheme.typography.labelMedium,
            color = if (on) Palette.Primary else Palette.Text,
            maxLines = 1,
        )
    }
}
