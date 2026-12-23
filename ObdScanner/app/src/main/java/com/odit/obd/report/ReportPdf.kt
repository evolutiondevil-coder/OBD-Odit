package com.odit.obd.report

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.odit.obd.R
import com.odit.obd.check.Verdict
import com.odit.obd.obd.Severity
import java.io.File

/**
 * Draws a [Report] on A4 pages, with Android's own PDF writer (no library). The drawing goes to a plain
 * Canvas, so the same pages can be drawn into pictures by the tests.
 */
class ReportPdf(private val context: Context, private val report: Report) {

    /** A piece of the page that is never split between two pages. */
    private class Block(val height: Float, val keepWithNext: Boolean = false, val draw: (Canvas, Float) -> Unit)

    private val logo: Bitmap? by lazy { runCatching { BitmapFactory.decodeResource(context.resources, R.drawable.odit_logo) }.getOrNull() }

    private fun paint(size: Float, color: Int, bold: Boolean = false, mono: Boolean = false) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        this.color = color
        typeface = Typeface.create(if (mono) Typeface.MONOSPACE else Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
    }

    private fun layout(text: String, p: TextPaint, width: Float): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, p, width.toInt().coerceAtLeast(1))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setBreakStrategy(android.graphics.text.LineBreaker.BREAK_STRATEGY_HIGH_QUALITY)
            .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
            .setLineSpacing(0f, 1.12f)
            .build()

    private fun StaticLayout.at(c: Canvas, x: Float, y: Float) {
        c.save(); c.translate(x, y); draw(c); c.restore()
    }

    private fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

    private fun Mark.color() = when (this) {
        Mark.GOOD -> GREEN
        Mark.WARN -> AMBER
        Mark.BAD -> RED
        Mark.PLAIN -> INK
    }

    private fun Severity.color() = when (this) {
        Severity.STOP, Severity.HIGH -> RED
        Severity.MEDIUM -> AMBER
        Severity.LOW -> BLUE
        Severity.UNKNOWN -> GREY
    }

    private fun blocks(): List<Block> {
        val out = mutableListOf<Block>()
        report.verdict?.let { out += verdictBlock(it) }
        for (s in report.sections) {
            val title = layout(s.title, paint(12.5f, NAVY, bold = true), WIDTH)
            out += Block(title.height + 20f, keepWithNext = true) { c, y ->
                c.drawRoundRect(RectF(MARGIN, y + 11f, MARGIN + 3f, y + 11f + title.height), 1.5f, 1.5f, fill(GREEN))
                title.at(c, MARGIN + 9f, y + 11f)
            }
            for (r in s.rows) out += rowBlock(r)
        }
        val note = layout(Report.DISCLAIMER, paint(8.5f, GREY), WIDTH)
        out += Block(note.height + 24f) { c, y -> note.at(c, MARGIN, y + 20f) }
        return out
    }

    private fun verdictBlock(v: Verdict): Block {
        val color = when (v) {
            Verdict.GOOD -> GREEN
            Verdict.ATTENTION, Verdict.INCOMPLETE -> AMBER
            Verdict.SERIOUS, Verdict.STOP -> RED
        }
        val title = layout(v.title, paint(16f, color, bold = true), WIDTH - 32f)
        val text = layout(report.summary.orEmpty(), paint(10.5f, INK), WIDTH - 32f)
        val h = title.height + text.height + 28f
        return Block(h + 6f) { c, y ->
            val box = RectF(MARGIN, y, MARGIN + WIDTH, y + h)
            c.drawRoundRect(box, 10f, 10f, fill((color and 0x00FFFFFF) or 0x14000000))
            c.drawRoundRect(RectF(MARGIN, y, MARGIN + 5f, y + h), 2.5f, 2.5f, fill(color))
            title.at(c, MARGIN + 18f, y + 12f)
            text.at(c, MARGIN + 18f, y + 15f + title.height)
        }
    }

    private fun rowBlock(r: ReportRow): Block = when (r) {
        is ReportRow.Pair -> {
            val key = layout(r.key, paint(10f, GREY), KEY_WIDTH)
            val value = layout(r.value, paint(10f, r.mark.color(), bold = r.mark != Mark.PLAIN), WIDTH - KEY_WIDTH - 21f)
            val h = maxOf(key.height, value.height) + 7f
            Block(h, keepWithNext = r.heads) { c, y ->
                key.at(c, MARGIN + 9f, y + 3f)
                value.at(c, MARGIN + KEY_WIDTH + 21f, y + 3f)
                c.drawRect(MARGIN + 9f, y + h - 0.5f, MARGIN + WIDTH, y + h, fill(LINE))
            }
        }
        is ReportRow.Text -> {
            val t = layout(r.text, paint(10f, INK), WIDTH - 25f)
            Block(t.height + 6f) { c, y ->
                c.drawCircle(MARGIN + 12f, y + 9.5f, 2.4f, fill(r.mark.color()))
                t.at(c, MARGIN + 21f, y + 3f)
            }
        }
        is ReportRow.Code -> {
            val code = layout(r.code, paint(11.5f, INK, bold = true, mono = true), WIDTH - 24f)
            val tags = layout(
                listOfNotNull(r.severity.takeIf { it != Severity.UNKNOWN }?.title, r.kind).joinToString(" · "),
                paint(8.5f, r.severity.color(), bold = true), WIDTH - 24f,
            )
            val text = layout(r.text, paint(10f, INK), WIDTH - 24f)
            val drive = r.drive?.let { layout(it, paint(9f, GREY), WIDTH - 24f) }
            val h = code.height + tags.height + text.height + (drive?.let { it.height + 3f } ?: 0f) + 18f
            Block(h + 5f) { c, y ->
                c.drawRoundRect(RectF(MARGIN + 9f, y, MARGIN + WIDTH, y + h), 6f, 6f, fill(PANEL))
                c.drawRoundRect(RectF(MARGIN + 9f, y, MARGIN + 12f, y + h), 1.5f, 1.5f, fill(r.severity.color()))
                var at = y + 7f
                for (l in listOfNotNull(code, tags, text)) { l.at(c, MARGIN + 20f, at); at += l.height + 1f }
                drive?.at(c, MARGIN + 20f, at + 2f)
            }
        }
    }

    /** Splits the blocks over pages; a heading always stays with the row after it. */
    private fun paginate(): List<List<Block>> {
        val pages = mutableListOf<MutableList<Block>>(mutableListOf())
        var y = TOP
        val all = blocks()
        for ((i, b) in all.withIndex()) {
            val need = b.height + if (b.keepWithNext) all.getOrNull(i + 1)?.height ?: 0f else 0f
            if (y + need > BOTTOM && pages.last().isNotEmpty()) {
                pages += mutableListOf<Block>()
                y = TOP
            }
            pages.last() += b
            y += b.height
        }
        return pages
    }

    private val pages by lazy { paginate() }

    val pageCount: Int get() = pages.size

    fun drawPage(c: Canvas, index: Int) {
        c.drawColor(0xFFFFFFFF.toInt())
        c.drawRect(0f, 0f, PAGE_W, 62f, fill(NAVY))
        logo?.let { c.drawBitmap(it, null, RectF(MARGIN, 11f, MARGIN + 40f, 51f), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)) }
        layout("Check OBD", paint(15f, 0xFFFFFFFF.toInt(), bold = true), 200f).at(c, MARGIN + 50f, 13f)
        layout("Диагностичен отчет", paint(9.5f, 0xFFB9C6E6.toInt()), 200f).at(c, MARGIN + 50f, 33f)
        val right = TextPaint(paint(10f, 0xFFFFFFFF.toInt(), bold = true)).apply { textAlign = Paint.Align.RIGHT }
        c.drawText(ellipsize(report.car, right, 230f), PAGE_W - MARGIN, 27f, right)
        c.drawText(report.dateText, PAGE_W - MARGIN, 43f, paint(9.5f, 0xFFB9C6E6.toInt()).apply { textAlign = Paint.Align.RIGHT })

        var y = TOP
        for (b in pages[index]) { b.draw(c, y); y += b.height }

        val foot = paint(8.5f, GREY)
        c.drawText("Създаден с Check OBD", MARGIN, PAGE_H - 22f, foot)
        c.drawText("Страница ${index + 1} от $pageCount", PAGE_W - MARGIN, PAGE_H - 22f, TextPaint(foot).apply { textAlign = Paint.Align.RIGHT })
    }

    private fun ellipsize(s: String, p: TextPaint, width: Float) =
        android.text.TextUtils.ellipsize(s, p, width, android.text.TextUtils.TruncateAt.END).toString()

    fun write(file: File) {
        file.parentFile?.mkdirs()
        val doc = PdfDocument()
        try {
            for (i in 0 until pageCount) {
                val page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W.toInt(), PAGE_H.toInt(), i + 1).create())
                drawPage(page.canvas, i)
                doc.finishPage(page)
            }
            file.outputStream().use { doc.writeTo(it) }
        } finally {
            doc.close()
        }
    }

    companion object {
        /** A4 in points. */
        const val PAGE_W = 595f
        const val PAGE_H = 842f
        private const val MARGIN = 36f
        private const val WIDTH = PAGE_W - 2 * MARGIN
        private const val KEY_WIDTH = 150f
        private const val TOP = 80f
        private const val BOTTOM = PAGE_H - 44f

        private const val NAVY = 0xFF14224A.toInt()
        private const val INK = 0xFF1A2238.toInt()
        private const val GREY = 0xFF66708A.toInt()
        private const val LINE = 0xFFE3E8F2.toInt()
        private const val PANEL = 0xFFF5F7FB.toInt()
        private const val GREEN = 0xFF1C8A47.toInt()
        private const val AMBER = 0xFFB06A00.toInt()
        private const val RED = 0xFFC62839.toInt()
        private const val BLUE = 0xFF2D66D2.toInt()
    }
}
