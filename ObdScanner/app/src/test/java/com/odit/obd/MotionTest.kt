package com.odit.obd

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.odit.obd.ui.tidy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** One screen gives way to another: nothing may slide, turn, grow or jump on the way. */
class MotionTest : UiTest() {

    /**
     * Runs [act] and walks through what follows frame by frame: where [text] stands in each, and a strip of pictures.
     * The first frames do not count: there the old screen fades away and the new one is not yet to be seen.
     */
    private fun film(name: String, text: String, act: () -> Unit): List<Rect> {
        val view = compose.activity.window.decorView
        val seen = mutableListOf<Rect>()
        val strip = mutableListOf<Bitmap>()
        compose.mainClock.autoAdvance = false
        act()
        repeat(FRAMES) { i ->
            compose.mainClock.advanceTimeByFrame()
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodes(androidx.compose.ui.test.hasText(text.tidy())).fetchSemanticsNodes().firstOrNull()?.let { if (i > UNSEEN) seen += it.boundsInRoot }
            if (i % 3 == 0) {
                val b = Bitmap.createBitmap(view.width / 3, view.height / 3, Bitmap.Config.ARGB_8888)
                compose.runOnUiThread { view.draw(Canvas(b).apply { scale(1f / 3, 1f / 3) }) }
                strip += b
            }
        }
        compose.mainClock.autoAdvance = true
        val w = strip[0].width
        val all = Bitmap.createBitmap(w * strip.size, strip[0].height, Bitmap.Config.ARGB_8888)
        strip.forEachIndexed { i, b -> Canvas(all).drawBitmap(b, (i * w).toFloat(), 0f, null) }
        File("build/screenshots/$name.png").outputStream().use { all.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return seen
    }

    private fun assertStill(what: String, seen: List<Rect>) {
        assertTrue("$what was never on the screen", seen.isNotEmpty())
        assertEquals("$what moved: ${seen.distinct()}", 1, seen.distinct().size)
    }

    @Test
    fun openingAnOptionDoesNotMoveTheScreen() {
        answerIntro(false)
        tab("MORE")
        pump(1_000)
        val row = compose.onNodeWithText("Терминал".tidy()).performScrollTo()
        val opened = film("70_open_option", "напр. 0105 или ATDP") { row.performClick() }
        pump(500)
        assertStill("The new screen", opened)
        assertStill("The old screen", film("71_close_option", "Изпрати лога") { compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() } })
        pump(500)
        assertStill("The new tab", film("72_other_tab", "Гаражът е празен") { compose.onNodeWithTag("tab_GARAGE").performClick() })
    }

    private companion object {
        const val FRAMES = 36
        const val UNSEEN = 8
    }
}
