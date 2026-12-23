package com.odit.obd.report

import com.odit.obd.check.BatteryLevel
import com.odit.obd.check.HealthResult
import com.odit.obd.check.Verdict
import com.odit.obd.obd.Dtc
import com.odit.obd.obd.DtcAdvisor
import com.odit.obd.obd.DtcKind
import com.odit.obd.obd.EcuDtc
import com.odit.obd.obd.ObdSession
import com.odit.obd.obd.Readiness
import com.odit.obd.obd.Severity
import com.odit.obd.uds.FoundModule
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** How a line of the report is coloured. */
enum class Mark { GOOD, WARN, BAD, PLAIN }

sealed interface ReportRow {
    /** [heads] = the rows after it belong to it (a module and its codes): they stay on one page. */
    data class Pair(val key: String, val value: String, val mark: Mark = Mark.PLAIN, val heads: Boolean = false) : ReportRow

    /** A trouble code with its meaning and, when known, what to do. */
    data class Code(val code: String, val kind: String, val severity: Severity, val text: String, val drive: String?) : ReportRow

    data class Text(val text: String, val mark: Mark = Mark.PLAIN) : ReportRow
}

data class ReportSection(val title: String, val rows: List<ReportRow>)

/**
 * The diagnostic report of one car: built once, then shown as plain text (for a chat message) or drawn
 * as a PDF. Contains only what was read; a part that was not read is said to be so.
 */
data class Report(
    val car: String,
    val time: Long,
    val verdict: Verdict?,
    val summary: String?,
    val sections: List<ReportSection>,
) {
    val dateText: String get() = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.US).format(Date(time))

    fun toText(): String = buildString {
        appendLine("Check OBD — диагностичен отчет")
        appendLine("$car · $dateText")
        verdict?.let { appendLine(); appendLine(it.title.uppercase()) }
        summary?.let { appendLine(it) }
        for (s in sections) {
            appendLine()
            appendLine(s.title.uppercase())
            for (r in s.rows) when (r) {
                is ReportRow.Pair -> appendLine("  ${r.key}: ${r.value}")
                is ReportRow.Text -> appendLine("  ${r.text}")
                is ReportRow.Code -> {
                    appendLine("  ${r.code} [${r.kind}] ${r.text}")
                    r.drive?.let { appendLine("    → $it") }
                }
            }
        }
        appendLine()
        append(DISCLAIMER)
    }

    companion object {
        const val DISCLAIMER = "Отчетът показва какво съобщават компютрите на колата. Насоките са общи и не заместват преглед в сервиз."

        /** Everything the app knows right now. */
        data class Input(
            val car: String,
            val time: Long,
            val vin: String?,
            val protocol: String?,
            val adapter: String?,
            val odometer: String? = null,
            /** Result of the full check, when it was run. */
            val check: HealthResult? = null,
            /** Codes read on their own screens (used when there was no full check). */
            val engine: List<EcuDtc>? = null,
            val modules: List<FoundModule> = emptyList(),
            val readiness: Readiness? = null,
            val voltage: Double? = null,
            val service: List<kotlin.Pair<String, String>> = emptyList(),
        )

        fun of(i: Input): Report {
            val sections = mutableListOf<ReportSection>()
            sections += ReportSection(
                "Автомобил",
                listOfNotNull(
                    ReportRow.Pair("Марка и модел", i.car),
                    i.vin?.let { ReportRow.Pair("VIN", it) },
                    i.odometer?.let { ReportRow.Pair("Пробег", it) },
                    i.protocol?.let { ReportRow.Pair("Протокол", it) },
                    i.adapter?.let { ReportRow.Pair("Адаптер", it) },
                ),
            )
            i.check?.advice?.takeIf { it.isNotEmpty() }?.let { a ->
                sections += ReportSection("Препоръки", a.map { ReportRow.Text(it, if (i.check.verdict >= Verdict.SERIOUS && i.check.verdict != Verdict.INCOMPLETE) Mark.BAD else Mark.WARN) })
            }

            val engine = i.engine ?: i.check?.engine
            sections += ReportSection(
                "Грешки на двигателя (OBD2)",
                when {
                    engine == null -> listOf(ReportRow.Text(i.check?.engineError ?: "Не са четени.", Mark.WARN))
                    engine.isEmpty() -> listOf(ReportRow.Text("Няма грешки.", Mark.GOOD))
                    else -> engine.map { code(it.dtc, ObdSession.ecuName(it.ecu)) }
                },
            )

            val modules = i.modules.ifEmpty { i.check?.modules.orEmpty() }
            if (modules.isNotEmpty()) {
                val rows = mutableListOf<ReportRow>()
                val (faulty, clean) = modules.partition { it.dtcs.isNotEmpty() }
                for (m in faulty) {
                    rows += ReportRow.Pair(m.title, if (m.dtcs.size == 1) "1 грешка" else "${m.dtcs.size} грешки", if (m.dtcs.all { it.kind == DtcKind.HISTORY }) Mark.WARN else Mark.BAD, heads = true)
                    rows += m.dtcs.map { code(it, null) }
                }
                for (m in clean) {
                    rows += if (m.readError == null) ReportRow.Pair(m.title, "няма грешки", Mark.GOOD) else ReportRow.Pair(m.title, "не може да се прочете", Mark.WARN)
                }
                sections += ReportSection("Модули (${modules.size})", rows)
            } else {
                i.check?.modulesNote?.let { sections += ReportSection("Модули", listOf(ReportRow.Text(it, Mark.WARN))) }
            }

            val state = mutableListOf<ReportRow>()
            val readiness = i.readiness ?: i.check?.readiness
            readiness?.let { r ->
                state += ReportRow.Pair("Лампа на двигателя", if (r.milOn) "свети" else "не свети", if (r.milOn) Mark.BAD else Mark.GOOD)
                state += ReportRow.Pair(
                    "Монитори за ГТП",
                    if (r.incomplete.isEmpty()) "всички са готови" else "неготови: " + r.incomplete.joinToString { it.name },
                    if (r.incomplete.isEmpty()) Mark.GOOD else Mark.WARN,
                )
            }
            val voltage = i.check?.voltage ?: i.voltage
            voltage?.let { v ->
                val b = com.odit.obd.check.Battery.judge(v, i.check?.engineRunning)
                state += ReportRow.Pair(
                    "Напрежение", String.format(Locale("bg"), "%.1f V", v) + " — " + b.text.replaceFirstChar { it.lowercase() },
                    when (b.level) { BatteryLevel.GOOD -> Mark.GOOD; BatteryLevel.WEAK -> Mark.WARN; BatteryLevel.BAD -> Mark.BAD },
                )
            }
            if (state.isNotEmpty()) sections += ReportSection("Състояние", state)
            if (i.service.isNotEmpty()) sections += ReportSection("Обслужване и срокове", i.service.map { ReportRow.Pair(it.first, it.second) })
            return Report(i.car, i.time, i.check?.verdict, i.check?.summary, sections)
        }

        private fun code(d: Dtc, source: String?): ReportRow.Code {
            // A code only "in the history" is not a fault now: no urgency, no advice.
            val a = DtcAdvisor.adviceFor(d).takeIf { d.kind != DtcKind.HISTORY }
            val ftb = d.ftbDescription?.let { " ($it)" }.orEmpty()
            return ReportRow.Code(
                d.displayCode, listOfNotNull(d.kind.title, source).joinToString(", "), a?.severity ?: Severity.UNKNOWN,
                d.description + ftb, a?.drive,
            )
        }
    }
}
