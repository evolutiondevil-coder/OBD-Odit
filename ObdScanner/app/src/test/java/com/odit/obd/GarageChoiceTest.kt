package com.odit.obd

import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.odit.obd.garage.CarRecord
import com.odit.obd.garage.Garage
import com.odit.obd.sim.DemoScenario
import com.odit.obd.sim.SimulatedElm
import com.odit.obd.ui.ConnState
import com.odit.obd.ui.ThemeMode
import com.odit.obd.ui.tidy
import com.odit.obd.vehicle.UserVehicle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config
import java.io.File

/** A car that does not say its VIN: it is picked from the garage instead of typing 17 characters. */
class GarageChoiceTest : UiTest() {

    // Made-up numbers.
    private val golf = "WVWZZZ1JZ2W123456"
    private val scenic = "VF1JA0B0521234567"
    private val honda = "SHSRE5790CU123456"

    private fun car(vin: String?, protocol: Char?, daysAgo: Int, title: String? = null, manual: Boolean = false, make: String? = null, model: String? = null) =
        CarRecord(
            vin?.let { CarRecord.idForVin(it) } ?: "adapter-AA", vin, null, "AA:BB", protocol = protocol, title = title, vinManual = manual,
            user = UserVehicle(make, model, null, null), lastSeen = System.currentTimeMillis() - daysAgo * 86_400_000L,
        )

    private fun fillGarage() {
        val dir = File(vm.getApplication<android.app.Application>().filesDir, "garage")
        compose.runOnUiThread {
            val g = Garage(dir)
            g.save(car(scenic, null, 9, manual = true))
            g.save(car(golf, '3', 8, title = "Колата на татко", manual = true))
            g.save(car(honda, '7', 1, make = "Honda", model = "CR-V III"))
            g.save(car("VF17R0A0H51234567", '6', 2, make = "Renault", model = "Clio IV"))
            g.save(car("WVWZZZ1KZ6W654321", '6', 3))
            g.save(car("WDB2030041A123456", '5', 4))
            g.save(car(null, '3', 0))
            vm.reloadGarage()
        }
        pump()
    }

    private fun until(what: String, timeoutMs: Long = 300_000, ok: () -> Boolean) {
        var waited = 0L
        while (waited < timeoutMs) {
            if (ok()) return
            pump(100)
            waited += 100
        }
        throw AssertionError("Не се случи: $what")
    }

    private fun walk(prefix: String) {
        answerIntro(false)
        fillGarage()
        startDemo(DemoScenario.VIN_OTHER_MODULE.title, online = false)
        waitForText("Коли от гаража")
        // The same protocol first, then the VINs typed before, then the ones seen last; a car without VIN is of no use here.
        assertEquals(listOf("VF17R0A0H51234567", "WVWZZZ1KZ6W654321", golf, scenic, honda, "WDB2030041A123456"), vm.vinChoices.map { it.vin })
        waitForText("Колата на татко")
        assertFalse(shown(honda))
        compose.onAllNodesWithText("Същият протокол", substring = true)[0].performScrollTo()
        shot("${prefix}_connected")
        click("Покажи всички (6)")
        waitForText(honda)
        compose.onAllNodesWithText(honda, substring = true)[0].performScrollTo()
        shot("${prefix}_all")
    }

    @Test
    fun carWithoutVinIsPickedFromTheGarage() {
        walk("70_garage_choice")

        // What is typed narrows the list down: part of the number or of the name.
        val field = compose.onNode(hasSetTextAction())
        field.performTextInput("татко")
        pump()
        assertTrue(shown(golf))
        assertFalse(shown(scenic))
        field.performTextClearance()
        field.performTextInput("5790")
        pump()
        assertTrue(shown(honda))
        assertFalse(shown(golf))
        field.performTextClearance()
        field.performTextInput("XYZ")
        waitForText("В гаража няма кола с този номер")
        field.performTextClearance()
        pump()

        click("Колата на татко")
        assertEquals(golf, vm.overview.vin)
        assertEquals("Колата на татко", vm.car?.title)
        assertTrue(vm.overview.vinManual)
        assertFalse(shown("Коли от гаража"))
        shot("71_garage_chosen")
        // The demo leaves the real garage as it was.
        assertEquals('3', vm.garageCars.first { it.vin == golf }.protocol)

        // Tapped the wrong one: one more tap and the list is back.
        click("Избери друга кола")
        assertNull(vm.overview.vin)
        waitForText("Коли от гаража")
        click("Покажи всички (6)")
        click(honda)
        assertEquals(honda, vm.overview.vin)
    }

    /** A car tapped by mistake keeps its own protocol; a mistyped number leaves nothing behind. */
    @Test
    fun wrongChoiceLeavesNoTrace() {
        answerIntro(false)
        fillGarage()
        val before = vm.garageCars.first { it.vin == honda }
        compose.runOnUiThread {
            vm.connectForTest { SimulatedElm(DemoScenario.VIN_OTHER_MODULE, clock = { android.os.SystemClock.elapsedRealtime() }) }
        }
        until("връзка") { vm.vehicleReady && vm.busy == null }
        compose.runOnUiThread {
            assertNull(vm.setManualVin(honda))
            assertEquals('6', vm.garageCars.first { it.vin == honda }.protocol)
            assertNull(vm.setManualVin("WVWZZZ1JZ2W123457"))
            assertEquals(before, vm.garageCars.first { it.vin == honda })
            assertNull(vm.setManualVin(golf))
            assertTrue(vm.garageCars.none { it.vin == "WVWZZZ1JZ2W123457" })
            assertEquals('6', vm.car?.protocol)
            vm.chooseAnotherCar()
            assertEquals('3', vm.garageCars.first { it.vin == golf }.protocol)
            assertNull(vm.overview.vin)
        }
    }

    @Test
    @Config(qualifiers = "w320dp-h568dp-xhdpi", fontScale = 1.3f)
    fun garageChoiceOnASmallPhoneWithLargeText() = walk("72_garage_choice_small")

    @Test
    fun garageChoiceInTheLightTheme() {
        compose.runOnUiThread { vm.chooseTheme(ThemeMode.LIGHT) }
        walk("73_garage_choice_light")
    }

    /** The adapter goes from one car into another that does not answer: the first one must not stay as if it were this car. */
    @Test
    fun adapterMovedToACarThatDoesNotAnswer() {
        answerIntro(false)
        fillGarage()
        val sims = mutableListOf<SimulatedElm>()
        var next = DemoScenario.NORMAL
        compose.runOnUiThread {
            vm.connectForTest { SimulatedElm(next, clock = { android.os.SystemClock.elapsedRealtime() }).also { sims += it } }
        }
        until("връзка") { vm.vehicleReady && vm.busy == null }
        val first = vm.overview.vin!!
        click("Грешки на двигателя")
        waitForText("P0301")
        back()

        next = DemoScenario.OLD_RENAULT
        sims.last().close()
        compose.runOnUiThread { vm.refreshOverview() }
        until("другата кола не отговаря") { vm.conn is ConnState.Connected && vm.vehicleError != null && vm.busy == null }
        assertNull("протоколът на предишната кола", vm.protocol)
        waitForText("Няма връзка с автомобила")
        assertTrue(shown(first))
        shot("74_moved_adapter")
        click("Избери друга кола")
        assertNull(vm.overview.vin)
        assertNull(vm.car)
        assertFalse("грешките на предишната кола", vm.dtc.loaded)
        waitForText("Коли от гаража")
        compose.onAllNodesWithText("Коли от гаража".tidy())[0].performScrollTo()
        shot("75_not_answering_choice")
        click(scenic)
        assertEquals(scenic, vm.car?.vin)
        assertEquals("нищо от другата кола", null, vm.car?.protocol)
        waitForText("Scénic")
        click("Опитай отново")
        until("нов опит") { vm.busy != null }
        until("край на опита") { vm.busy == null }
        assertEquals(scenic, vm.overview.vin)
    }

    /** Ignition switched off and on again while live data is on screen; a refresh does not forget who the car is. */
    @Test
    fun ignitionOffPausesLiveData() {
        answerIntro(false)
        val sim = SimulatedElm('6', clock = { android.os.SystemClock.elapsedRealtime() })
        compose.runOnUiThread { vm.connectForTest { sim } }
        until("връзка") { vm.vehicleReady && vm.busy == null }
        tab("LIVE")
        waitForText("об/мин")
        pump(2_000)
        sim.ignition = false
        waitForText("Колата не отговаря")
        assertTrue(vm.live.silent)
        shot("76_live_ignition_off")
        sim.requests.clear()
        pump(10_000)
        assertTrue("малко заявки: ${sim.requests.size}", sim.requests.size in 2..20)

        val vin = vm.overview.vin
        compose.runOnUiThread { vm.refreshOverview() }
        pump()
        until("обновяване") { vm.busy == null }
        assertEquals(vin, vm.overview.vin)
        waitForText("Включете контакта")
        shot("78_message")
        // It stays long enough to be read, then goes by itself.
        compose.mainClock.advanceTimeBy(4_000)
        assertTrue(shown("Включете контакта"))
        compose.mainClock.advanceTimeBy(4_000)
        pump()
        assertFalse(shown("Включете контакта"))

        sim.ignition = true
        until("данните продължават") { !vm.live.silent && vm.live.rate != null }
        waitForText("Обновява се")
    }

    @Test
    fun emptyGarageSaysWhatWillBeThere() {
        startDemo(DemoScenario.VIN_OTHER_MODULE.title, online = false)
        waitForText("следващия път ще може да я изберете оттук")
        shot("77_garage_choice_empty")
    }
}
