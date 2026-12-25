package com.odit.obd

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.odit.obd.ui.tidy
import org.junit.After
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import androidx.compose.ui.test.onNodeWithTag
import com.odit.obd.ui.MainViewModel
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration

/**
 * Drives the real UI against a simulated adapter and car, and stores screenshots in
 * app/build/screenshots for a visual check. The tests are in several classes so that they run side by side.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w393dp-h851dp-xxhdpi")
abstract class UiTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    protected val vm: MainViewModel get() = compose.activity.vm

    private val outDir = File("build/screenshots").apply { mkdirs() }

    /** Taps a tab of the bottom bar: CAR, CHECK, LIVE, GARAGE, MORE. */
    protected fun tab(name: String) {
        compose.onNodeWithTag("tab_$name").performClick()
        pump()
    }

    /** The files of the app outlive a test: the next one starts with an empty garage. */
    @After
    fun emptyGarage() {
        File(vm.getApplication<android.app.Application>().filesDir, "garage").listFiles().orEmpty().forEach { it.delete() }
    }

    protected fun shown(text: String) = compose.onAllNodesWithText(text.tidy(), substring = true).fetchSemanticsNodes().isNotEmpty()

    /** VIN, make, protocol... unfold on the car screen. */
    protected fun openDetails() = click("Данни за колата")

    protected fun pump(ms: Long = 100) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
        compose.waitForIdle()
        // Background work (simulated network) runs on real threads with real time.
        Thread.sleep(5)
    }

    protected fun waitForText(text: String, timeoutMs: Long = 120_000) {
        var waited = 0L
        while (waited < timeoutMs) {
            if (compose.onAllNodesWithText(text.tidy(), substring = true).fetchSemanticsNodes().isNotEmpty()) return
            pump(100)
            waited += 100
        }
        shot("fail_" + text.take(12).replace(Regex("[^\\p{L}\\p{N}]"), "_"))
        fail("Text not shown: $text")
    }

    /** Waits until the app has nothing more to ask the car. */
    protected fun waitReady(timeoutMs: Long = 120_000) {
        var waited = 0L
        while (waited < timeoutMs) {
            pump(100)
            if (vm.busy == null && vm.conn is com.odit.obd.ui.ConnState.Connected) return
            waited += 100
        }
        fail("Still busy: ${vm.busy}")
    }

    protected fun waitWhileBusy(text: String, timeoutMs: Long = 120_000) {
        var waited = 0L
        while (waited < timeoutMs) {
            if (compose.onAllNodesWithText(text.tidy(), substring = true).fetchSemanticsNodes().isEmpty()) return
            pump(100)
            waited += 100
        }
        fail("Still busy: $text")
    }

    protected fun shot(name: String) {
        pump(300)
        // captureToImage() waits for a frame callback that never comes on Robolectric; draw the window directly.
        val view = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(bmp)) }
        File(outDir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** The dialog on top: it has a window of its own. */
    protected fun shotDialog(name: String) {
        pump(300)
        val view = org.robolectric.shadows.ShadowDialog.getLatestDialog()?.window?.decorView ?: return
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(bmp)) }
        File(outDir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    protected fun click(text: String) {
        compose.onNodeWithText(text.tidy()).performScrollTo().performClick()
        pump()
    }

    protected fun back() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        pump()
    }

    /** The first-run "Онлайн помощ" question (shown only while it has not been answered). */
    protected fun answerIntro(enable: Boolean) {
        waitForText("Търси адаптери")
        pump(300)
        val button = if (enable) "Включи" else "Не, без интернет"
        if (compose.onAllNodesWithText(button.tidy()).fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithText(button.tidy()).performClick()
            pump()
        }
    }

    /** Starts a demo car from the scenario dialog. */
    protected fun startDemo(title: String, online: Boolean = true) {
        answerIntro(online)
        clickInList("Демо режим")
        waitForText(title)
        if (!online) {
            compose.onNodeWithText("Симулирай интернет (онлайн помощ)".tidy()).performClick()
            pump()
        }
        compose.onNodeWithText(title.tidy()).performScrollTo().performClick()
        pump()
        waitForText("Грешки на двигателя")
        waitReady()
        waitWhileBusy("Търсене на допълнителни данни онлайн")
    }

    protected fun clearFromHome() {
        compose.onNodeWithText("Изтрий грешките".tidy()).performScrollTo().performClick()
        waitForText("Изтриване на грешките?")
        compose.onNodeWithText("Изтрий".tidy()).performClick()
        pump()
        waitWhileBusy("Изтриване")
        waitWhileBusy("Проверка на модулите")
        waitWhileBusy("Четене")
    }

    /** Scrolls the lazy list of the current screen to a button and taps it. */
    protected fun clickInList(text: String) {
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text.tidy()))
        pump()
        compose.onNodeWithText(text.tidy()).performClick()
        pump()
    }
}
