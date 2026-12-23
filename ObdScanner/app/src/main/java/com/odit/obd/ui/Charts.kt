package com.odit.obd.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

/** Bottom, top and step of a value axis with round numbers that holds [min]..[max]. */
class AxisScale(val bottom: Double, val top: Double, val step: Double) {
    val ticks: List<Double> get() = generateSequence(bottom) { it + step }.takeWhile { it <= top + step / 1000 }.toList()

    companion object {
        fun of(min: Double, max: Double, lines: Int = 4): AxisScale {
            var lo = min
            var hi = max
            // A steady value gets a little room around it instead of a line jumping over the whole chart.
            val least = maxOf(abs(max) * 0.04, 0.2)
            if (hi - lo < least) {
                val mid = (lo + hi) / 2
                lo = mid - least / 2
                hi = mid + least / 2
                if (min >= 0 && lo < 0) { hi -= lo; lo = 0.0 }
            }
            val raw = (hi - lo) / lines
            val power = 10.0.pow(floor(log10(raw)))
            val step = power * when {
                raw / power <= 1.0 -> 1.0
                raw / power <= 2.0 -> 2.0
                raw / power <= 5.0 -> 5.0
                else -> 10.0
            }
            return AxisScale(floor(lo / step + 1e-9) * step, ceil(hi / step - 1e-9) * step, step)
        }

        /** Decimals needed to tell the ticks apart. */
        fun decimals(step: Double): Int = if (step >= 1) 0 else ceil(-log10(step) - 1e-9).toInt().coerceIn(1, 3)
    }
}

/** Longer gaps between two readings are left empty: nothing was measured there. */
private const val GAP_MS = 4_000L

/** The line of [points] in the window ending at [end], and the soft area under it. */
private fun DrawScope.line(points: List<LivePoint>, end: Long, windowMs: Long, scale: AxisScale, left: Float, right: Float, top: Float, bottom: Float, color: Color, width: Float) {
    fun x(t: Long) = right - (end - t).toFloat() / windowMs * (right - left)
    fun y(v: Double) = bottom - ((v - scale.bottom) / (scale.top - scale.bottom)).toFloat() * (bottom - top)
    val line = Path()
    val area = Path()
    var from = 0f
    var last: LivePoint? = null
    for (p in points) {
        val px = x(p.timeMs)
        val py = y(p.value)
        val before = last
        if (before == null || p.timeMs - before.timeMs > GAP_MS) {
            if (before != null) { area.lineTo(x(before.timeMs), bottom); area.lineTo(from, bottom); area.close() }
            line.moveTo(px, py)
            area.moveTo(px, bottom)
            area.lineTo(px, py)
            from = px
        } else {
            line.lineTo(px, py)
            area.lineTo(px, py)
        }
        last = p
    }
    val end2 = last ?: return
    area.lineTo(x(end2.timeMs), bottom)
    area.lineTo(from, bottom)
    area.close()
    clipRect(left, 0f, right + width * 2, size.height) {
        drawPath(area, Brush.verticalGradient(listOf(color.copy(alpha = 0.22f), color.copy(alpha = 0.02f)), startY = top, endY = bottom))
        drawPath(line, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** A small trace of the last minute, without axes: the shape beside the number. */
@Composable
fun Spark(series: LiveSeries, modifier: Modifier = Modifier, color: Color = Palette.Primary, windowMs: Long = 60_000) {
    Canvas(modifier) {
        series.version // redraws with every new point
        val all = series.points
        val end = all.lastOrNull()?.timeMs ?: return@Canvas
        val shown = all.filter { end - it.timeMs <= windowMs }
        if (shown.size < 2) return@Canvas
        val scale = AxisScale.of(shown.minOf { it.value }, shown.maxOf { it.value })
        val w = 2.dp.toPx()
        // The first seconds fill the whole width; later the window slides.
        val window = (end - shown.first().timeMs).coerceIn(10_000L, windowMs)
        line(shown, end, window, scale, 0f, size.width - w * 2, w * 2, size.height - w, color, w)
    }
}

/**
 * The large chart of one value: round numbers on the axis, time back from now, and the exact value under
 * the finger.
 */
@Composable
fun LineChart(series: LiveSeries, windowMs: Long, modifier: Modifier = Modifier, color: Color = Palette.Primary) {
    var touch by remember { mutableStateOf<Float?>(null) }
    val measurer = rememberTextMeasurer()
    val label = TextStyle(fontSize = 11.sp, color = Palette.Muted)
    val strong = TextStyle(fontSize = 13.sp, color = Palette.Text, fontWeight = FontWeight.SemiBold)
    val grid = Palette.Outline.copy(alpha = 0.7f)
    val tip = Palette.SurfaceHigh
    val ring = Palette.Surface
    Canvas(
        modifier
            .fillMaxWidth()
            .semantics { contentDescription = "Графика: ${series.def.name}, сега ${series.number()} ${series.def.unit}" }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    touch = down.position.x
                    while (true) {
                        val e = awaitPointerEvent()
                        val p = e.changes.firstOrNull { it.id == down.id } ?: break
                        if (!p.pressed) break
                        // Along the line the finger reads values; up and down the page still scrolls.
                        if (abs(p.position.x - p.previousPosition.x) >= abs(p.position.y - p.previousPosition.y)) p.consume()
                        touch = p.position.x
                    }
                    touch = null
                }
            },
    ) {
        series.version
        val all = series.points
        val end = all.lastOrNull()?.timeMs ?: return@Canvas
        val shown = all.filter { end - it.timeMs <= windowMs }
        if (shown.isEmpty()) return@Canvas
        val scale = AxisScale.of(shown.minOf { it.value }, shown.maxOf { it.value })
        val decimals = AxisScale.decimals(scale.step)
        val texts = scale.ticks.map { measurer.measure(decimal(it, decimals), label) }
        val left = texts.maxOf { it.size.width } + 8.dp.toPx()
        val right = size.width - 8.dp.toPx()
        val top = 10.dp.toPx()
        val bottom = size.height - 24.dp.toPx()
        fun x(t: Long) = right - (end - t).toFloat() / windowMs * (right - left)
        fun y(v: Double) = bottom - ((v - scale.bottom) / (scale.top - scale.bottom)).toFloat() * (bottom - top)

        scale.ticks.forEachIndexed { i, v ->
            drawLine(grid, Offset(left, y(v)), Offset(right, y(v)), 1.dp.toPx())
            drawText(texts[i], topLeft = Offset(left - 8.dp.toPx() - texts[i].size.width, y(v) - texts[i].size.height / 2f))
        }
        for (i in 0..2) {
            val t = measurer.measure(if (i == 2) "сега" else "−" + agoText(windowMs - windowMs * i / 2), label)
            val at = left + (right - left) * i / 2
            val tx = (at - t.size.width * i / 2f).coerceIn(0f, size.width - t.size.width)
            drawText(t, topLeft = Offset(tx, bottom + 7.dp.toPx()))
        }
        line(shown, end, windowMs, scale, left, right, top, bottom, color, 2.dp.toPx())

        fun dot(p: LivePoint) {
            drawCircle(ring, 6.dp.toPx(), Offset(x(p.timeMs), y(p.value)))
            drawCircle(color, 4.dp.toPx(), Offset(x(p.timeMs), y(p.value)))
        }
        val finger = touch
        if (finger == null) {
            dot(shown.last())
        } else {
            val p = shown.minBy { abs(x(it.timeMs) - finger) }
            drawLine(label.color, Offset(x(p.timeMs), top), Offset(x(p.timeMs), bottom), 1.dp.toPx())
            dot(p)
            val value = measurer.measure("${series.number(p.value)} ${series.def.unit}".trim(), strong)
            val ago = measurer.measure(if (end - p.timeMs < 500) "сега" else "преди " + agoText(end - p.timeMs), label)
            val pad = 10.dp.toPx()
            val box = Size(maxOf(value.size.width, ago.size.width) + 2 * pad, value.size.height + ago.size.height + 1.2f * pad)
            val bx = (x(p.timeMs) - box.width / 2).coerceIn(left, (right - box.width).coerceAtLeast(left))
            // Over the point, or under it when there is no room.
            val by = (y(p.value) - box.height - 14.dp.toPx()).let { if (it < 0) (y(p.value) + 14.dp.toPx()).coerceAtMost(bottom - box.height) else it }
            drawRoundRect(tip, Offset(bx, by), box, CornerRadius(10.dp.toPx()))
            drawRoundRect(grid, Offset(bx, by), box, CornerRadius(10.dp.toPx()), style = Stroke(1.dp.toPx()))
            drawText(value, topLeft = Offset(bx + pad, by + pad * 0.6f))
            drawText(ago, topLeft = Offset(bx + pad, by + pad * 0.6f + value.size.height))
        }
    }
}

/** "0,5" with a decimal comma. */
private fun decimal(v: Double, decimals: Int): String =
    String.format(java.util.Locale.US, "%.${decimals}f", if (abs(v) < 1e-9) 0.0 else v).replace('.', ',').replace("-", "−")

/** "30 с", "2 мин", "1:30 мин". */
private fun agoText(ms: Long): String {
    val s = (ms + 500) / 1000
    return when {
        s < 60 -> "$s\u00A0с"
        s % 60 == 0L -> "${s / 60}\u00A0мин"
        else -> "%d:%02d\u00A0мин".format(s / 60, s % 60)
    }
}
