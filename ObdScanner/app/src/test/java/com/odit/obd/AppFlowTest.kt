package com.odit.obd

import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import com.odit.obd.ui.tidy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The main path: connect, codes, modules, live data, clearing, settings. */
class AppFlowTest : UiTest() {

    @Test
    fun demoFlow() {
        answerIntro(true)
        waitForText("Търси адаптери")
        shot("01_connect")

        clickInList("Демо режим")
        waitForText("Обикновен автомобил")
        compose.onNodeWithText("Обикновен автомобил".tidy()).performScrollTo().performClick()
        pump()
        waitForText("Volkswagen")
        waitWhileBusy("Четене на данни")
        waitWhileBusy("Търсене на допълнителни данни онлайн")
        shot("02_home")
        openDetails()
        waitForText("Протокол")
        shot("02_home_details")

        compose.onNodeWithText("Грешки на двигателя".tidy()).performScrollTo().performClick()
        waitForText("P0301")
        waitWhileBusy("Четене на грешките")
        shot("03_dtc")
        compose.onAllNodesWithText("Какво да направя".tidy())[0].performScrollTo().performClick()
        waitForText("Може ли да се кара")
        shot("03_dtc_help")
        back()

        compose.onNodeWithText("Всички модули".tidy()).performScrollTo().performClick()
        waitForText("Бързо")
        click("Бързо")
        waitForText("Намерени модули")
        shot("04_modules")
        back()

        tab("LIVE")
        waitForText("об/мин")
        pump(3_000)
        shot("05_live")
        tab("CAR")

        compose.onNodeWithText("Готовност".tidy()).performScrollTo().performClick()
        waitForText("Неготови монитори")
        shot("06_readiness")
        back()

        clearFromHome()
        // The list is emptied and the result stays on the screen (plural for several codes).
        waitForText("Грешките са изтрити (4).")
        waitForText("Постоянните грешки (1) не се изтриват с уред")
        assertTrue(compose.onAllNodesWithText("P0171").fetchSemanticsNodes().isEmpty())
        shot("07_after_clear")
        back()
        waitForText("Лампата на двигателя не свети")
    }

    @Test
    fun startAnimationPlaysThenOpensTheApp() {
        answerIntro(false)
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { compose.activity.vm.replaySplash() }
        compose.mainClock.advanceTimeBy(120)
        shot("40_splash_start")
        compose.mainClock.advanceTimeBy(900)
        shot("41_splash_middle")
        assertTrue(compose.onAllNodesWithText("Натиснете, за да продължите").fetchSemanticsNodes().isNotEmpty())
        compose.mainClock.advanceTimeBy(com.odit.obd.ui.SPLASH_MS + 600)
        compose.mainClock.autoAdvance = true
        pump(300)
        assertTrue(compose.activity.vm.splashDone)
        assertTrue(compose.onAllNodesWithText("Натиснете, за да продължите").fetchSemanticsNodes().isEmpty())
        waitForText("Търси адаптери")
    }

    @Test
    fun themesAndWhatsNew() {
        answerIntro(false)
        tab("MORE")
        waitForText("Нощно синьо")
        waitForText("Версия " + com.odit.obd.ui.Changelog.releases.first().version)
        shot("30_settings_night")
        click("Светла")
        assertTrue(com.odit.obd.ui.Palette.isLight)
        shot("31_settings_light")
        click("Черна (AMOLED)")
        assertEquals(0xFF000000.toInt(), com.odit.obd.ui.Palette.Background.value.shr(32).toInt())
        click("Всички версии")
        waitForText("Нов дизайн")
        compose.onNodeWithText("Какво не може").performScrollTo()
        shot("34_settings_about")
        back()
        waitForText("Търси адаптери")
        shot("32_connect_black")
    }

    @Test
    fun clearedModuleRowsDisappear() {
        startDemo("Обикновен автомобил", online = false)
        compose.onNodeWithText("Всички модули".tidy()).performScrollTo().performClick()
        click("Бързо")
        waitForText("Намерени модули: 7 · с грешки: 6")
        clickInList("Изтрий грешките във всички модули")
        waitForText("Изтриване в 6 модула?")
        compose.onNodeWithText("Изтрий".tidy()).performClick()
        pump()
        waitWhileBusy("Изтриване")
        waitWhileBusy("Четене")
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Грешките са изтрити (7).".tidy()))
        waitForText("Намерени модули: 7 · с грешки: 0")
        assertTrue(compose.onAllNodesWithText("Изтрий грешките в този модул").fetchSemanticsNodes().isEmpty())
        shot("16_modules_cleared")
    }

    @Test
    fun activeFaultIsShownAsReturned() {
        startDemo("Активна повреда", online = false)
        clearFromHome()
        waitForText("Изтрити: 3. Върнаха се веднага: 1")
        waitForText("Върна се веднага след изтриването")
        waitForText("P0301")
        assertTrue(compose.onAllNodesWithText("P0171").fetchSemanticsNodes().isEmpty())
        shot("17_fault_returned")
    }
}
