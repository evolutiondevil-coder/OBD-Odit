package com.odit.obd.garage

import org.json.JSONObject

/** Dates every car owner has to keep in mind. */
enum class DeadlineKind(val title: String, val hint: String) {
    INSPECTION("Технически преглед (ГТП)", "Валиден до датата на стикера"),
    INSURANCE("Гражданска отговорност", "Край на полицата или следваща вноска"),
    VIGNETTE("Винетка", "Край на валидността"),
    CASCO("Каско", "Край на полицата или следваща вноска"),
}

data class DueDate(val kind: DeadlineKind, val date: Long, val daysLeft: Int) {
    val level: ServiceLevel
        get() = when {
            daysLeft < 0 -> ServiceLevel.OVERDUE
            daysLeft <= SOON_DAYS -> ServiceLevel.SOON
            else -> ServiceLevel.OK
        }

    companion object {
        const val SOON_DAYS = 14
    }
}

/** The dates of one car: valid through the whole day given. */
data class Deadlines(val dates: Map<DeadlineKind, Long> = emptyMap()) {

    fun with(kind: DeadlineKind, date: Long?): Deadlines =
        Deadlines(if (date == null) dates - kind else dates + (kind to date))

    /** All dates, the nearest first. */
    fun all(now: Long = System.currentTimeMillis()): List<DueDate> =
        dates.map { (k, d) -> DueDate(k, d, ServicePlan.daysBetween(now, d)) }.sortedBy { it.daysLeft }

    /** Those that need attention now. */
    fun due(now: Long = System.currentTimeMillis()): List<DueDate> = all(now).filter { it.level != ServiceLevel.OK }

    companion object {
        fun toJson(d: Deadlines) = JSONObject().apply { for ((k, v) in d.dates) put(k.name, v) }

        fun fromJson(o: JSONObject): Deadlines = Deadlines(
            DeadlineKind.entries.filter { o.has(it.name) }.associateWith { o.getLong(it.name) },
        )
    }
}

/** "остават 12 дни", "изтича днес", "изтекла преди 3 дни". */
fun daysLeftText(days: Int): String = when {
    days < -1 -> "изтекъл срок преди ${-days} дни"
    days == -1 -> "изтекъл срок вчера"
    days == 0 -> "изтича днес"
    days == 1 -> "изтича утре"
    else -> "остават $days дни"
}
