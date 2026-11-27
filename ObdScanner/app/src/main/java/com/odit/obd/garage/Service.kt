package com.odit.obd.garage

import org.json.JSONObject
import java.util.Calendar
import kotlin.math.roundToInt

/** Where the odometer value of the app comes from. */
enum class OdoSource {
    /** The car reports its odometer over OBD (PID A6, newer cars only). */
    CAR,

    /** Typed by the user, then moved on with the distance the engine control unit counts (PID 31). */
    ESTIMATE,

    /** Typed by the user. */
    USER,
}

/**
 * The service reminder of one car, kept by the app. The car's own service counter lives in the
 * instrument cluster and cannot be read or reset with standard OBD; the app keeps a reminder next to it.
 */
data class ServicePlan(
    val intervalKm: Int = 15_000,
    val intervalMonths: Int = 12,
    /** Odometer and date of the last service. */
    val lastKm: Int? = null,
    val lastDate: Long? = null,
    /** What the cluster says when the user copies it ("Service in 30 days" / "in 1500 km"). It wins over the interval. */
    val dueKm: Int? = null,
    val dueDate: Long? = null,
    /** Last known odometer. */
    val odoKm: Int? = null,
    val odoDate: Long? = null,
    val odoSource: OdoSource? = null,
    /** PID 31 (km since the codes were cleared) when [odoKm] was taken; lets the app move the odometer on. */
    val counterKm: Int? = null,
) {
    /** Odometer at which the next service is due. */
    val nextKm: Int? get() = dueKm ?: lastKm?.let { it + intervalKm }

    /** Day on which the next service is due. */
    val nextDate: Long? get() = dueDate ?: lastDate?.let { addMonths(it, intervalMonths) }

    val isSet: Boolean get() = nextKm != null || nextDate != null

    fun status(now: Long = System.currentTimeMillis()): ServiceStatus {
        val kmLeft = nextKm?.let { n -> odoKm?.let { n - it } }
        val daysLeft = nextDate?.let { daysBetween(now, it) }
        val level = when {
            !isSet -> ServiceLevel.NOT_SET
            (kmLeft != null && kmLeft <= 0) || (daysLeft != null && daysLeft <= 0) -> ServiceLevel.OVERDUE
            (kmLeft != null && kmLeft <= SOON_KM) || (daysLeft != null && daysLeft <= SOON_DAYS) -> ServiceLevel.SOON
            else -> ServiceLevel.OK
        }
        return ServiceStatus(level, kmLeft, daysLeft)
    }

    /**
     * The service was done today at [km] (or at the last known odometer): the cluster's message no longer
     * applies. A typed [km] is also the odometer now; [counter] is the engine's km counter at this moment
     * (null when not connected: the next connection only takes a new starting point).
     */
    fun done(km: Int?, counter: Int?, now: Long = System.currentTimeMillis()): ServicePlan = copy(
        lastKm = km ?: odoKm,
        lastDate = now,
        dueKm = null,
        dueDate = null,
    ).let { p -> if (km != null && km != odoKm) p.withOdometer(km, OdoSource.USER, now, counter) else p }

    fun withOdometer(km: Int, source: OdoSource, now: Long = System.currentTimeMillis(), counter: Int? = counterKm): ServicePlan =
        copy(odoKm = km, odoDate = now, odoSource = source, counterKm = counter)

    /**
     * Takes what the car reported on connecting: its odometer when it has one, otherwise the distance
     * counted by the engine control unit since the codes were last cleared, which moves a typed odometer on.
     */
    fun fromCar(odometer: Double?, counter: Int?, now: Long = System.currentTimeMillis()): ServicePlan {
        if (odometer != null && odometer > 0) return withOdometer(odometer.roundToInt(), OdoSource.CAR, now, counter)
        if (counter == null) return this
        val base = odoKm ?: return copy(counterKm = counter)
        val before = counterKm ?: return copy(counterKm = counter)
        // The counter starts again from 0 when codes are cleared (by any tool): then only a new baseline.
        if (counter < before) return copy(counterKm = counter)
        val moved = counter - before
        if (moved == 0) return this
        return copy(odoKm = base + moved, odoDate = now, odoSource = if (odoSource == OdoSource.CAR) OdoSource.CAR else OdoSource.ESTIMATE, counterKm = counter)
    }

    companion object {
        const val SOON_KM = 1_000
        const val SOON_DAYS = 30
        private const val DAY = 24L * 60 * 60 * 1000

        fun addMonths(time: Long, months: Int): Long = Calendar.getInstance().apply {
            timeInMillis = time
            add(Calendar.MONTH, months)
        }.timeInMillis

        fun addDays(time: Long, days: Int): Long = time + days * DAY

        /** Whole days from [from] to [to], counted by calendar day. */
        fun daysBetween(from: Long, to: Long): Int {
            fun dayStart(t: Long) = Calendar.getInstance().apply {
                timeInMillis = t
                set(Calendar.HOUR_OF_DAY, 12); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            return ((dayStart(to) - dayStart(from)).toDouble() / DAY).roundToInt()
        }

        fun toJson(p: ServicePlan): JSONObject = JSONObject().apply {
            put("intervalKm", p.intervalKm)
            put("intervalMonths", p.intervalMonths)
            p.lastKm?.let { put("lastKm", it) }
            p.lastDate?.let { put("lastDate", it) }
            p.dueKm?.let { put("dueKm", it) }
            p.dueDate?.let { put("dueDate", it) }
            p.odoKm?.let { put("odoKm", it) }
            p.odoDate?.let { put("odoDate", it) }
            p.odoSource?.let { put("odoSource", it.name) }
            p.counterKm?.let { put("counterKm", it) }
        }

        fun fromJson(o: JSONObject): ServicePlan {
            fun int(k: String) = if (o.has(k) && !o.isNull(k)) o.getInt(k) else null
            fun long(k: String) = if (o.has(k) && !o.isNull(k)) o.getLong(k) else null
            return ServicePlan(
                intervalKm = o.optInt("intervalKm", 15_000),
                intervalMonths = o.optInt("intervalMonths", 12),
                lastKm = int("lastKm"),
                lastDate = long("lastDate"),
                dueKm = int("dueKm"),
                dueDate = long("dueDate"),
                odoKm = int("odoKm"),
                odoDate = long("odoDate"),
                odoSource = o.optString("odoSource").takeIf { it.isNotEmpty() }?.let { s -> runCatching { OdoSource.valueOf(s) }.getOrNull() },
                counterKm = int("counterKm"),
            )
        }
    }
}

enum class ServiceLevel { NOT_SET, OK, SOON, OVERDUE }

/** How far the next service is. [kmLeft] is null while the odometer is unknown. */
data class ServiceStatus(val level: ServiceLevel, val kmLeft: Int?, val daysLeft: Int?)
