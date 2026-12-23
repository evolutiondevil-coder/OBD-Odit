package com.odit.obd.ui

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

/** The look of the app, chosen in "Още". */
enum class ThemeMode(val title: String, val note: String) {
    SYSTEM("Като телефона", "Светла през деня или тъмна, както е настроен телефонът"),
    NIGHT("Нощно синьо", "Тъмносиньо, както е логото (по подразбиране)"),
    BLACK("Черна (AMOLED)", "Чисто черен фон: пести батерия на OLED екран, удобна нощем в колата"),
    LIGHT("Светла", "Светъл фон, по-четлива на силно слънце"),
}

/** One set of colours. The names say what each is for, not what colour it is. */
class AppColors(
    val background: Color,
    val backgroundTop: Color,
    val surface: Color,
    val surfaceHigh: Color,
    val outline: Color,
    val primary: Color,
    val primaryDeep: Color,
    val onPrimary: Color,
    val accent: Color,
    val ok: Color,
    val warn: Color,
    val bad: Color,
    val info: Color,
    val purple: Color,
    val text: Color,
    val muted: Color,
    val light: Boolean,
)

/** Colours taken from the logo: night navy, the green arrow and tick, the orange engine lamp, the red crosses. */
val NightColors = AppColors(
    background = Color(0xFF070D1F), backgroundTop = Color(0xFF0F1D42),
    surface = Color(0xFF101B38), surfaceHigh = Color(0xFF182750), outline = Color(0xFF263862),
    primary = Color(0xFF46C96E), primaryDeep = Color(0xFF2B9B50), onPrimary = Color(0xFF04210F),
    accent = Color(0xFFFF9D45), ok = Color(0xFF52DB86), warn = Color(0xFFFFB648), bad = Color(0xFFFF5E6C),
    info = Color(0xFF74A8FF), purple = Color(0xFFC79BFF), text = Color(0xFFEEF2FF), muted = Color(0xFF94A2C8),
    light = false,
)

/** Pure black behind everything (OLED pixels off), the same accents. */
val BlackColors = AppColors(
    background = Color(0xFF000000), backgroundTop = Color(0xFF060B18),
    surface = Color(0xFF0B1020), surfaceHigh = Color(0xFF151C30), outline = Color(0xFF232C45),
    primary = Color(0xFF46C96E), primaryDeep = Color(0xFF2B9B50), onPrimary = Color(0xFF04210F),
    accent = Color(0xFFFF9D45), ok = Color(0xFF52DB86), warn = Color(0xFFFFB648), bad = Color(0xFFFF5E6C),
    info = Color(0xFF74A8FF), purple = Color(0xFFC79BFF), text = Color(0xFFEEF2FF), muted = Color(0xFF8D98B8),
    light = false,
)

/** Light: deeper accents so that they read on white. */
val LightColors = AppColors(
    background = Color(0xFFF2F5FB), backgroundTop = Color(0xFFDDE7FA),
    surface = Color(0xFFFFFFFF), surfaceHigh = Color(0xFFE7EDF8), outline = Color(0xFFC9D3E6),
    primary = Color(0xFF1C9A4C), primaryDeep = Color(0xFF137A3A), onPrimary = Color(0xFFFFFFFF),
    accent = Color(0xFFD96A0B), ok = Color(0xFF15884A), warn = Color(0xFFB06A00), bad = Color(0xFFD12C3E),
    info = Color(0xFF2D66D2), purple = Color(0xFF7B47C9), text = Color(0xFF0E1630), muted = Color(0xFF5A6580),
    light = true,
)

fun colorsFor(mode: ThemeMode, systemDark: Boolean): AppColors = when (mode) {
    ThemeMode.SYSTEM -> if (systemDark) NightColors else LightColors
    ThemeMode.NIGHT -> NightColors
    ThemeMode.BLACK -> BlackColors
    ThemeMode.LIGHT -> LightColors
}

/**
 * The colours in use. They are read everywhere, also in drawing code outside composition, so they live
 * in one observable value: changing the theme redraws what uses them.
 */
object Palette {
    internal var colors by mutableStateOf(NightColors)

    val Background get() = colors.background
    val BackgroundTop get() = colors.backgroundTop
    val Surface get() = colors.surface
    val SurfaceHigh get() = colors.surfaceHigh
    val Outline get() = colors.outline

    /** The logo's green: main actions, "all good". */
    val Primary get() = colors.primary
    val PrimaryDeep get() = colors.primaryDeep

    /** Text and icons on [Primary]. */
    val OnPrimary get() = colors.onPrimary

    /** The logo's orange engine lamp. */
    val Accent get() = colors.accent

    val Ok get() = colors.ok
    val Warn get() = colors.warn
    val Bad get() = colors.bad
    val Info get() = colors.info
    val Purple get() = colors.purple

    val Text get() = colors.text
    val Muted get() = colors.muted
    val isLight get() = colors.light
}

/** Tone of a message or status. */
enum class Tone {
    OK, WARN, BAD, INFO, NEUTRAL;

    val color: Color
        get() = when (this) {
            OK -> Palette.Ok
            WARN -> Palette.Warn
            BAD -> Palette.Bad
            INFO -> Palette.Info
            NEUTRAL -> Palette.Muted
        }
}

// Lines break between words only (no hyphenation), with the better "paragraph" breaking for text
// and balanced lines for titles, so that a sentence never ends with one lonely word.
private val body = TextStyle(lineBreak = LineBreak.Paragraph, hyphens = Hyphens.None, color = Color.Unspecified)
private val heading = TextStyle(lineBreak = LineBreak.Heading, hyphens = Hyphens.None)

private val OditTypography = Typography(
    displaySmall = heading.copy(fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    headlineMedium = heading.copy(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    headlineSmall = heading.copy(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold),
    titleLarge = heading.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = heading.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = heading.copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = body.copy(fontSize = 16.sp, lineHeight = 23.sp),
    bodyMedium = body.copy(fontSize = 14.5.sp, lineHeight = 21.sp),
    bodySmall = body.copy(fontSize = 13.sp, lineHeight = 18.5.sp),
    labelLarge = heading.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = heading.copy(fontSize = 12.5.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold),
    labelSmall = heading.copy(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp),
)

private val OditShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp),
)

@Composable
fun OditTheme(mode: ThemeMode = ThemeMode.NIGHT, content: @Composable () -> Unit) {
    val c = colorsFor(mode, isSystemInDarkTheme())
    if (Palette.colors !== c) Palette.colors = c
    val base = if (c.light) lightColorScheme() else darkColorScheme()
    val scheme = base.copy(
        primary = c.primary,
        onPrimary = c.onPrimary,
        primaryContainer = c.primaryDeep,
        onPrimaryContainer = Color.White,
        secondary = c.accent,
        onSecondary = if (c.light) Color.White else Color(0xFF2B1300),
        tertiary = c.info,
        background = c.background,
        onBackground = c.text,
        surface = c.surface,
        onSurface = c.text,
        surfaceVariant = c.surfaceHigh,
        onSurfaceVariant = if (c.light) Color(0xFF3A4562) else Color(0xFFC9D3F0),
        surfaceContainerLowest = c.background,
        surfaceContainerLow = c.surface,
        surfaceContainer = c.surface,
        surfaceContainerHigh = c.surfaceHigh,
        surfaceContainerHighest = c.surfaceHigh,
        outline = c.outline,
        outlineVariant = c.outline,
        error = c.bad,
        inverseSurface = if (c.light) Color(0xFF1B2440) else Color(0xFFE7ECFF),
        inverseOnSurface = if (c.light) Color.White else c.background,
    )
    // Status and navigation bar icons dark on a light theme, light on a dark one.
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = c.light
                isAppearanceLightNavigationBars = c.light
            }
            // The app draws its own solid bar behind the navigation buttons: no extra grey veil from the system.
            if (android.os.Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        }
    }
    MaterialTheme(colorScheme = scheme, typography = OditTypography, shapes = OditShapes) {
        // Text drawn straight on the background (not on a Surface) must have the theme's text colour too.
        CompositionLocalProvider(LocalContentColor provides c.text, content = content)
    }
}

private const val NBSP = ' '

private val RANGE = Regex("""(\d)-(\d)""")
private val UNIT = Regex("""(\d) (V|с|мс|сек|мин|ч|%|°C|км/ч|об/мин|dBm|kPa|g/s|кПа|л/ч|бода|км|дни|ден|месеца|месец)(?![\p{L}])""")
private val SHORT_WORD = Regex("""(?<=^|[ („\n])([вВсСиИаАуУкК]) (?=[\p{L}\p{N}„(])""")

/**
 * Keeps together what must not be split at the end of a line: "K-line" (a hyphen is a break point),
 * "ISO 9141-2", a number with its unit ("12,1 V", "15 с"), and a one-letter word with the next one
 * ("в 6 от тях").
 */
fun String.tidy(): String = this
    .replace("K-line", "K‑line")
    .replace("K-линия", "K‑линия")
    .replace(RANGE) { "${it.groupValues[1]}‑${it.groupValues[2]}" }
    .replace(UNIT) { "${it.groupValues[1]}$NBSP${it.groupValues[2]}" }
    .replace(SHORT_WORD) { "${it.groupValues[1]}$NBSP" }

/** "12,1 V" — Bulgarian decimal comma, unit kept on the same line. */
fun volts(v: Double): String = String.format(Locale("bg"), "%.1f", v) + NBSP + "V"

/** "2,6 с" */
fun seconds(ms: Long): String = String.format(Locale("bg"), "%.1f", ms / 1000.0) + NBSP + "с"
