package com.odit.obd

import android.graphics.Bitmap
import android.graphics.Canvas
import com.odit.obd.check.Battery
import com.odit.obd.check.BatteryLevel
import com.odit.obd.check.BatteryTest
import com.odit.obd.check.HealthResult
import com.odit.obd.check.Verdict
import com.odit.obd.garage.CarRecord
import com.odit.obd.garage.DeadlineKind
import com.odit.obd.garage.Deadlines
import com.odit.obd.garage.Garage
import com.odit.obd.garage.ServiceLevel
import com.odit.obd.garage.ServicePlan
import com.odit.obd.obd.Dtc
import com.odit.obd.obd.DtcKind
import com.odit.obd.obd.EcuDtc
import com.odit.obd.obd.Readiness
import com.odit.obd.report.Report
import com.odit.obd.report.ReportPdf
import com.odit.obd.uds.DiagType
import com.odit.obd.uds.FoundModule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CheckTest {

    private val now = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 23, 10, 0, 0) }.timeInMillis
    private val clean = Readiness.decode(0x00, 0x07, 0x65, 0x00)

    private fun obd(code: String, kind: DtcKind = DtcKind.STORED) = EcuDtc("7E8", Dtc(code, kind))
    private fun module(name: String, vararg codes: Dtc, error: String? = null) =
        FoundModule(0x743, 0x763, false, "763", name, null, DiagType.UDS, codes.toList(), error)

    @Test
    fun verdictFollowsTheWorstCode() {
        fun verdict(vararg e: EcuDtc) = HealthResult(now, 12.4, false, e.toList(), readiness = clean).verdict
        assertEquals(Verdict.GOOD, verdict())
        assertEquals(Verdict.ATTENTION, verdict(obd("P0455")))
        assertEquals(Verdict.SERIOUS, verdict(obd("P0455"), obd("P0301")))
        assertEquals(Verdict.STOP, verdict(obd("P0301"), obd("P0217")))
        // A manufacturer code cannot be judged, but it is still something to look at.
        assertEquals(Verdict.ATTENTION, verdict(obd("P1570")))
    }

    /** What was not read must never look fine. */
    @Test
    fun unreadPartsAreNotGood() {
        assertEquals(Verdict.INCOMPLETE, HealthResult(now, 12.4, false, engine = null, engineError = "Колата не отговори").verdict)
        assertTrue(HealthResult(now, engine = null).summary.contains("не можаха"))
    }

    @Test
    fun codesInHistoryDoNotRaiseTheAlarm() {
        val r = HealthResult(now, 12.4, false, emptyList(), readiness = clean, modules = listOf(module("Табло", Dtc("U0100", DtcKind.HISTORY))))
        assertEquals(Verdict.GOOD, r.verdict)
        assertEquals(1, r.codes.size)
    }

    @Test
    fun theSameFaultFromTwoSourcesCountsOnce() {
        val r = HealthResult(
            now, engine = listOf(obd("P0301", DtcKind.PENDING)),
            modules = listOf(module("Двигател", Dtc("P0301", DtcKind.ACTIVE, ftb = 0))),
        )
        assertEquals(1, r.codes.size)
        assertEquals(DtcKind.ACTIVE, r.codes.single().kind)
    }

    @Test
    fun aNewCheckIsComparedWithTheLast() {
        val r = HealthResult(now, engine = listOf(obd("P0301"), obd("P0420")))
        val (new, gone) = r.changes(listOf("P0420", "P0171"))
        assertEquals(listOf("P0301"), new)
        assertEquals(listOf("P0171"), gone)
    }

    // ---------------------------------------------------------------- battery

    @Test
    fun voltageIsJudgedByWhetherTheEngineRuns() {
        assertEquals(BatteryLevel.GOOD, Battery.judge(12.4, false).level)
        // The Golf and the Honda of the logs with the ignition on.
        assertEquals(BatteryLevel.WEAK, Battery.judge(11.9, false).level)
        assertEquals(BatteryLevel.BAD, Battery.judge(11.2, false).level)
        assertEquals(BatteryLevel.GOOD, Battery.judge(14.1, true).level)
        assertEquals(BatteryLevel.BAD, Battery.judge(12.2, true).level)
        assertEquals(BatteryLevel.BAD, Battery.judge(15.6, true).level)
        assertEquals(BatteryLevel.GOOD, Battery.judge(13.9, null).level)
    }

    @Test
    fun batteryTestTellsRestCrankingAndChargingApart() {
        val t = BatteryTest()
        repeat(8) { t.add(12.5) }
        for (v in listOf(11.9, 10.4, 10.1, 10.9, 12.4)) t.add(v)
        repeat(8) { t.add(14.2) }
        assertEquals(12.5, t.rest!!, 0.01)
        assertEquals(10.1, t.lowest!!, 0.01)
        assertEquals(14.2, t.charging!!, 0.01)
        assertEquals(3, t.results.size)
        assertTrue(t.results.all { it.state.level == BatteryLevel.GOOD })
    }

    @Test
    fun batteryTestWithAWeakBatteryAndNoCharging() {
        val t = BatteryTest()
        repeat(6) { t.add(12.2) }
        for (v in listOf(9.0, 8.1, 8.8)) t.add(v)
        assertEquals(BatteryTest.Phase.CRANKING, t.phase)
        assertEquals(BatteryLevel.BAD, t.results.last().state.level)
        // It did not start: a new attempt can be measured.
        t.add(12.1)
        assertEquals(BatteryTest.Phase.REST, t.phase)
        assertNull(t.charging)
    }

    /** The engine turns but the alternator is dead: only the engine speed can tell. */
    @Test
    fun batteryTestFindsAnAlternatorThatDoesNotCharge() {
        val t = BatteryTest()
        repeat(6) { t.add(12.4, if (it == 5) false else null) }
        for (v in listOf(10.4, 10.2, 12.2)) t.add(v)
        assertEquals(BatteryTest.Phase.REST, t.phase)
        t.add(12.1, true)
        repeat(8) { t.add(12.1) }
        assertEquals(BatteryTest.Phase.CHARGING, t.phase)
        assertEquals(BatteryLevel.BAD, t.results.last().state.level)
        assertTrue(t.results.last().state.text, "Няма зареждане" in t.results.last().state.text)
    }

    /** Opened with the engine running, then switched off: the readings do not mix. */
    @Test
    fun batteryTestWithTheEngineSwitchedOff() {
        val t = BatteryTest()
        repeat(6) { t.add(14.2) }
        repeat(8) { t.add(12.5) }
        assertEquals(BatteryTest.Phase.REST, t.phase)
        assertEquals(14.2, t.charging!!, 0.01)
        assertEquals(12.5, t.rest!!, 0.01)

        val short = BatteryTest()
        short.add(14.1)
        repeat(8) { short.add(12.6) }
        assertNull(short.charging)
        assertEquals(1, short.results.size)
    }

    // -------------------------------------------------------------- deadlines

    @Test
    fun deadlinesAreSortedAndKept() {
        val d = Deadlines()
            .with(DeadlineKind.INSPECTION, ServicePlan.addDays(now, 40))
            .with(DeadlineKind.INSURANCE, ServicePlan.addDays(now, 5))
            .with(DeadlineKind.VIGNETTE, ServicePlan.addDays(now, -2))
        assertEquals(listOf(DeadlineKind.VIGNETTE, DeadlineKind.INSURANCE, DeadlineKind.INSPECTION), d.all(now).map { it.kind })
        assertEquals(listOf(ServiceLevel.OVERDUE, ServiceLevel.SOON, ServiceLevel.OK), d.all(now).map { it.level })
        assertEquals(2, d.due(now).size)
        val c = CarRecord("vin-X", "X", null, null, deadlines = d)
        assertEquals(d, Garage.fromJson(Garage.toJson(c)).deadlines)
        assertTrue(d.with(DeadlineKind.VIGNETTE, null).dates.keys.none { it == DeadlineKind.VIGNETTE })
    }

    // ----------------------------------------------------------------- report

    private fun input(modules: Int = 3) = Report.Companion.Input(
        car = "Renault Clio IV 2013", time = now, vin = "VF1AAAAAAAAAAAAAA", protocol = "ISO 15765-4 CAN", adapter = "ELM327 v1.4b",
        odometer = "123 456 км",
        check = HealthResult(
            now, 11.8, false, listOf(obd("P0301"), obd("P0380", DtcKind.PENDING)), readiness = Readiness.decode(0x81, 0x07, 0x65, 0x24),
            modules = List(modules) { i ->
                if (i % 2 == 0) module("Модул номер $i", Dtc("C0035", DtcKind.STORED, ftb = 0x13), Dtc("U0121", DtcKind.HISTORY)) else module("Модул номер $i")
            },
        ),
        service = listOf("Обслужване" to "след 5 000 км"),
    )

    @Test
    fun textReportSaysWhatWasRead() {
        val t = Report.of(input()).toText()
        for (part in listOf("Renault Clio IV", "НУЖЕН Е СЕРВИЗ", "P0301", "катализатора", "C0035-13", "няма грешки", "11,8 V", "свети", "след 5 000 км")) {
            assertTrue("$part липсва в:\n$t", part in t)
        }
        val empty = Report.of(Report.Companion.Input("Кола", now, null, null, null)).toText()
        assertTrue("Не са четени" in empty)
        assertFalse("Няма грешки" in empty)
    }

    @Test
    fun pdfReportFillsAsManyPagesAsNeeded() {
        val app = RuntimeEnvironment.getApplication()
        val short = ReportPdf(app, Report.of(input(1)))
        val long = ReportPdf(app, Report.of(input(24)))
        assertTrue(long.pageCount > short.pageCount)
        val dir = File("build/screenshots").apply { mkdirs() }
        for (i in 0 until minOf(2, long.pageCount)) {
            val bmp = Bitmap.createBitmap(1190, 1684, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp).apply { scale(2f, 2f) }
            long.drawPage(c, i)
            File(dir, "60_report_page${i + 1}.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
