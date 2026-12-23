package com.odit.obd

import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.odit.obd.ui.tidy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Who the car is, the garage and the service reminder. */
class VinFlowTest : UiTest() {

    @Test
    fun garageCarGetsATitle() {
        answerIntro(false)
        // The view model's application, not the activity's: under Robolectric the view model factory can
        // keep the Application of an earlier test, with its own files folder.
        val dir = File(compose.activity.vm.getApplication<android.app.Application>().filesDir, "garage")
        com.odit.obd.garage.Garage(dir).save(com.odit.obd.garage.CarRecord("vin-WVWZZZ1JZ2W123456", "WVWZZZ1JZ2W123456", null, "AA:BB"))
        compose.runOnUiThread { vm.reloadGarage() }
        tab("GARAGE")
        waitForText("Volkswagen")
        compose.onNodeWithText("WVWZZZ1JZ2W123456").performClick()
        pump()
        waitForText("Гражданска отговорност")
        shot("33_car")
        compose.onNodeWithContentDescription("Редактирай").performClick()
        pump()
        waitForText("Заглавие (по желание)")
        compose.onAllNodes(hasSetTextAction())[0].performTextInput("Колата на татко")
        pump()
        click("Запази")
        waitForText("Колата на татко")
        shot("33_garage_title")
        assertEquals("Колата на татко", com.odit.obd.garage.Garage(dir).all().single().title)
    }

    @Test
    fun serviceReminder() {
        startDemo("Обикновен автомобил", online = false)
        click("Обслужване")
        waitForText("Напомнянето не е настроено")
        waitForText("Колата не съобщава километража, но брои изминатото")
        shot("20_service_empty")

        click("Въведи пробега")
        compose.onNode(hasSetTextAction()).performTextInput("123456")
        pump()
        click("Запази")
        waitForText("въведен")

        click("Въведи от таблото")
        compose.onAllNodes(hasSetTextAction())[0].performTextInput("30")
        pump()
        click("Запази")
        waitForText("След 30 дни")
        waitForText("Следва съобщението на таблото")
        shot("21_service_due")

        click("Обслужването е направено")
        waitForText("Пробег при обслужването")
        click("Запомни")
        waitForText(com.odit.obd.ui.km(123_456) + ", ")
        waitForText("След " + com.odit.obd.ui.km(15_000))
        shot("22_service_done")
        back()
        waitForText("Грешки на двигателя")
    }

    @Test
    fun vinFoundOnlyAfterModuleScan() {
        startDemo("VIN само в друг модул")
        waitForText("не е намерен")
        shot("10_vin_missing")
        compose.onNodeWithText("Всички модули".tidy()).performScrollTo().performClick()
        click("Бързо")
        waitForText("Намерени модули")
        back()
        waitForText("WVWZZZ1KZ8W123456")
        openDetails()
        waitForText("UDS 22 F190")
        shot("11_vin_from_module")
    }

    @Test
    fun conflictingVinsAreShown() {
        startDemo("Различни VIN в модулите")
        compose.onNodeWithText("Всички модули".tidy()).performScrollTo().performClick()
        click("Бързо")
        waitForText("Намерени модули")
        back()
        waitForText("Различни VIN в модулите")
        shot("12_vin_conflict")
    }

    @Test
    fun unknownMakeOfflineShowsCountry() {
        startDemo("Непозната марка", online = false)
        openDetails()
        waitForText("Беларус")
        repeat(400) { pump(10) } // give a (wrong) online answer time to appear
        assertTrue(compose.onAllNodesWithText("онлайн", substring = true).fetchSemanticsNodes().isEmpty())
        shot("13_unknown_wmi_offline")
    }

    @Test
    fun unknownMakeOnlineFillsMake() {
        startDemo("Непозната марка", online = true)
        openDetails()
        waitForText("MAZ (онлайн, вероятно)")
        shot("14_unknown_wmi_online")
    }

    @Test
    fun kLineVinViaKwp() {
        startDemo("Стара кола (K-line)", online = false)
        waitForText("VF1BB0A0526123456")
        openDetails()
        waitForText("KWP 1A 90")
        waitForText("Renault")
        shot("15_kline")
    }
}
