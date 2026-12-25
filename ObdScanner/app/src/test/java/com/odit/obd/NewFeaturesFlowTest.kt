package com.odit.obd

import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.odit.obd.check.Verdict
import com.odit.obd.garage.CarRecord
import com.odit.obd.garage.DeadlineKind
import com.odit.obd.garage.Garage
import com.odit.obd.garage.ServicePlan
import com.odit.obd.sim.SimulatedElm
import com.odit.obd.ui.ConnState
import com.odit.obd.ui.Screen
import com.odit.obd.ui.tidy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** What came with version 3.0. */
class NewFeaturesFlowTest : UiTest() {

    private fun until(what: String, timeoutMs: Long = 120_000, ok: () -> Boolean) {
        var waited = 0L
        while (waited < timeoutMs) {
            if (ok()) return
            pump(100)
            waited += 100
        }
        throw AssertionError("Не се случи: $what")
    }

    @Test
    fun fullCheckGivesAVerdictAndComparesWithTheLastOne() {
        startDemo("Обикновен автомобил", online = false)
        click("Провери колата")
        waitForText("Проверявам колата")
        pump(1_500)
        shot("50_check_running")
        until("край на проверката") { !vm.check.running }
        val first = vm.check.result!!
        assertEquals(Verdict.SERIOUS, first.verdict) // P0301
        assertEquals(7, first.modules!!.size)
        assertTrue(vm.car!!.lastCheck()!!.codes.contains("P0301"))
        waitForText("Нужен е сервиз")
        shot("51_check_result")
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Провери отново"))
        shot("52_check_codes")

        // The codes are cleared, the next check says what is gone.
        tab("CAR")
        waitForText("Нужен е сервиз")
        clearFromHome()
        waitForText("Грешките са изтрити")
        assertNull(vm.check.result)
        back()
        tab("CHECK")
        waitForText("Предишна проверка")
        click("Започни проверката")
        until("край на втората проверка") { vm.check.result != null }
        waitForText("Вече ги няма")
        shot("53_check_after_clear")

        val text = vm.report().toText()
        assertTrue(text, "Volkswagen" in text && "Модули (7)".uppercase() in text)
    }

    @Test
    fun stoppedCheckLeavesNothingRunning() {
        startDemo("Обикновен автомобил", online = false)
        click("Провери колата")
        until("модули") { vm.modules.scanning }
        click("Спри")
        until("спиране") { vm.busy == null }
        assertFalse(vm.check.running)
        assertFalse(vm.modules.scanning)
        assertNull(vm.check.result)
        waitForText("Започни проверката")
    }

    @Test
    fun liveChartAndRecording() {
        startDemo("Обикновен автомобил", online = false)
        tab("LIVE")
        waitForText("об/мин")
        compose.onNodeWithText("Запис").performClick()
        pump(4_000)
        waitForText("Записва се")
        shot("54_live_recording")
        val rpm = vm.live.supported.first { it.pid == 0x0C }
        until("стойности") { vm.live.seriesOf(rpm).points.size > 10 }
        val csv = vm.finishRecording()!!
        assertTrue(csv.startsWith("\uFEFFВреме (с);"))
        assertTrue(csv.lines().size > 5)
        assertEquals(csv.lines()[0].count { it == ';' }, csv.lines()[1].count { it == ';' })

        compose.onNodeWithText(rpm.name.tidy()).performClick()
        waitForText("Най-ниска")
        assertEquals(Screen.CHART, vm.screen)
        val before = vm.live.seriesOf(rpm).version
        pump(12_000)
        assertTrue("данните продължават и на графиката", vm.live.seriesOf(rpm).version > before)
        shot("55_chart")
        back()
        assertEquals(Screen.LIVE, vm.screen)
        tab("CAR")
        assertFalse(vm.live.running)
    }

    @Test
    fun batteryTestFollowsTheEngineStart() {
        startDemo("Обикновен автомобил", online = false)
        // The tile, not the figure in the car card.
        click("Тест при палене")
        waitForText("Сега запалете двигателя")
        waitForText("При работещ двигател", timeoutMs = 60_000)
        pump(1_500)
        waitForText("Акумулаторът държи добре при палене")
        shot("56_battery")
        back()
        until("край") { vm.busy == null }
        assertNotNull(vm.battery)
        click("Грешки на двигателя")
        waitForText("P0301")
    }

    /** On the K-line a question to the car takes long enough to miss the dip while cranking. */
    @Test
    fun batteryTestOnKLineRarelyAsksTheCar() {
        answerIntro(false)
        val asked = listOf('6', '3').map { protocol ->
            val sim = SimulatedElm(protocol, clock = { android.os.SystemClock.elapsedRealtime() })
            compose.runOnUiThread { vm.disconnect(); vm.connectForTest { sim } }
            until("връзка") { vm.vehicleReady && vm.busy == null }
            sim.requests.clear()
            compose.runOnUiThread { vm.open(Screen.BATTERY) }
            until("показания") { (vm.battery?.readings ?: 0) >= 36 }
            compose.runOnUiThread { vm.back() }
            until("край") { vm.busy == null }
            sim.requests.count { it == "010C" }
        }
        assertTrue("CAN: ${asked[0]}, K-line: ${asked[1]}", asked[0] >= 4 && asked[1] < asked[0])
    }

    /** A dropped Bluetooth link comes back by itself and the screen keeps what it shows. */
    @Test
    fun droppedLinkIsRestored() {
        answerIntro(false)
        val cars = mutableListOf<SimulatedElm>()
        fun connect() = SimulatedElm('6', clock = { android.os.SystemClock.elapsedRealtime() }).also { cars += it }
        compose.runOnUiThread { vm.connectForTest { connect() } }
        until("връзка") { vm.vehicleReady && vm.busy == null }
        click("Грешки на двигателя")
        waitForText("P0301")
        back()
        tab("LIVE")
        waitForText("об/мин")
        pump(1_000)

        cars.last().close()
        until("прекъсване") { vm.conn is ConnState.Reconnecting }
        assertEquals(Screen.LIVE, vm.screen)
        waitForText("Връзката прекъсна. Свързвам отново")
        shot("57_reconnecting")
        until("възстановяване") { vm.conn is ConnState.Connected && vm.busy == null && vm.live.running }
        assertEquals(2, cars.size)
        assertTrue("прочетеното остава", vm.dtc.loaded)
        val rpm = vm.live.supported.first { it.pid == 0x0C }
        val before = vm.live.seriesOf(rpm).version
        until("данни на живо") { vm.live.seriesOf(rpm).version > before }
    }

    /** A tab opened while the app is still connecting stays, and comes alive when the car answers. */
    @Test
    fun tabsOpenedWhileConnectingComeAlive() {
        answerIntro(false)
        val sim = SimulatedElm('6', 20, com.odit.obd.sim.DemoScenario.NORMAL, false, 1.0, { android.os.SystemClock.elapsedRealtime() }, latencyMs = 150)
        compose.runOnUiThread { vm.connectForTest { sim } }
        pump()
        tab("CHECK")
        waitForText("Свържете се") // nothing to check yet
        until("колата отговаря") { vm.vehicleReady && vm.busy == null }
        assertEquals(Screen.CHECK, vm.screen)
        waitForText("Започни проверката", timeoutMs = 3_000)
    }

    @Test
    fun liveTabOpenedWhileConnectingStartsByItself() {
        answerIntro(false)
        val sim = SimulatedElm('6', 20, com.odit.obd.sim.DemoScenario.NORMAL, false, 1.0, { android.os.SystemClock.elapsedRealtime() }, latencyMs = 150)
        compose.runOnUiThread { vm.connectForTest { sim } }
        pump()
        tab("LIVE")
        assertFalse(vm.live.running)
        waitForText("об/мин")
        assertEquals(Screen.LIVE, vm.screen)
        assertTrue(vm.live.running)
    }

    /** When the adapter is gone for good the app gives up and says so. */
    @Test
    fun lostAdapterEndsOnTheConnectionScreen() {
        answerIntro(false)
        var link: SimulatedElm? = null
        var gone = false
        compose.runOnUiThread {
            vm.connectForTest {
                if (gone) throw com.odit.obd.bt.TransportException("няма адаптер")
                SimulatedElm('6', clock = { android.os.SystemClock.elapsedRealtime() }).also { link = it }
            }
        }
        until("връзка") { vm.vehicleReady && vm.busy == null }
        gone = true
        tab("LIVE")
        waitForText("об/мин")
        link!!.close()
        until("отказване") { vm.conn is ConnState.Failed }
        assertEquals(Screen.CONNECT, vm.screen)
        assertNull(vm.busy)
        waitForText("не се възстанови")
    }

    @Test
    fun deadlinesAreShownInTheGarage() {
        answerIntro(false)
        val dir = File(vm.getApplication<android.app.Application>().filesDir, "garage")
        val now = System.currentTimeMillis()
        compose.runOnUiThread {
            // The app's own list, so that it does not have to be read again.
            Garage(dir).save(CarRecord("vin-VF1BB0A0526123456", "VF1BB0A0526123456", null, "AA:BB", title = "Колата на мама"))
            vm.reloadGarage()
            vm.setDeadline("vin-VF1BB0A0526123456", DeadlineKind.INSURANCE, ServicePlan.addDays(now, 5))
            vm.setDeadline("vin-VF1BB0A0526123456", DeadlineKind.INSPECTION, ServicePlan.addDays(now, 200))
        }
        tab("GARAGE")
        waitForText("Гражданска отговорност: остават 5 дни")
        shot("58_garage_deadlines")
        compose.onNodeWithText("Колата на мама").performClick()
        waitForText("Остават 200 дни")
        shot("59_car_deadlines")
        // The calendar opens on the saved date and gives the same day back.
        compose.onNodeWithText("Технически преглед (ГТП)").performClick()
        waitForText("Премахни")
        shotDialog("59_calendar")
        compose.onNodeWithText("Запази").performClick()
        pump()
        val kept = Garage(dir).all().single().deadlines.dates.getValue(DeadlineKind.INSPECTION)
        assertEquals(com.odit.obd.ui.day(ServicePlan.addDays(now, 200)), com.odit.obd.ui.day(kept))
        compose.runOnUiThread { vm.setDeadline("vin-VF1BB0A0526123456", DeadlineKind.INSURANCE, null) }
        pump()
        assertEquals(1, Garage(dir).all().single().deadlines.dates.size)
        back()
        assertEquals(Screen.GARAGE, vm.screen)
    }
}
