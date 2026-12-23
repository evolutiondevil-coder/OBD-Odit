package com.odit.obd

import android.app.NotificationManager
import android.app.job.JobScheduler
import android.content.Context
import com.odit.obd.garage.CarRecord
import com.odit.obd.garage.DeadlineKind
import com.odit.obd.garage.Deadlines
import com.odit.obd.garage.Garage
import com.odit.obd.garage.ServicePlan
import com.odit.obd.obd.Pids
import com.odit.obd.remind.ReminderJob
import com.odit.obd.remind.Reminders
import com.odit.obd.ui.AxisScale
import com.odit.obd.ui.LiveRecording
import com.odit.obd.ui.LiveSeries
import com.odit.obd.ui.localDay
import com.odit.obd.ui.tidy
import com.odit.obd.ui.utcDay
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import java.io.File
import java.util.Calendar
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
class SmallPartsTest {

    private val zone = TimeZone.getDefault()

    @After
    fun restoreZone() = TimeZone.setDefault(zone)

    // ------------------------------------------------------------ chart axis

    @Test
    fun axisHasRoundNumbersAndHoldsAllValues() {
        for ((lo, hi) in listOf(0.0 to 0.0, 812.0 to 858.0, -40.0 to 215.0, 12.4 to 14.3, 0.0 to 6500.0, 88.0 to 88.0, 0.1 to 0.9, -12.5 to -3.1, 99.9 to 100.0)) {
            val a = AxisScale.of(lo, hi)
            assertTrue("$lo..$hi: ${a.bottom}..${a.top}", a.bottom <= lo + 1e-9 && a.top >= hi - 1e-9)
            assertTrue("$lo..$hi: ${a.ticks}", a.ticks.size in 2..7)
            assertEquals(a.top, a.ticks.last(), a.step / 100)
            val lead = a.step / Math.pow(10.0, Math.floor(Math.log10(a.step) + 1e-9))
            assertTrue("$lo..$hi step ${a.step}", listOf(1.0, 2.0, 5.0, 10.0).any { Math.abs(it - lead) < 1e-6 })
        }
        assertEquals(listOf(800.0, 820.0, 840.0, 860.0), AxisScale.of(812.0, 858.0).ticks)
        assertEquals(0, AxisScale.decimals(10.0))
        assertEquals(1, AxisScale.decimals(0.5))
        assertEquals(2, AxisScale.decimals(0.02))
        // A value that never goes below zero gets no negative axis.
        assertEquals(0.0, AxisScale.of(0.0, 0.0).bottom, 1e-9)
    }

    // -------------------------------------------------------------- live data

    @Test
    fun seriesKeepsRangeAndFiveMinutes() {
        val s = LiveSeries(Pids.all[0x0C]!!)
        for (i in 0..400) s.add(i * 1000L, 800.0 + i)
        assertEquals(800.0, s.min!!, 0.0)
        assertEquals(1200.0, s.max!!, 0.0)
        assertEquals(301, s.points.size)
        s.add(401_000, null)
        assertTrue(s.missing)
        assertEquals("the last value stays", 1200.0, s.value!!, 0.0)
        s.resetRange()
        assertEquals(1200.0, s.min!!, 0.0)
    }

    @Test
    fun recordingIsATableForExcel() {
        val r = LiveRecording(listOf(Pids.all[0x0C]!!, Pids.all[0x0D]!!), startedMs = 1_000)
        r.add(1_500, mapOf(0x0C to 1234.5, 0x0D to null))
        val lines = r.csv().split("\r\n")
        assertTrue(lines[0], lines[0].startsWith("\uFEFFВреме (с);"))
        assertEquals("0,50;1234,5;", lines[1])
    }

    // ----------------------------------------------------------- calendar days

    /** The calendar gives midnight in UTC: in every time zone the same day must come out. */
    @Test
    fun calendarDaysSurviveTimeZones() {
        for (id in listOf("Europe/Sofia", "UTC", "America/Los_Angeles", "Pacific/Auckland", "Asia/Kolkata")) {
            TimeZone.setDefault(TimeZone.getTimeZone(id))
            for ((month, dayOfMonth) in listOf(Calendar.MARCH to 29, Calendar.OCTOBER to 25, Calendar.JANUARY to 1, Calendar.DECEMBER to 31)) {
                val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { clear(); set(2026, month, dayOfMonth) }.timeInMillis
                val local = localDay(utc)
                val c = Calendar.getInstance().apply { timeInMillis = local }
                assertEquals(id, dayOfMonth, c.get(Calendar.DAY_OF_MONTH))
                assertEquals(id, month, c.get(Calendar.MONTH))
                assertEquals(id, utc, utcDay(local))
            }
        }
    }

    // --------------------------------------------------------------- reminders

    @Test
    fun reminderStages() {
        assertNull(Reminders.stage(15))
        assertEquals("d14", Reminders.stage(14))
        assertEquals("d14", Reminders.stage(8))
        assertEquals("d7", Reminders.stage(7))
        assertEquals("d3", Reminders.stage(2))
        assertEquals("d1", Reminders.stage(1))
        assertEquals("today", Reminders.stage(0))
        assertEquals("late0", Reminders.stage(-7))
        assertEquals("late1", Reminders.stage(-8))
    }

    @Test
    fun notificationIsShownOncePerStageAndNotAtNight() {
        val app: Context = RuntimeEnvironment.getApplication()
        val noon = Calendar.getInstance().apply { set(2026, Calendar.MAY, 10, 12, 0, 0) }.timeInMillis
        val dates = Deadlines().with(DeadlineKind.INSURANCE, ServicePlan.addDays(noon, 6)).with(DeadlineKind.INSPECTION, ServicePlan.addDays(noon, 90))
        Garage(File(app.filesDir, "garage")).save(CarRecord("vin-X", null, null, null, title = "Клио", deadlines = dates))
        val shown = shadowOf(app.getSystemService(NotificationManager::class.java))

        assertTrue(ReminderJob.check(app, noon + 14 * 3600_000L).isEmpty()) // 2 at night
        val first = ReminderJob.check(app, noon)
        assertEquals(1, first.size)
        assertEquals("Гражданска отговорност", first[0].title)
        assertEquals("Клио: остават 6 дни", first[0].text.replace('\u00A0', ' '))
        assertEquals(1, shown.allNotifications.size)
        assertTrue("the same day again", ReminderJob.check(app, noon + 3 * 3600_000L).isEmpty())
        assertEquals("three days before", 1, ReminderJob.check(app, ServicePlan.addDays(noon, 3)).size)

        app.getSharedPreferences("odit", Context.MODE_PRIVATE).edit().putBoolean(ReminderJob.PREF_ON, false).commit()
        assertTrue(ReminderJob.check(app, ServicePlan.addDays(noon, 5)).isEmpty())
    }

    /** The phone may choose the night for a daily job, so the check has to run several times a day. */
    @Test
    fun reminderJobRunsSeveralTimesADay() {
        val app: Context = RuntimeEnvironment.getApplication()
        val jobs = app.getSystemService(JobScheduler::class.java)
        ReminderJob.schedule(app, true)
        assertTrue(jobs.allPendingJobs.single().intervalMillis <= 8 * 3600_000L)
        ReminderJob.schedule(app, false)
        assertTrue(jobs.allPendingJobs.isEmpty())
    }

    // -------------------------------------------------------------------- text

    @Test
    fun shortWordsStayWithTheNextOne() {
        assertEquals("модула, в\u00A06 от тях", "модула, в 6 от тях".tidy())
        assertEquals("15\u00A0с след", "15 с след".tidy())
        assertEquals("Акумулатор и\u00A0двигател", "Акумулатор и двигател".tidy())
    }
}
