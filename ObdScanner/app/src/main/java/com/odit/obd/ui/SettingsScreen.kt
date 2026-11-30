package com.odit.obd.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.NewReleases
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
            "2.4", "Теми и настройки",
            listOf(
                "Нов екран „Настройки“: четири теми (като телефона, нощно синьо, черна за OLED екран, светла), онлайн помощ, „Какво ново“ и „За приложението“.",
                "Гаражът: всяка кола може да има свое заглавие („Колата на татко“), а марката, моделът, годината и двигателят се поправят направо в гаража.",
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
fun SettingsScreen(vm: MainViewModel, snackbar: SnackbarHostState) {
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
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        LogoMark(56.dp)
                        Column(Modifier.weight(1f)) {
                            Text("Odit OBD", style = MaterialTheme.typography.titleLarge)
                            Hint("Версия $version")
                        }
                    }
                    Text(
                        (
                            "Диагностика на автомобили през OBD2 адаптер (направено за MUCAR BT200 в режим ELM327, работи и " +
                                "с други ELM327 адаптери): грешки на двигателя и на модулите, изтриване, данни на живо, " +
                                "готовност, замразени данни, разпознаване по VIN, гараж и напомняне за обслужване."
                            ).tidy(),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    KeyValue("Данни", "остават само на телефона")
                    KeyValue("Реклами", "няма, без регистрация и проследяване")
                    KeyValue("Интернет", "само при включена „Онлайн помощ“")
                    KeyValue("Кодове на VW", "проект jseobd, лиценз MIT")
                    KeyValue("Данни по VIN", "NHTSA vPIC (по желание)")
                    Hint(
                        "Какво не може: сервизни нулирания по OBD, адаптации, кодиране и тестове на компоненти. За тях " +
                            "трябват защитените протоколи и базите данни на всяка марка.",
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.Info, contentDescription = null, tint = Palette.Muted, modifier = Modifier.size(16.dp))
                        Hint("Ако нещо не се разпознае, изпратете лога от „Информация“ → „Експорт на лога“.")
                    }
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
