package com.odit.obd

import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.odit.obd.ui.tidy
import org.junit.Test

/** Cars without OBD2: the direct K-line path. */
class OldCarFlowTest : UiTest() {

    @Test
    fun oldCarVinFieldAndDirectKLine() {
        answerIntro(false)
        clickInList("Демо режим")
        waitForText("Стара кола без OBD2")
        compose.onNodeWithText("Симулирай интернет (онлайн помощ)".tidy()).performClick()
        pump()
        compose.onNodeWithText("Стара кола без OBD2".tidy()).performScrollTo().performClick()
        pump()
        waitForText("Няма връзка с автомобила", timeoutMs = 300_000)
        // Its engine wakes up on the K-line but ignores OBD requests (like the real Scénic I).
        waitForText("отговори на събуждането по K-line")
        shot("18_old_car_not_found")

        // The VIN field is right there; the VIN identifies the car.
        compose.onNode(hasSetTextAction()).performTextInput("VF1JA0B0521234567")
        pump()
        compose.onNodeWithText("Търси".tidy()).performScrollTo().performClick()
        pump()
        openDetails()
        waitForText("Scénic I (вероятно)")
        waitForText("между 1996–2003 (по модела)")
        shot("19_old_car_identified")

        click("Директна връзка (стари коли, K-line)")
        waitForText("Намерени модули: 3 · с грешки: 2", timeoutMs = 300_000)
        waitForText("DTC 0120")
        waitForText("Двигател (впръскване)")
        shot("20_old_car_modules")

        clickInList("Изтрий грешките във всички модули")
        waitForText("Изтриване в 2 модула?")
        compose.onNodeWithText("Изтрий".tidy()).performClick()
        pump()
        waitWhileBusy("Изтриване")
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Грешките са изтрити (3).".tidy()))
        waitForText("Намерени модули: 3 · с грешки: 0")
        shot("21_old_car_cleared")
    }

    @Test
    fun oldVwShowsWhichModulesCannotBeRead() {
        answerIntro(false)
        clickInList("Демо режим")
        waitForText("Стар VW (K-line)")
        compose.onNodeWithText("Симулирай интернет (онлайн помощ)".tidy()).performClick()
        pump()
        compose.onNodeWithText("Стар VW (K-line)".tidy()).performScrollTo().performClick()
        pump()
        waitForText("Няма връзка с автомобила", timeoutMs = 300_000)

        // The adapter check is offered right in the failure card.
        click("Провери адаптера (около 20 с)")
        waitWhileBusy("Проверка на адаптера", timeoutMs = 300_000)
        waitForText("K-line изглежда реално поддържан")

        compose.onNode(hasSetTextAction()).performTextInput("WVWZZZ1JZ2W123456")
        pump()
        compose.onNodeWithText("Търси".tidy()).performScrollTo().performClick()
        pump()
        openDetails()
        waitForText("Golf IV / Bora (вероятно)")
        shot("22_old_vw_identified")

        click("Директна връзка (стари коли, K-line)")
        // Engine and cluster (KWP2000), airbag, immobiliser and radio (KW1281).
        waitForText("Намерени модули: 5", timeoutMs = 600_000)
        waitForText("VAG 16684 / P0300")
        shot("23_old_vw_modules")
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("стария протокол на VW (KW1281)".tidy(), substring = true))
        pump()
        waitForText("стария протокол на VW (KW1281)")
        shot("24_old_vw_kw1281")
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Защо 3 модула не се четат".tidy()))
        pump()
        shot("25_old_vw_why")
    }
}
