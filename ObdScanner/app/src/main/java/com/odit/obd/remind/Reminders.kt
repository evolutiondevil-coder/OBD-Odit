package com.odit.obd.remind

import com.odit.obd.garage.CarRecord
import com.odit.obd.garage.ServiceLevel
import com.odit.obd.garage.daysLeftText

/** One notification: [key] names the thing, [stage] changes when it is worth telling again. */
data class Reminder(val key: String, val stage: String, val title: String, val text: String)

/** Decides what to remind of. Knows nothing of Android, so that it can be tested. */
object Reminders {

    /** Days before the date on which the user is told; after it, once a week. */
    private val STEPS = listOf(1, 3, 7, 14)

    fun all(cars: List<CarRecord>, now: Long, nameOf: (CarRecord) -> String, serviceText: (CarRecord) -> String): List<Reminder> = cars.flatMap { c ->
        val name = nameOf(c)
        val dates = c.deadlines.all(now).mapNotNull { d ->
            stage(d.daysLeft)?.let { st -> Reminder("${c.id}:${d.kind.name}", "${d.date}:$st", d.kind.title, "$name: ${daysLeftText(d.daysLeft)}") }
        }
        val status = c.service.status(now)
        val service = if (status.level == ServiceLevel.SOON || status.level == ServiceLevel.OVERDUE) {
            // By date like the others; by km there are only two stages, soon and due.
            val st = status.daysLeft?.let { stage(it) } ?: status.level.name
            Reminder("${c.id}:SERVICE", "${c.service.nextKm}/${c.service.nextDate}:$st", "Обслужване", "$name: ${serviceText(c)}")
        } else {
            null
        }
        dates + listOfNotNull(service)
    }

    /** Those the user has not been told at this stage. [sent] = what was told last, by key. */
    fun due(all: List<Reminder>, sent: Map<String, String>): List<Reminder> = all.filter { sent[it.key] != it.stage }

    /** Null while the date is far; else a name of the stage. */
    internal fun stage(daysLeft: Int): String? = when {
        daysLeft < 0 -> "late" + (-daysLeft - 1) / 7
        daysLeft == 0 -> "today"
        else -> STEPS.firstOrNull { daysLeft <= it }?.let { "d$it" }
    }
}
