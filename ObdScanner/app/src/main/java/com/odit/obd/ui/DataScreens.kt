package com.odit.obd.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SettingsInputComponent
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Description
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun LiveScreen(vm: MainViewModel, snackbar: SnackbarHostState) {
    val l = vm.live
    Page(title = "Данни на живо", busy = vm.busy, snackbar = snackbar, onBack = { vm.open(Screen.HOME) }) { padding ->
        if (l.loading) {
            Box(Modifier.padding(padding)) { CenteredLoading("Проверка кои параметри поддържа колата…") }
            return@Page
        }
        val pinned = l.pinned.mapNotNull { pid -> l.supported.firstOrNull { it.pid == pid } }
        val others = l.supported.filter { it.pid !in l.pinned }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 18.dp, end = 18.dp,
                top = padding.calculateTopPadding() + 6.dp, bottom = padding.calculateBottomPadding() + 28.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            l.error?.let { err -> item(key = "error") { StatusCard(Tone.BAD, "Грешка при четенето", err) } }
            if (pinned.isNotEmpty()) {
                item(key = "live") {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        PulseDot(Palette.Primary, 7.dp)
                        Hint("Обновява се непрекъснато")
                    }
                }
            }
            items(pinned.chunked(2), key = { row -> row.joinToString { it.pid.toString() } }) { row ->
                TwoCells(
                    { m -> LiveTile(row[0].name, row[0].unit, l.values[row[0].pid], m) { vm.togglePin(row[0].pid) } },
                    { m -> if (row.size > 1) LiveTile(row[1].name, row[1].unit, l.values[row[1].pid], m) { vm.togglePin(row[1].pid) } else Spacer(m) },
                )
            }
            if (others.isNotEmpty()) {
                item(key = "othersTitle") {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        SectionTitle("Други параметри")
                        Hint("Добавете с +. Колкото по-малко са показаните, толкова по-бързо се обновяват.")
                    }
                }
                items(others, key = { "o" + it.pid }) { def ->
                    InfoCard(modifier = Modifier.clip(RoundedCornerShape(24.dp)).clickable { vm.togglePin(def.pid) }, padding = 14.dp) {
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

/** One live value: the number large, the unit small, changing smoothly. */
@Composable
private fun LiveTile(name: String, unit: String, value: String?, modifier: Modifier, onRemove: () -> Unit) {
    InfoCard(modifier = modifier, padding = 16.dp) {
        Row(verticalAlignment = Alignment.Top) {
            Hint(name, modifier = Modifier.weight(1f))
            Icon(
                Icons.Filled.Close, contentDescription = "Премахни",
                tint = Palette.Muted,
                modifier = Modifier.size(18.dp).clip(CircleShape).clickable(onClick = onRemove),
            )
        }
        // Bulgarian decimal comma: "3,50".
        val number = value?.removeSuffix(unit)?.trim()?.replace(Regex("""(\d)\.(\d)"""), "$1,$2")
        AnimatedContent(
            targetState = number ?: "…",
            transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) },
            label = "value",
        ) { shown ->
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(shown, style = MaterialTheme.typography.headlineMedium, color = Palette.Text)
                if (value != null && unit.isNotBlank() && value.endsWith(unit)) {
                    Text(unit, style = MaterialTheme.typography.bodyMedium, color = Palette.Primary, modifier = Modifier.padding(bottom = 4.dp))
                }
            }
        }
        // Values without a known unit (texts) are shown whole.
        if (value != null && (unit.isBlank() || !value.endsWith(unit)) && number != value) Hint(value)
    }
}

@Composable
fun ReadinessScreen(vm: MainViewModel, snackbar: SnackbarHostState) {
    val st = vm.readiness
    Page(
        title = "Готовност",
        busy = vm.busy,
        snackbar = snackbar,
        onBack = { vm.open(Screen.HOME) },
        actions = { IconButton(onClick = { vm.loadReadiness() }, enabled = vm.busy == null) { Icon(Icons.Filled.Refresh, "Обнови") } },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            st.error?.let { StatusCard(Tone.BAD, "Грешка при четенето", it) }
            if (st.loading && st.data == null) {
                CenteredLoading("Четене на мониторите…")
                return@Column
            }
            val r = st.data ?: return@Column
            val total = r.monitors.size
            val ready = total - r.incomplete.size
            InfoCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    ReadyRing(ready, total)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            if (r.incomplete.isEmpty()) "Всички монитори са готови" else "Неготови монитори: ${r.incomplete.size}",
                            style = MaterialTheme.typography.titleMedium,
                            color = if (r.incomplete.isEmpty()) Palette.Ok else Palette.Warn,
                        )
                        if (r.milOn) Chip("Лампата на двигателя свети", Palette.Bad) else Chip("Лампата на двигателя не свети", Palette.Ok)
                        Hint("Запаметени грешки: ${r.dtcCount} · ${if (r.diesel) "дизел" else "бензин / газ"}")
                    }
                }
                if (r.incomplete.isNotEmpty()) {
                    Hint(
                        "Мониторите се нулират при изтриване на грешките или откачане на акумулатора. Карайте 1–2 дни " +
                            "смесено (в града и извън него), без да изтривате грешки, и проверете отново. Преди " +
                            "технически преглед е добре всички да са готови.",
                    )
                }
            }
            SectionTitle("Монитори")
            r.monitors.forEachIndexed { i, m ->
                AppearIn(i) {
                    InfoCard(padding = 14.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Icon(
                                if (m.complete) Icons.Filled.CheckCircle else Icons.Filled.HourglassTop,
                                contentDescription = null,
                                tint = if (m.complete) Palette.Ok else Palette.Warn,
                            )
                            Text(m.name.tidy(), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            if (m.complete) Chip("Готов", Palette.Ok) else Chip("Не е готов", Palette.Warn)
                        }
                    }
                }
            }
        }
    }
}

/** A ring that fills with the share of ready monitors. */
@Composable
private fun ReadyRing(ready: Int, total: Int) {
    val target = if (total == 0) 0f else ready.toFloat() / total
    val p by animateFloatAsState(target, tween(900), label = "ring")
    val color = if (ready == total) Palette.Ok else Palette.Warn
    Box(Modifier.size(76.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = 8.dp.toPx()
            drawArc(Palette.SurfaceHigh, -90f, 360f, false, style = Stroke(w))
            drawArc(color, -90f, 360f * p, false, style = Stroke(w, cap = StrokeCap.Round))
        }
        Text("$ready/$total", style = MaterialTheme.typography.titleMedium, color = color)
    }
}

@Composable
fun FreezeScreen(vm: MainViewModel, snackbar: SnackbarHostState) {
    val st = vm.freeze
    Page(
        title = "Замразени данни",
        busy = vm.busy,
        snackbar = snackbar,
        onBack = { vm.open(Screen.HOME) },
        actions = { IconButton(onClick = { vm.loadFreeze() }, enabled = vm.busy == null) { Icon(Icons.Filled.Refresh, "Обнови") } },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            InfoCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    GlowIcon(Icons.Filled.AcUnit, Palette.Info)
                    Hint("Стойностите, които компютърът е записал в момента на появата на грешката.", modifier = Modifier.weight(1f))
                }
            }
            st.error?.let { StatusCard(Tone.WARN, "Няма замразени данни", it) }
            if (st.loading && st.data == null) {
                CenteredLoading("Четене на замразените данни…")
                return@Column
            }
            val ff = st.data ?: return@Column
            InfoCard {
                Hint("Записани при грешка")
                Text((ff.dtc ?: "—").tidy(), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.headlineSmall, color = Palette.Bad)
                ff.dtc?.let { Text(com.odit.obd.obd.DtcDatabase.describe(it).tidy(), style = MaterialTheme.typography.bodyMedium) }
            }
            InfoCard {
                for ((def, value) in ff.values) KeyValue(def.name, value)
                if (ff.values.isEmpty()) Hint("Няма записани стойности.")
            }
        }
    }
}

@Composable
fun InfoScreen(vm: MainViewModel, snackbar: SnackbarHostState, onExportLog: () -> Unit) {
    val st = vm.info
    var editVin by remember { mutableStateOf(false) }
    Page(
        title = "Информация",
        busy = vm.busy,
        snackbar = snackbar,
        onBack = { vm.open(Screen.HOME) },
        actions = {
            IconButton(onClick = { vm.loadInfo() }, enabled = vm.busy == null && vm.vehicleReady) { Icon(Icons.Filled.Refresh, "Обнови") }
        },
    ) { padding ->
        SelectionContainer {
            Column(
                Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                InfoCard {
                    CardTitle(Icons.Filled.DirectionsCar, "Автомобил", Palette.Accent)
                    KeyValue("VIN", vm.overview.vin ?: "не е намерен")
                    vinOrigin(vm.overview, vm.modules.modules)?.let { KeyValue("Източник", it) }
                    VehicleRows(vm.vehicle, showSources = true)
                    KeyValue("Протокол", vm.protocol?.title ?: "—")
                    if (vm.overview.vin == null || vm.overview.vinManual) {
                        LinkButton("Въведи VIN ръчно", onClick = { editVin = true })
                    } else {
                        Chip("VIN от автомобила е намерен", Palette.Ok)
                    }
                }
                val sources = vm.overview.vinReport.found
                if (sources.size > 1 && !vm.overview.vinReport.conflict) {
                    StatusCard(Tone.OK, "VIN е потвърден от ${sources.size} модула") {
                        for (f in sources) Hint(vinSourceText(f, vm.modules.modules))
                    }
                }
                VinConflictCard(vm.overview.vinReport, vm.modules.modules)
                InfoCard {
                    CardTitle(Icons.Filled.SettingsInputComponent, "Адаптер", Palette.Info)
                    KeyValue("Версия", vm.adapterVersion.ifBlank { "—" })
                    KeyValue("Връзка", vm.linkDescription)
                    vm.overview.voltage?.let { KeyValue("Напрежение", volts(it)) }
                }
                st.error?.let { StatusCard(Tone.WARN, "Компютрите не дадоха данни", it) }
                st.data?.identities?.forEach { id ->
                    InfoCard {
                        CardTitle(Icons.Filled.Memory, com.odit.obd.obd.ObdSession.ecuName(id.ecu), Palette.Primary)
                        KeyValue("Адрес", id.ecu)
                        id.name?.let { KeyValue("Име", it) }
                        for (c in id.calibrations) KeyValue("Калибровка", c)
                    }
                }
                InfoCard {
                    CardTitle(Icons.Filled.Description, "Лог на комуникацията", Palette.Muted)
                    Hint(
                        "Ако VIN, марката или някоя грешка не се разпознават, изпратете този файл. Съдържа само " +
                            "командите към адаптера и отговорите му.",
                    )
                    SecondaryButton("Експорт на лога", onClick = onExportLog, icon = Icons.Filled.Share, modifier = Modifier.fillMaxWidth())
                }
                val packList = vm.dataSources()
                if (packList.isNotEmpty()) {
                    InfoCard {
                        CardTitle(Icons.Filled.Storage, "Данни и източници", Palette.Info)
                        for (p in packList) {
                            Text("${p.title} · версия ${p.version}".tidy(), style = MaterialTheme.typography.bodyMedium)
                            for (src in p.sources) Hint(src)
                        }
                    }
                }
                if (vm.adapterReady) AdapterCheckCard(vm)
                OnlineSettingCard(vm)
                Hint(
                    "Check OBD чете стандартни OBD2 данни директно от колата и работи изцяло без интернет. Интернет се " +
                        "ползва само ако е включена „Онлайн помощ“ — за допълване на данните за колата и за обновяване " +
                        "на таблиците. Няма реклами, анализи и проследяване.",
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
        }
    }
    if (editVin) {
        VinDialog(
            initial = if (vm.overview.vinManual) vm.overview.vin.orEmpty() else "",
            onSave = { vm.setManualVin(it) },
            onDismiss = { editVin = false },
        )
    }
}

/** Icon and title at the top of a card. */
@Composable
fun CardTitle(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, color: androidx.compose.ui.graphics.Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        GlowIcon(icon, color, size = 38.dp)
        Text(title.tidy(), style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
fun TerminalScreen(vm: MainViewModel, snackbar: SnackbarHostState, onExportLog: () -> Unit) {
    val version by vm.log.version.collectAsState()
    val lines = remember(version) { vm.log.snapshot() }
    val listState = rememberLazyListState()
    var text by remember { mutableStateOf("") }
    LaunchedEffect(lines.size) { if (lines.isNotEmpty()) listState.scrollToItem(lines.size - 1) }

    Page(
        title = "Терминал",
        busy = vm.busy,
        snackbar = snackbar,
        onBack = { vm.open(Screen.HOME) },
        actions = {
            IconButton(onClick = onExportLog) { Icon(Icons.Filled.Share, "Експорт на лога") }
            IconButton(onClick = { vm.log.clear() }) { Icon(Icons.Filled.Delete, "Изчисти") }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding().padding(horizontal = 14.dp)) {
            Hint("За напреднали: командите отиват направо към адаптера. Тук се вижда и цялата комуникация.")
            Spacer(Modifier.height(8.dp))
            SelectionContainer(Modifier.weight(1f)) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(20.dp))
                        .background(androidx.compose.ui.graphics.Color(0xFF050914))
                        .padding(10.dp),
                ) {
                    items(lines) { line ->
                        val color = when {
                            "→" in line -> Palette.Primary
                            "←" in line -> Palette.Text
                            else -> Palette.Muted
                        }
                        Text(line, fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 15.sp, color = color)
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (c in listOf("ATI", "ATRV", "ATDP", "0100", "03", "0902")) {
                    AssistChip(
                        onClick = { vm.sendRaw(c) },
                        label = { Text(c, fontFamily = FontFamily.Monospace, fontSize = 12.sp) },
                        shape = CircleShape,
                        colors = AssistChipDefaults.assistChipColors(containerColor = Palette.Surface, labelColor = Palette.Text),
                        border = AssistChipDefaults.assistChipBorder(true, borderColor = Palette.Outline),
                    )
                }
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.uppercase() },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    placeholder = { Text("напр. 0105 или ATDP", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
                    colors = fieldColors(),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { vm.sendRaw(text); text = "" }),
                )
                IconButton(onClick = { vm.sendRaw(text); text = "" }) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Изпрати", tint = Palette.Primary)
                }
            }
        }
    }
}

/** Text fields in the app's colours. */
@Composable
fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Palette.Primary,
    unfocusedBorderColor = Palette.Outline,
    focusedLabelColor = Palette.Primary,
    cursorColor = Palette.Primary,
    focusedContainerColor = Palette.Background.copy(alpha = 0.5f),
    unfocusedContainerColor = Palette.Background.copy(alpha = 0.35f),
)
