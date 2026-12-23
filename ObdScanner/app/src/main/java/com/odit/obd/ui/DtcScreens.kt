package com.odit.obd.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.TipsAndUpdates
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import com.odit.obd.obd.Dtc
import com.odit.obd.obd.DtcAdvisor
import com.odit.obd.obd.DtcKind
import com.odit.obd.obd.Severity
import com.odit.obd.obd.EcuDtc
import com.odit.obd.obd.ObdSession
import com.odit.obd.uds.FoundModule

private val listPadding = 18.dp

@Composable
fun DtcScreen(vm: MainViewModel, snackbar: SnackbarHostState, actions: AppActions) {
    val onSearch = actions.search
    var confirmClear by remember { mutableStateOf(false) }
    val d = vm.dtc
    Page(
        title = "Грешки на двигателя",
        busy = vm.busy,
        snackbar = snackbar,
        onBack = { vm.back() },
        actions = {
            IconButton(onClick = { vm.readDtcs() }, enabled = vm.busy == null) { Icon(Icons.Filled.Refresh, "Прочети отново") }
            ShareAction(vm, actions, enabled = d.loaded)
        },
    ) { padding ->
        if (d.loading && !d.loaded) {
            Box(Modifier.padding(padding)) { CenteredLoading("Четене на грешките…") }
            return@Page
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = listPadding, end = listPadding,
                top = padding.calculateTopPadding() + 6.dp, bottom = padding.calculateBottomPadding() + 28.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            vm.clearNotice?.let { n -> item(key = "notice") { ClearNoticeCard(n) } }
            d.error?.let { err -> item(key = "error") { StatusCard(Tone.BAD, "Грешка при четенето", err) } }
            if (!d.loaded && !d.loading) {
                item(key = "read") {
                    PrimaryButton("Прочети грешките", onClick = { vm.readDtcs() }, enabled = vm.busy == null, icon = Icons.Filled.Refresh, modifier = Modifier.fillMaxWidth())
                }
            }
            if (d.loaded && d.total == 0) {
                item(key = "none") {
                    BigState(
                        Icons.Filled.CheckCircle, Tone.OK, "Няма грешки",
                        "Компютърът на двигателя и скоростната кутия не съобщават за грешки. " +
                            "За ABS, въздушните възглавници и другите модули използвайте „Всички модули“.",
                    )
                }
            } else if (d.loaded) {
                item(key = "summary") { DtcSummary(d) }
            }
            dtcSection("Запаметени", "Потвърдени грешки — те палят лампата на двигателя.", d.stored, onSearch, vm)
            dtcSection("Изчакващи", "Открити веднъж. Ако се повторят, стават запаметени.", d.pending, onSearch, vm)
            dtcSection(
                "Постоянни",
                "Не се изтриват с уред — изчезват сами, след като колата провери, че проблемът е отстранен.",
                d.permanent, onSearch, vm,
            )
            if (d.loaded) {
                item(key = "clear") {
                    PrimaryButton(
                        "Изтрий грешките",
                        onClick = { confirmClear = true },
                        enabled = vm.busy == null,
                        icon = Icons.Filled.CleaningServices,
                        color = Palette.Bad,
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    )
                }
            }
        }
    }
    if (confirmClear) ClearDialog(onConfirm = { confirmClear = false; vm.clearDtcs() }, onDismiss = { confirmClear = false })
}

/** How many codes and of which kind, at a glance. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DtcSummary(d: DtcUi) {
    InfoCard(color = Palette.Bad.copy(alpha = 0.08f), border = Palette.Bad.copy(alpha = 0.3f)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            GlowIcon(Icons.Filled.ErrorOutline, Palette.Bad, size = 52.dp)
            Column {
                Text("${d.total}", style = MaterialTheme.typography.headlineMedium, color = Palette.Bad)
                Hint(if (d.total == 1) "код за грешка" else "кода за грешки")
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (d.stored.isNotEmpty()) Chip("Запаметени: ${d.stored.size}", Palette.Bad)
            if (d.pending.isNotEmpty()) Chip("Изчакващи: ${d.pending.size}", Palette.Warn)
            if (d.permanent.isNotEmpty()) Chip("Постоянни: ${d.permanent.size}", kindColor(com.odit.obd.obd.DtcKind.PERMANENT))
        }
    }
}

private fun LazyListScope.dtcSection(
    title: String,
    hint: String,
    list: List<EcuDtc>,
    onSearch: (String) -> Unit,
    vm: MainViewModel,
) {
    if (list.isEmpty()) return
    item(key = "h$title") {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            SectionTitle("$title (${list.size})")
            Hint(hint)
        }
    }
    itemsIndexed(list.sortedByDescending { DtcAdvisor.severityOf(it.dtc) }, key = { _, it -> title + it.ecu + it.dtc.code }) { i, e ->
        AppearIn(i) {
            DtcCard(e.dtc, ObdSession.ecuName(e.ecu), onSearch, vm.vehicle.shortName.ifBlank { null }, returned = e.dtc.code in vm.dtc.returned)
        }
    }
}

private fun <T> LazyListScope.itemsIndexed(list: List<T>, key: (Int, T) -> Any, content: @Composable (Int, T) -> Unit) {
    items(list.size, key = { key(it, list[it]) }) { content(it, list[it]) }
}

/** Result of the last clear ("Грешката е изтрита", what came back, why it was refused). */
@Composable
fun ClearNoticeCard(n: ClearNotice) {
    StatusCard(if (n.ok) Tone.OK else Tone.WARN, n.title, n.detail)
}

/** What to do about a code: unfolds the general guidance for its group, and searches the web. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DtcHelp(dtc: Dtc, onSearch: () -> Unit) {
    val advice = remember(dtc.code) { DtcAdvisor.adviceFor(dtc) }
    var open by remember(dtc.code) { mutableStateOf(false) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (advice != null) {
            LinkButton(
                if (open) "Скрий насоките" else "Какво да направя",
                onClick = { open = !open },
                icon = if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.TipsAndUpdates,
            )
        }
        LinkButton("Търси онлайн", onClick = onSearch, icon = Icons.Filled.Search, color = if (advice == null) Palette.Primary else Palette.Muted)
    }
    AnimatedVisibility(open && advice != null) {
        val a = advice ?: return@AnimatedVisibility
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Palette.SurfaceHigh.copy(alpha = 0.5f)).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Може ли да се кара", style = MaterialTheme.typography.labelMedium, color = severityColor(a.severity))
            Text(a.drive.tidy(), style = MaterialTheme.typography.bodyMedium)
            Text("Чести причини", style = MaterialTheme.typography.labelMedium, color = Palette.Muted)
            for (c in a.causes) Bullet(c, severityColor(a.severity))
            Text("Какво да проверите първо", style = MaterialTheme.typography.labelMedium, color = Palette.Muted)
            for (c in a.checks) Bullet(c, Palette.Primary)
            Hint("Обща насока за тази група кодове, а не диагноза на вашата кола.")
        }
    }
}

/** One trouble code: the code in its colour, what kind it is, what it means, and a web search. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DtcCard(dtc: Dtc, source: String?, onSearch: (String) -> Unit, make: String?, returned: Boolean = false) {
    val color = kindColor(dtc.kind)
    InfoCard(padding = 0.dp) {
        // The stripe is drawn, not laid out: measuring the card twice for its height cut the last row off.
        Column(
            Modifier
                .fillMaxWidth()
                .drawBehind { drawRect(color.copy(alpha = 0.85f), size = Size(5.dp.toPx(), size.height)) }
                .padding(start = 21.dp, end = 16.dp, top = 16.dp, bottom = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                dtc.displayCode.tidy(),
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp,
                color = color,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip(dtc.kind.title, color)
                if (dtc.kind != DtcKind.HISTORY) {
                    DtcAdvisor.severityOf(dtc).takeIf { it != Severity.UNKNOWN }?.let { Chip(it.title, severityColor(it)) }
                }
                source?.let { Chip(it, Palette.Muted, dot = false) }
                if (returned) Chip("Върна се веднага след изтриването", Palette.Warn)
            }
            Text(dtc.description.tidy(), style = MaterialTheme.typography.bodyLarge)
            dtc.ftbDescription?.let { Hint("Вид на повредата: $it") }
            dtc.descriptionSource?.let { Hint("Описание $it") }
            DtcHelp(dtc, onSearch = { onSearch(listOfNotNull(dtc.searchTerm, make).joinToString(" ")) })
        }
    }
}

@Composable
fun ModulesScreen(vm: MainViewModel, snackbar: SnackbarHostState, actions: AppActions) {
    val onSearch = actions.search
    var confirm by remember { mutableStateOf<List<FoundModule>?>(null) }
    val m = vm.modules
    val isCan = vm.protocol?.isCan == true
    Page(
        title = "Всички модули",
        busy = if (m.scanning) null else vm.busy,
        snackbar = snackbar,
        onBack = { vm.back() },
        actions = {
            ShareAction(vm, actions, enabled = m.modules.isNotEmpty() && !m.scanning)
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = listPadding, end = listPadding,
                top = padding.calculateTopPadding() + 6.dp, bottom = padding.calculateBottomPadding() + 28.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "scan") {
                if (!isCan) KLineScanCard(vm) else CanScanCard(vm)
            }
            vm.clearNotice?.let { n -> item(key = "notice") { ClearNoticeCard(n) } }
            m.error?.let { err -> item(key = "error") { StatusCard(Tone.BAD, "Търсенето спря", err) } }
            if (m.finished && !m.scanning) {
                item(key = "count") {
                    val withCodes = m.modules.count { it.dtcs.isNotEmpty() }
                    Text(
                        "Намерени модули: ${m.modules.size} · с грешки: $withCodes".tidy(),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
            items(m.modules, key = { it.responseHeader }) { mod ->
                AppearIn {
                    ModuleCard(
                        mod, enabled = vm.busy == null && !m.scanning, onClear = { confirm = listOf(mod) }, onSearch = onSearch,
                        make = vm.vehicle.shortName.ifBlank { null }, returned = m.returned,
                    )
                }
            }
            val unreadable = m.modules.filter { it.type == com.odit.obd.uds.DiagType.KLINE && it.readError != null && it.dtcs.isEmpty() }
            if (m.finished && !m.scanning && unreadable.isNotEmpty()) {
                item(key = "why") {
                    StatusCard(
                        Tone.INFO,
                        if (unreadable.size == 1) "Защо модулът не се чете" else "Защо ${unreadable.size} модула не се четат",
                        "Модулите са открити — отговарят на събуждането, — но говорят протокол, който адаптерът в режим " +
                            "ELM327 не поддържа: при старите VW това е KW1281, а някои отказват всичко освен протокола на " +
                            "производителя. За тях е нужен собственият режим на MUCAR (DollarFix+) или VAG кабел (VCDS). " +
                            "Това е ограничение на режима на адаптера, не на колата.",
                    ) {
                        if (vm.vehicleReady) {
                            Hint("Грешките на двигателя се четат и изтриват по OBD2:")
                            SecondaryButton(
                                "Грешки на двигателя (OBD2)",
                                onClick = { vm.open(Screen.DTC) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
            if (isCan && m.finished && !m.scanning && m.error == null && m.modules.size == 1) {
                item(key = "onlyEngine") {
                    StatusCard(
                        Tone.INFO,
                        "Отговори само един модул",
                        "Останалите модули на тази кола не отговарят на стандартните заявки по OBD букса. При някои " +
                            "марки (например Honda и Toyota) ABS, airbag и таблото са на отделна шина или говорят " +
                            "собствен протокол на марката, до който адаптерът в режим ELM327 не стига. Това не е повреда.",
                    )
                }
            }
            val withCodes = m.modules.filter { it.dtcs.isNotEmpty() }
            if (withCodes.size > 1 && !m.scanning) {
                item(key = "clearAll") {
                    PrimaryButton(
                        "Изтрий грешките във всички модули",
                        onClick = { confirm = withCodes },
                        enabled = vm.busy == null,
                        icon = Icons.Filled.CleaningServices,
                        color = Palette.Bad,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
    confirm?.let { list ->
        ClearDialog(
            title = if (list.size == 1) "Изтриване: ${list[0].title}?" else "Изтриване в ${list.size} модула?",
            onConfirm = { confirm = null; vm.clearModules(list) },
            onDismiss = { confirm = null },
        )
    }
}

/** Progress of a module scan: which address, how far, how many found, and a way to stop. */
@Composable
private fun ScanProgress(vm: MainViewModel) {
    val m = vm.modules
    val progress = if (m.total > 0) m.done.toFloat() / m.total else 0f
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            LogoMark(34.dp, spinning = true)
            Column(Modifier.weight(1f)) {
                Text("Проверка на ${m.current}".tidy(), style = MaterialTheme.typography.titleMedium, maxLines = 1)
                Hint("${m.done} от ${m.total} · намерени: ${m.modules.size}")
            }
        }
        FlowBar(progress, Modifier.fillMaxWidth())
        SecondaryButton("Спри", onClick = { vm.stopModuleScan() }, icon = Icons.Filled.Stop, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun CanScanCard(vm: MainViewModel) {
    val m = vm.modules
    InfoCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            GlowIcon(Icons.Filled.Memory, Palette.Info)
            Column(Modifier.weight(1f)) {
                Text("Търсене на модули", style = MaterialTheme.typography.titleMedium)
                Hint("Пита всеки диагностичен адрес за грешки — не са нужни модел или VIN.")
            }
        }
        if (m.scanning) {
            ScanProgress(vm)
        } else {
            val known = vm.knownModules
            if (known.isNotEmpty()) {
                PrimaryButton(
                    "Модулите от миналия път (${known.size})",
                    onClick = { vm.scanModules(full = false, knownOnly = true) },
                    enabled = vm.busy == null,
                    icon = Icons.Filled.History,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                // One green button per card: with the known modules offered, the quick scan steps back.
                if (known.isEmpty()) {
                    PrimaryButton(
                        "Бързо",
                        onClick = { vm.scanModules(full = false) },
                        enabled = vm.busy == null,
                        icon = Icons.Filled.Speed,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    SecondaryButton(
                        "Бързо",
                        onClick = { vm.scanModules(full = false) },
                        enabled = vm.busy == null,
                        icon = Icons.Filled.Speed,
                        modifier = Modifier.weight(1f),
                    )
                }
                SecondaryButton(
                    "Пълно",
                    onClick = { vm.scanModules(full = true) },
                    enabled = vm.busy == null,
                    modifier = Modifier.weight(1f),
                )
            }
            Hint("Бързото проверява известните адреси (около 15 с), пълното — всички (около 1 мин).")
        }
    }
}

/** Cars that are not on CAN (or have no OBD2 at all): the units are asked one by one on the K-line. */
@Composable
private fun KLineScanCard(vm: MainViewModel) {
    val m = vm.modules
    InfoCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            GlowIcon(Icons.Filled.Memory, Palette.Accent)
            Column(Modifier.weight(1f)) {
                Text("Директна връзка по K-line".tidy(), style = MaterialTheme.typography.titleMedium)
                Chip("експериментално", Palette.Accent, dot = false)
            }
        }
        Hint(
            (vm.protocol?.let { "Тази кола използва ${it.title}, а не CAN. " } ?: "Колата не отговори на стандартен OBD2. ") +
                "Компютрите ѝ се търсят един по един по стария K-line протокол. Четат се и се изтриват грешки. " +
                "Кодовете са с номерацията на производителя, затова често са без описание. Отнема около 1–2 минути.",
        )
        if (vm.isVagGroup) {
            StatusCard(
                Tone.INFO,
                "При VW, Audi, Škoda и SEAT от това време",
                "Повечето модули (ABS, въздушни възглавници, климатик, радио, ключалки) говорят стария протокол KW1281, " +
                    "който адаптерът в режим ELM327 не поддържа. Те се четат само със собствения режим на MUCAR " +
                    "(DollarFix+). Двигателят се чете по стандартния OBD2 („Грешки на двигателя“), а таблото — оттук, " +
                    "ако е по KWP2000.",
            )
        }
        if (m.scanning) {
            ScanProgress(vm)
        } else {
            PrimaryButton(
                "Търси модули по K-line",
                onClick = { vm.scanKLine() },
                enabled = vm.busy == null,
                icon = Icons.Filled.Search,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun ModuleCard(
    m: FoundModule,
    enabled: Boolean,
    onClear: () -> Unit,
    onSearch: (String) -> Unit,
    make: String?,
    returned: Set<String> = emptySet(),
) {
    val tone = when {
        m.dtcs.isNotEmpty() -> Tone.BAD
        m.readError != null -> Tone.WARN
        else -> Tone.OK
    }
    InfoCard(border = if (tone == Tone.BAD) Palette.Bad.copy(alpha = 0.35f) else Palette.Outline.copy(alpha = 0.7f)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GlowIcon(Icons.Filled.Memory, tone.color, size = 40.dp)
            Column(Modifier.weight(1f)) {
                Text(m.title.tidy(), style = MaterialTheme.typography.titleMedium)
                val sub = listOfNotNull(m.addressLabel, m.identification?.takeIf { m.catalogName != null }).joinToString(" · ")
                Hint(sub)
            }
            when {
                m.dtcs.isNotEmpty() -> Chip(errorsText(m.dtcs.size), Palette.Bad)
                m.readError != null -> Chip("?", Palette.Warn, dot = false)
                else -> Chip("OK", Palette.Ok)
            }
        }
        m.readError?.let { Text(it.tidy(), color = Palette.Warn, style = MaterialTheme.typography.bodyMedium) }
        for (dtc in m.dtcs) {
            HorizontalDivider(color = Palette.Outline.copy(alpha = 0.6f))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.width(4.dp).height(18.dp).clip(CircleShape).background(kindColor(dtc.kind)))
                Text(dtc.displayCode.tidy(), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = kindColor(dtc.kind))
                Chip(dtc.kind.title, kindColor(dtc.kind))
            }
            if ("${m.tx}:${dtc.displayCode}" in returned) Chip("Върна се веднага след изтриването", Palette.Warn)
            Text(dtc.description.tidy(), style = MaterialTheme.typography.bodyMedium)
            dtc.ftbDescription?.let { Hint("Вид на повредата: $it") }
            dtc.descriptionSource?.let { Hint("Описание $it") }
            DtcHelp(dtc, onSearch = { onSearch(listOfNotNull(dtc.searchTerm, make).joinToString(" ")) })
        }
        if (m.dtcs.isNotEmpty()) {
            SecondaryButton(
                "Изтрий грешките в този модул",
                onClick = onClear,
                enabled = enabled,
                icon = Icons.Filled.CleaningServices,
                color = Palette.Bad,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
