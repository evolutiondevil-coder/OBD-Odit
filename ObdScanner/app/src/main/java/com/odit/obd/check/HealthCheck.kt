package com.odit.obd.check

import com.odit.obd.obd.Dtc
import com.odit.obd.obd.DtcAdvisor
import com.odit.obd.obd.DtcKind
import com.odit.obd.obd.EcuDtc
import com.odit.obd.obd.Readiness
import com.odit.obd.obd.Severity
import com.odit.obd.uds.FoundModule

/** The parts of the full check, in the order they run. */
enum class CheckStep(val title: String) {
    BATTERY("Акумулатор"),
    ENGINE("Двигател"),
    READINESS("Готовност"),
    MODULES("Модули"),
}

enum class Verdict(val title: String) {
    GOOD("Колата е наред"),
    ATTENTION("Има какво да се провери"),
    SERIOUS("Нужен е сервиз"),
    STOP("Не карайте с тази грешка"),

    /** Nothing bad was read, but not everything could be read. */
    INCOMPLETE("Проверката не е пълна"),
}

/** What the full check found. A part that could not be read is null, never "fine". */
data class HealthResult(
    val time: Long,
    val voltage: Double? = null,
    val engineRunning: Boolean? = null,
    /** Codes of the engine and gearbox over OBD2 (stored, pending, permanent), or null when not read. */
    val engine: List<EcuDtc>? = null,
    val engineError: String? = null,
    val readiness: Readiness? = null,
    val modules: List<FoundModule>? = null,
    /** Why the modules were left out (old car on the K-line, scan stopped...). */
    val modulesNote: String? = null,
) {
    val battery: BatteryState? get() = voltage?.let { Battery.judge(it, engineRunning) }

    /** Every code once: the same fault often shows both over OBD2 and in the engine's own list. */
    val codes: List<Dtc>
        get() = (engine.orEmpty().map { it.dtc } + modules.orEmpty().flatMap { it.dtcs })
            .groupBy { it.code }.values.map { same -> same.minBy { ORDER.indexOf(it.kind) } }

    /** Codes that speak of a fault now, not only of one in the past. */
    val current: List<Dtc> get() = codes.filter { it.kind != DtcKind.HISTORY }

    val worst: Severity get() = current.maxOfOrNull { DtcAdvisor.severityOf(it) } ?: Severity.UNKNOWN

    val verdict: Verdict
        get() = when {
            current.isNotEmpty() && worst == Severity.STOP -> Verdict.STOP
            current.isNotEmpty() && worst == Severity.HIGH -> Verdict.SERIOUS
            current.isNotEmpty() || readiness?.milOn == true || battery?.level == BatteryLevel.BAD -> Verdict.ATTENTION
            engine == null -> Verdict.INCOMPLETE
            else -> Verdict.GOOD
        }

    /** The one sentence under the verdict. */
    val summary: String
        get() {
            val faulty = modules.orEmpty().count { it.dtcs.isNotEmpty() }
            val parts = mutableListOf<String>()
            parts += when (codes.size) {
                0 -> if (engine != null) "Няма прочетени грешки" else "Грешките на двигателя не можаха да се прочетат"
                1 -> "1 грешка"
                else -> "${codes.size} грешки"
            }
            if (modules != null) {
                parts += if (modules.size == 1) "проверен е 1 модул" else "проверени са ${modules.size} модула"
                if (faulty > 0) parts += if (faulty == 1) "в 1 от тях има грешки" else "в $faulty от тях има грешки"
            }
            return parts.joinToString(", ") + "."
        }

    /** What to do next, most important first. */
    val advice: List<String>
        get() {
            val out = mutableListOf<String>()
            current.filter { DtcAdvisor.severityOf(it) >= Severity.HIGH }
                .sortedByDescending { DtcAdvisor.severityOf(it) }.take(2)
                .forEach { d -> DtcAdvisor.adviceFor(d)?.let { out += "${d.code}: ${it.drive}" } }
            battery?.let { if (it.level != BatteryLevel.GOOD) out += it.text + "." }
            if (readiness?.milOn == true && codes.isEmpty()) {
                out += "Лампата на двигателя свети, но колата не даде код. Повторете проверката с включено запалване."
            }
            readiness?.incomplete?.size?.takeIf { it > 0 }?.let { n ->
                out += "Преди ГТП: ${if (n == 1) "1 монитор още не е готов" else "$n монитора още не са готови"} (покарайте няколко дни и в града, и извън него)."
            }
            return out
        }

    /** Compared with the codes of an earlier check: what is new and what is gone. */
    fun changes(previous: List<String>): Pair<List<String>, List<String>> {
        val now = codes.map { it.displayCode }
        return now.filter { it !in previous } to previous.filter { it !in now }
    }

    private companion object {
        /** Which entry of the same code tells most. */
        val ORDER = listOf(DtcKind.ACTIVE, DtcKind.STORED, DtcKind.PERMANENT, DtcKind.PENDING, DtcKind.HISTORY)
    }
}
