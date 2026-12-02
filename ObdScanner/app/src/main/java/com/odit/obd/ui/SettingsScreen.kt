package com.odit.obd.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** What changed, newest first: shown in "Настройки" → "Какво ново". */
object Changelog {
    class Release(val version: String, val title: String, val items: List<String>)

    val releases = listOf(
        Release(
            "2.5.6", "Системни ленти",
            listOf(
                "Лентата с бутоните на телефона (назад, начало, последни) вече не е прозрачна: стои върху цвета на темата, отделена с тънка линия, а бутоните са тъмни на светлата тема и светли на тъмните.",
                "Същото и за горната лента с часа и батерията.",
            ),
        ),
        Release(
            "2.5.5", "Honda",
            listOf(
                "Honda CR‑V: изтриването на грешките на двигателя вече не се отчита като отказ, когато колата отговори „изчакайте“ — приложението изчаква потвърждението.",
                "Когато при сканирането на модулите отговори само един, приложението обяснява защо (отделна шина или собствен протокол на марката).",
            ),
        ),
        Release(
            "2.5.4", "Стари VW модули",
            listOf(
                "Модул, който отговаря с ключови байтове 55 55 (airbag на Golf IV), се пита още веднъж на 9600 бода — така се вижда какъв протокол говори.",
                "Компютърът на двигателя на стар VW казва, че грешките му се четат по OBD2 от „Грешки на двигателя“.",
                "Под откритите, но нечетими модули има обяснение защо и какво е нужно за тях, с бутон към грешките на двигателя.",
                "Горната лента вече не е прозрачна: текстът на списъка не се вижда зад заглавието.",
            ),
        ),
        Release(
            "2.5.3", "По логовете",
            listOf(
                "Clio IV: модул, който на изтриването отговаря с отказ, но после няма грешки, вече се показва като изтрит (повторното четене решава).",
                "Golf IV: ако двигателят не отговори на първото събуждане (запалването току-що е включено), познатият протокол се пробва още веднъж в края на търсенето.",
            ),
        ),
        Release(
            "2.5.2", "Подредба",
            listOf(
                "„За приложението“ е подредено наново: лого, версия и кратко описание, после редове с икони за поверителност, интернет, източници и ограничения.",
                "Редовете „етикет – стойност“ във всички карти (кола, гараж, обслужване, информация) са еднакви: етикетът вляво, стойността вдясно, вместо ту една до друга, ту една под друга.",
            ),
        ),
        Release(
            "2.5.1", "Икона",
            listOf(
                "Иконата на телефона вече не е изрязана: фонът ѝ е в цвета на логото, а рисунката е в средата, която не се реже.",
            ),
        ),
        Release(
            "2.5", "Check OBD",
            listOf(
                "Новото име на приложението: Check OBD.",
                "Анимиран начален екран при всяко отваряне (около 1,5 секунди, пропуска се с докосване): логото, зелената стрелка около него, лампата на двигателя и отметката.",
                "На Android 12 и по-нови системният начален екран е в същото тъмносиньо с логото, без бял проблясък.",
            ),
        ),
        Release(
            "2.4", "Теми, настройки, обновяване",
            listOf(
                "Нов екран „Настройки“: четири теми (като телефона, нощно синьо, черна за OLED екран, светла), онлайн помощ, „Какво ново“ и „За приложението“.",
                "Гаражът: всяка кола може да има свое заглавие („Колата на татко“), а марката, моделът, годината и двигателят се поправят направо в гаража.",
                "Обновяване от самото приложение: проверка в GitHub за нова версия, изтегляне и инсталиране. Данните се запазват.",
                "Бутоните вече не режат текста си на малки екрани („Демо режим“).",
            ),
        ),
        Release(
            "2.3", "Няколко коли с един адаптер",
            listOf(
                "Приложението помни протоколите на всички коли, свързвани с адаптера, и ги пробва преди бавното автоматично търсене. Така Golf IV вече се свързва и след Clio IV.",
                "Scénic I: показва се каталожният номер на компютъра на двигателя (Renault № 7700…) и се казва ясно, че той не поддържа стандартно четене на грешки.",
            ),
        ),
        Release(
            "2.2", "Изтриване в модулите",
            listOf(
                "Clio IV: таблото и още един модул изтриват грешките, но отговарят бавно. Вече не се показва „Няма отговор“: модулът се прочита отново и решава прочетеното.",
                "Модул, който отговори „зает, опитайте пак“, се пита отново.",
                "По-точни стъпки за нулиране на обслужването на Clio IV.",
            ),
        ),
        Release(
            "2.1", "Обслужване",
            listOf(
                "Екран „Обслужване“ за всяка кола: интервал, последно обслужване, оставащи километри и дни, предупреждение при свързване.",
                "Въвеждане на съобщението от таблото („SERVICE DUE IN 30 DAYS“).",
                "Пробегът се взима от колата или се движи сам по изминатото, което брои компютърът на двигателя.",
                "Стъпки за ръчно нулиране на таблото: Clio IV и III, Scénic I, CR‑V III, Golf IV.",
            ),
        ),
        Release(
            "2.0", "Нов дизайн",
            listOf(
                "Ново лого и икона, нов вид на всички екрани, анимации.",
                "Прегледани текстове: правопис, пренасяне само между думите, числата не се отделят от мерките си.",
            ),
        ),
        Release(
            "1.5–1.8", "Стари коли и K-line",
            listOf(
                "Данните на живо по K-line са около 10 пъти по-бързи.",
                "По-надеждно събуждане и разпознаване на модулите по K-line (Golf IV, Scénic I).",
                "Дългите отговори на модулите на Renault по CAN се четат целите.",
                "539 кода на производителя за групата VW на български (1.7).",
            ),
        ),
    )
}

@Composable
fun SettingsScreen(vm: MainViewModel, snackbar: SnackbarHostState, onOpenUrl: (String) -> Unit = {}, onInstallApk: (java.io.File) -> Unit = {}) {
    val context = LocalContext.current
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"
    }
    var allReleases by remember { mutableStateOf(false) }

    Page(title = "Настройки", busy = null, snackbar = snackbar, onBack = { vm.back() }) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // ---- updates
            SectionTitle("Обновяване")
            UpdateCard(vm, version, onOpenUrl, onInstallApk)

            // ---- themes
            SectionTitle("Тема")
            AppearIn(0) {
                InfoCard {
                    CardTitle(Icons.Filled.ColorLens, "Вид на приложението", Palette.Accent)
                    for (mode in ThemeMode.entries) ThemeRow(mode, vm.themeMode == mode) { vm.chooseTheme(mode) }
                }
            }

            SectionTitle("Интернет")
            OnlineSettingCard(vm)

            // ---- what's new
            SectionTitle("Какво ново")
            AppearIn(1) {
                InfoCard {
                    CardTitle(Icons.Filled.NewReleases, "Последни версии", Palette.Primary)
                    val shown = if (allReleases) Changelog.releases else Changelog.releases.take(2)
                    shown.forEachIndexed { i, r -> ReleaseBlock(r, latest = i == 0) }
                    if (Changelog.releases.size > 2) {
                        LinkButton(
                            if (allReleases) "Покажи по-малко" else "Всички версии",
                            onClick = { allReleases = !allReleases },
                        )
                    }
                }
            }

            // ---- about
            SectionTitle("За приложението")
            AppearIn(2) {
                InfoCard {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Image(
                            painterResource(com.odit.obd.R.drawable.odit_logo),
                            contentDescription = null,
                            modifier = Modifier.size(64.dp).clip(RoundedCornerShape(16.dp)),
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Check OBD", style = MaterialTheme.typography.headlineSmall)
                            Chip("Версия $version", Palette.Primary)
                        }
                    }
                    Text(
                        "Диагностика на автомобила през OBD2 адаптер — направено за MUCAR BT200 в режим ELM327, работи " +
                            "и с други ELM327 адаптери.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        "Грешки на двигателя и модулите, изтриване, данни на живо, готовност, замразени данни, VIN, " +
                            "гараж и напомняне за обслужване.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Palette.Muted,
                    )
                    CardDivider()
                    InfoLine(
                        Icons.Filled.Lock, Palette.Ok, "Поверителност",
                        "Данните остават само на телефона. Без реклами, без регистрация, без проследяване.",
                    )
                    InfoLine(
                        Icons.Filled.Public, Palette.Info, "Интернет",
                        "Само ако е включена „Онлайн помощ“ или проверката за нова версия.",
                    )
                    InfoLine(
                        Icons.Filled.Storage, Palette.Accent, "Източници на данни",
                        "Кодове на VW: проектът jseobd (лиценз\u00A0MIT). Данни по VIN: NHTSA\u00A0vPIC (по желание).",
                    )
                    InfoLine(
                        Icons.Filled.Block, Palette.Muted, "Какво не може",
                        "Сервизни нулирания по OBD, адаптации, кодиране и тестове на компоненти — за тях трябват " +
                            "защитените протоколи и базите данни на всяка марка.",
                    )
                    InfoLine(
                        Icons.Filled.BugReport, Palette.Warn, "Ако нещо не се разпознае",
                        "Изпратете лога: „Информация“ → „Експорт на лога“.",
                    )
                }
            }
            Box(Modifier.padding(bottom = 16.dp))
        }
    }
}

/** One theme to choose: a small preview of its colours, its name and what it is for. */
@Composable
private fun ThemeRow(mode: ThemeMode, selected: Boolean, onClick: () -> Unit) {
    val preview = when (mode) {
        ThemeMode.SYSTEM -> null
        ThemeMode.NIGHT -> NightColors
        ThemeMode.BLACK -> BlackColors
        ThemeMode.LIGHT -> LightColors
    }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (selected) Palette.Primary.copy(alpha = 0.12f) else Palette.SurfaceHigh.copy(alpha = 0.4f),
        border = BorderStroke(1.dp, if (selected) Palette.Primary.copy(alpha = 0.6f) else Palette.Outline),
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable(onClick = onClick),
    ) {
        Row(
            Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Swatch(preview)
            Column(Modifier.weight(1f)) {
                Text(mode.title, style = MaterialTheme.typography.titleSmall)
                Hint(mode.note)
            }
            if (selected) Icon(Icons.Filled.CheckCircle, contentDescription = "Избрана", tint = Palette.Primary)
        }
    }
}

/** A circle split into the theme's background and its green; half night, half light for "Като телефона". */
@Composable
private fun Swatch(c: AppColors?) {
    val left = c?.background ?: NightColors.background
    val right = c?.surface ?: LightColors.background
    val dot = c?.primary ?: NightColors.primary
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .border(1.dp, Palette.Outline, CircleShape),
    ) {
        Row(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxSize().background(left))
            Box(Modifier.weight(1f).fillMaxSize().background(right))
        }
        Box(Modifier.size(14.dp).align(Alignment.Center).clip(CircleShape).background(dot))
    }
}

@Composable
private fun ReleaseBlock(r: Changelog.Release, latest: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Версия ${r.version}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Chip(r.title, if (latest) Palette.Primary else Palette.Muted, dot = latest)
        }
        for (item in r.items) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                Text("•", color = Palette.Primary, style = MaterialTheme.typography.bodyMedium)
                Text(item.tidy(), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            }
        }
    }
}

/** Current version, the check on GitHub, download with progress and the install button. */
@Composable
private fun UpdateCard(vm: MainViewModel, version: String, onOpenUrl: (String) -> Unit, onInstallApk: (java.io.File) -> Unit) {
    val u = vm.update
    InfoCard(
        color = if (u is MainViewModel.UpdateState.Available || u is MainViewModel.UpdateState.Ready) Palette.Primary.copy(alpha = 0.10f) else Palette.Surface,
        border = if (u is MainViewModel.UpdateState.Available || u is MainViewModel.UpdateState.Ready) Palette.Primary.copy(alpha = 0.4f) else Palette.Outline.copy(alpha = 0.7f),
    ) {
        CardTitle(Icons.Filled.SystemUpdate, "Версия $version", Palette.Primary)
        when (u) {
            MainViewModel.UpdateState.Idle -> Hint(lastCheckText(vm.updateCheckedAt))
            MainViewModel.UpdateState.Checking -> Hint("Проверка в GitHub" + runningDots())
            MainViewModel.UpdateState.UpToDate -> Text("Имате последната версия.".tidy(), color = Palette.Ok, style = MaterialTheme.typography.bodyMedium)
            is MainViewModel.UpdateState.Available -> ReleaseInfo(u.release)
            is MainViewModel.UpdateState.Downloading -> {
                Text("Изтегляне на версия ${u.release.version}…".tidy(), style = MaterialTheme.typography.bodyMedium)
                FlowBar(u.progress.takeIf { it >= 0f }, Modifier.fillMaxWidth())
            }
            is MainViewModel.UpdateState.Ready -> {
                Text("Версия ${u.release.version} е изтеглена и проверена.".tidy(), color = Palette.Ok, style = MaterialTheme.typography.bodyMedium)
                Hint("Android ще попита дали да обнови приложението. Колите в гаража и настройките се запазват.")
            }
            is MainViewModel.UpdateState.Failed -> {
                Text(u.text.tidy(), color = Palette.Bad, style = MaterialTheme.typography.bodyMedium)
                u.release?.let { ReleaseInfo(it) }
            }
        }
        when (u) {
            is MainViewModel.UpdateState.Available -> PrimaryButton(
                "Изтегли и инсталирай" + (u.release.sizeBytes.takeIf { it > 0 }?.let { " (" + mb(it) + ")" } ?: ""),
                onClick = { vm.downloadUpdate() },
                icon = Icons.Filled.Download,
                modifier = Modifier.fillMaxWidth(),
            )
            is MainViewModel.UpdateState.Ready -> PrimaryButton(
                "Инсталирай",
                onClick = { onInstallApk(u.apk) },
                icon = Icons.Filled.SystemUpdate,
                modifier = Modifier.fillMaxWidth(),
            )
            is MainViewModel.UpdateState.Failed -> if (u.release != null) {
                PrimaryButton("Опитай пак", onClick = { vm.downloadUpdate() }, icon = Icons.Filled.Download, modifier = Modifier.fillMaxWidth())
            } else {
                SecondaryButton("Провери за нова версия", onClick = { vm.checkForUpdate() }, icon = Icons.Filled.Refresh, modifier = Modifier.fillMaxWidth())
            }
            MainViewModel.UpdateState.Checking, is MainViewModel.UpdateState.Downloading -> Unit
            else -> SecondaryButton("Провери за нова версия", onClick = { vm.checkForUpdate() }, icon = Icons.Filled.Refresh, modifier = Modifier.fillMaxWidth())
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Проверявай при пускане", style = MaterialTheme.typography.titleSmall)
                Hint("Най-много два пъти на ден. Пита GitHub само за номера на последната версия — нищо за колата или телефона.")
            }
            androidx.compose.material3.Switch(
                checked = vm.autoUpdateCheck,
                onCheckedChange = { vm.chooseAutoUpdateCheck(it) },
                colors = androidx.compose.material3.SwitchDefaults.colors(
                    checkedTrackColor = Palette.Primary,
                    checkedThumbColor = androidx.compose.ui.graphics.Color.White,
                    uncheckedTrackColor = Palette.SurfaceHigh,
                    uncheckedBorderColor = Palette.Outline,
                ),
            )
        }
        LinkButton("Всички версии в GitHub", onClick = { onOpenUrl(com.odit.obd.net.AppUpdater.RELEASES_PAGE) }, icon = Icons.AutoMirrored.Filled.OpenInNew, color = Palette.Info)
    }
}

@Composable
private fun ReleaseInfo(r: com.odit.obd.net.AppRelease) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PulseDot(Palette.Primary, 8.dp)
        Text("Нова версия ${r.version}".tidy(), style = MaterialTheme.typography.titleMedium, color = Palette.Primary)
    }
    r.notes?.let { notes ->
        // The release text is the README section of that version: show its lines without Markdown marks.
        val lines = notes.lines().map { it.trim() }.filter { it.isNotEmpty() }.take(12)
            .map { it.removePrefix("- ").replace("**", "").replace("`", "") }
        for (l in lines) Text(("• " + l).tidy(), style = MaterialTheme.typography.bodySmall)
    }
}

private fun mb(bytes: Long): String = String.format(java.util.Locale("bg"), "%.1f", bytes / 1_048_576.0) + "\u00A0MB"

private fun lastCheckText(at: Long): String =
    if (at == 0L) "Не е проверявано за нова версия."
    else "Последна проверка: " + java.text.SimpleDateFormat("dd.MM.yyyy HH:mm", java.util.Locale.US).format(java.util.Date(at))
