package com.odit.obd.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

/** Colours taken from the logo: night navy, the green arrow and tick, the orange engine lamp, the red crosses. */
object Palette {
    val Background = Color(0xFF070D1F)
    val BackgroundTop = Color(0xFF0F1D42)
    val Surface = Color(0xFF101B38)
    val SurfaceHigh = Color(0xFF182750)
    val Outline = Color(0xFF263862)

    /** The logo's green: main actions, "all good". */
    val Primary = Color(0xFF46C96E)
    val PrimaryDeep = Color(0xFF2B9B50)

    /** The logo's orange engine lamp. */
    val Accent = Color(0xFFFF9D45)

    val Ok = Color(0xFF52DB86)
    val Warn = Color(0xFFFFB648)
    val Bad = Color(0xFFFF5E6C)
    val Info = Color(0xFF74A8FF)

    val Text = Color(0xFFEEF2FF)
    val Muted = Color(0xFF94A2C8)
}

/** Tone of a message or status. */
enum class Tone(val color: Color) {
    OK(Palette.Ok),
    WARN(Palette.Warn),
    BAD(Palette.Bad),
    INFO(Palette.Info),
    NEUTRAL(Palette.Muted),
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
fun OditTheme(content: @Composable () -> Unit) {
    val scheme = darkColorScheme(
        primary = Palette.Primary,
        onPrimary = Color(0xFF03210E),
        primaryContainer = Palette.PrimaryDeep,
        onPrimaryContainer = Color.White,
        secondary = Palette.Accent,
        onSecondary = Color(0xFF2B1300),
        tertiary = Palette.Info,
        background = Palette.Background,
        onBackground = Palette.Text,
        surface = Palette.Surface,
        onSurface = Palette.Text,
        surfaceVariant = Palette.SurfaceHigh,
        onSurfaceVariant = Color(0xFFC9D3F0),
        surfaceContainerLowest = Palette.Background,
        surfaceContainerLow = Palette.Surface,
        surfaceContainer = Palette.Surface,
        surfaceContainerHigh = Palette.SurfaceHigh,
        surfaceContainerHighest = Color(0xFF203160),
        outline = Palette.Outline,
        outlineVariant = Palette.Outline,
        error = Palette.Bad,
        inverseSurface = Color(0xFFE7ECFF),
        inverseOnSurface = Palette.Background,
    )
    MaterialTheme(colorScheme = scheme, typography = OditTypography, shapes = OditShapes) {
        // Text drawn straight on the background (not on a Surface) must be light too.
        CompositionLocalProvider(LocalContentColor provides Palette.Text, content = content)
    }
}

private const val NBSP = ' '

/**
 * Keeps together what must not be split at the end of a line: "K-line" (a hyphen is a break point),
 * "ISO 9141-2", and a number with its unit ("12,1 V", "15 с").
 */
fun String.tidy(): String = this
    .replace("K-line", "K‑line")
    .replace("K-линия", "K‑линия")
    .replace(Regex("""(\d)-(\d)""")) { "${it.groupValues[1]}‑${it.groupValues[2]}" }
    .replace(Regex("""(\d) (V|с|мс|сек|мин|ч|%|°C|км/ч|об/мин|dBm|kPa|g/s|кПа|л/ч|бода|км|дни|ден|месеца|месец)(?![\p{L}])""")) {
        "${it.groupValues[1]}$NBSP${it.groupValues[2]}"
    }

/** "12,1 V" — Bulgarian decimal comma, unit kept on the same line. */
fun volts(v: Double): String = String.format(Locale("bg"), "%.1f", v) + NBSP + "V"

/** "2,6 с" */
fun seconds(ms: Long): String = String.format(Locale("bg"), "%.1f", ms / 1000.0) + NBSP + "с"
