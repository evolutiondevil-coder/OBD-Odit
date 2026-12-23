package com.odit.obd

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import com.odit.obd.ui.ThemeMode
import org.junit.Test
import org.robolectric.annotation.Config

/** The main screens on other phones: small with large text, turned on its side, and in the light theme. */
class LayoutTest : UiTest() {

    private fun walk(prefix: String) {
        startDemo("Обикновен автомобил", online = false)
        for (t in listOf("CAR", "CHECK", "LIVE", "GARAGE", "MORE")) compose.onNodeWithTag("tab_$t").assertIsDisplayed()
        shot("${prefix}_home")
        tab("CHECK")
        shot("${prefix}_check_start")
        click("Започни проверката")
        waitForText("Какво да направите")
        shot("${prefix}_check")
        tab("LIVE")
        waitForText("об/мин")
        pump(6_000)
        shot("${prefix}_live")
        compose.runOnUiThread { vm.openChart(0x0C) }
        pump(3_000)
        shot("${prefix}_chart")
        tabFromInside("GARAGE")
        shot("${prefix}_garage")
        tab("MORE")
        shot("${prefix}_more")
    }

    private fun tabFromInside(name: String) {
        back()
        tab(name)
    }

    @Test
    @Config(qualifiers = "w320dp-h568dp-xhdpi", fontScale = 1.3f)
    fun smallPhoneWithLargeText() = walk("60_small")

    @Test
    @Config(qualifiers = "w851dp-h393dp-land-xhdpi")
    fun phoneOnItsSide() = walk("61_land")

    @Test
    fun lightTheme() {
        compose.runOnUiThread { vm.chooseTheme(ThemeMode.LIGHT) }
        walk("62_light")
    }
}
