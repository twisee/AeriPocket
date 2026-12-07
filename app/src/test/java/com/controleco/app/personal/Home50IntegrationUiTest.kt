package com.controleco.app.personal

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.BitmapFactory
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.controleco.app.AccBookApp
import com.controleco.app.ui.eco.*
import com.controleco.app.ui.personal.PersonalHome
import com.controleco.app.ui.theme.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = AccBookApp::class, qualifiers = "w390dp-h844dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class Home50IntegrationUiTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private fun waitForStage(stage: Int) {
        ui.waitUntil(15000) {
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            ui.onAllNodesWithContentDescription("phi，预算使用阶段 $stage%").fetchSemanticsNodes().isNotEmpty()
        }
    }
    private fun shot(name: String) {
        val folder = File("build/home-50-integration").apply { mkdirs() }
        ui.runOnIdle {
            val view = ui.activity.window.decorView
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            File(folder, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
    @Before fun waitForAppSeed() {
        val app = RuntimeEnvironment.getApplication() as AccBookApp
        ui.waitUntil(10000) { runBlocking { app.db.categoryDao().countAll() > 0 } }
    }
    @Test fun realHomepageShowsNew50OnlyAtTheApprovedBudgetRange() {
        var spent by mutableStateOf<Long?>(null)
        var overviewOpens = 0
        ui.setContent { AccBookTheme(accent = EcoAccent.White) {
            CompositionLocalProvider(LocalAnimationsEnabled provides false) {
                Box(Modifier.fillMaxSize()) {
                    PersonalHome(spent, 200000) { overviewOpens++ }
                    EcoBottomNav(0, {}, Modifier.align(Alignment.BottomCenter))
                }
            }
        } }
        ui.onNodeWithTag("homeCharacter").assertIsNotEnabled()
        for ((percent, stage) in listOf(19 to 0, 20 to 25, 39 to 25, 40 to 50, 59 to 50, 60 to 75, 79 to 75, 80 to 100, 100 to 100, 50 to 50)) {
            ui.runOnIdle { spent = percent * 2000L }
            waitForStage(stage)
            ui.waitForIdle()
            shot("home_$percent")
        }
        ui.onNodeWithTag("homeOverview").assertDoesNotExist()
        ui.runOnIdle { assertEquals(0, overviewOpens) }
    }
    @Test fun enabledAnimationsKeepClickBlinkAndReturnToOpenEyes() {
        var motion by mutableStateOf(true)
        ui.setContent { AccBookTheme(accent = EcoAccent.White) {
            CompositionLocalProvider(LocalAnimationsEnabled provides motion) {
                Box(Modifier.fillMaxSize()) {
                    PersonalHome(100000, 200000) {}
                    EcoBottomNav(0, {}, Modifier.align(Alignment.BottomCenter))
                }
            }
        } }
        waitForStage(50)
        ui.waitUntil(15000) { ui.onAllNodesWithText("50%").fetchSemanticsNodes().isNotEmpty() }
        ui.waitForIdle()
        ui.mainClock.autoAdvance = false
        shot("open_eyes")
        ui.onNodeWithTag("homeCharacter").performClick()
        ui.mainClock.advanceTimeBy(200)
        shot("click_closed_eyes")
        ui.mainClock.advanceTimeBy(1200)
        shot("click_finished")
        val folder = File("build/home-50-integration")
        assertFalse("Click has a visible response", File(folder, "open_eyes.png").readBytes().contentEquals(File(folder, "click_closed_eyes.png").readBytes()))
        assertTrue("Click finishes on the original open-eye frame", File(folder, "open_eyes.png").readBytes().contentEquals(File(folder, "click_finished.png").readBytes()))
        ui.mainClock.autoAdvance = true
        ui.runOnIdle { motion = false }
    }
    @Test fun bagBackgroundIsContinuousAtRestAndDuringPressAcrossCardSizes() {
        var pageHeight by mutableIntStateOf(820)
        ui.setContent { AccBookTheme(accent = EcoAccent.White) {
            CompositionLocalProvider(LocalAnimationsEnabled provides true) {
                Box(Modifier.fillMaxWidth().height(pageHeight.dp)) { PersonalHome(50000, 200000) {} }
            }
        } }
        waitForStage(25)
        val card = ui.onNodeWithTag("homeCharacter")
        for (heightDp in listOf(820, 630)) {
            ui.runOnIdle { pageHeight = heightDp }
            ui.waitForIdle()
            ui.mainClock.autoAdvance = false
            val bounds = card.fetchSemanticsNode().boundsInRoot
            fun checkPaper(state: String) {
                val name = "bag_background_${heightDp}_$state"
                shot(name)
                val bitmap = BitmapFactory.decodeFile(File("build/home-50-integration", "$name.png").absolutePath)
                val y = (bounds.top + bounds.height * .12f).toInt()
                val start = bounds.left.toInt() + 3
                val end = (bounds.left + bounds.width * .30f).toInt()
                val baseline = bitmap.getPixel(start, y)
                for (x in start..end) {
                    val pixel = bitmap.getPixel(x, y)
                    for (shift in listOf(0, 8, 16)) {
                        val delta = ((pixel ushr shift) and 255) - ((baseline ushr shift) and 255)
                        assertTrue("Background seam at x=$x on $name", kotlin.math.abs(delta) <= 2)
                    }
                }
            }
            checkPaper("idle")
            card.performTouchInput { down(center) }
            ui.mainClock.advanceTimeBy(160)
            checkPaper("held")
            card.performTouchInput { up() }
            ui.mainClock.advanceTimeBy(1500)
            checkPaper("released")
            ui.mainClock.autoAdvance = true
        }
    }
    @Test fun sleepingCardPetalsFallFromTouchAndFade() {
        ui.setContent { AccBookTheme(accent = EcoAccent.White) {
            CompositionLocalProvider(LocalAnimationsEnabled provides true) {
                PersonalHome(200000, 200000) {}
            }
        } }
        waitForStage(100)
        ui.onNodeWithText("100%").assertExists()
        ui.waitForIdle()
        ui.mainClock.autoAdvance = false
        val card = ui.onNodeWithTag("homeCharacter")
        val bounds = card.fetchSemanticsNode().boundsInRoot
        val origin = androidx.compose.ui.geometry.Offset(bounds.width * .5f, bounds.height * .15f)
        fun capture(name: String): Bitmap {
            shot(name)
            return BitmapFactory.decodeFile(File("build/home-50-integration", "$name.png").absolutePath)
        }
        val idle = capture("petals_idle")
        card.performTouchInput { click(origin) }
        // After press rebound only the petals can change this plain region above the sleeping face.
        fun meanChangedY(frame: Bitmap): Double {
            val rows = mutableListOf<Int>()
            for (y in (bounds.top + origin.y - 12).toInt() until bounds.center.y.toInt()) {
                for (x in (bounds.left + origin.x - 42).toInt()..(bounds.left + origin.x + 42).toInt()) {
                    if (frame.getPixel(x, y) != idle.getPixel(x, y)) rows.add(y)
                }
            }
            assertTrue("Visible petals at touch", rows.isNotEmpty())
            return rows.average()
        }
        ui.mainClock.advanceTimeBy(400)
        val early = meanChangedY(capture("petals_early"))
        ui.mainClock.advanceTimeBy(500)
        val late = meanChangedY(capture("petals_late"))
        assertTrue("Both samples are below the touch and progress downward",
            early > bounds.top + origin.y && late > early + 8)
        ui.mainClock.advanceTimeBy(550)
        assertTrue("Petals disappear completely", idle.sameAs(capture("petals_done")))
        ui.mainClock.autoAdvance = true
    }
    @Test fun heldPressReboundsAndVerticalDraggingNoLongerNavigates() {
        var overviewOpens = 0
        ui.setContent { AccBookTheme(accent = EcoAccent.White) {
            CompositionLocalProvider(LocalAnimationsEnabled provides true) {
                PersonalHome(100000, 200000) { overviewOpens++ }
            }
        } }
        waitForStage(50)
        ui.waitUntil(15000) { ui.onAllNodesWithText("50%").fetchSemanticsNodes().isNotEmpty() }
        ui.waitForIdle()
        ui.mainClock.autoAdvance = false
        shot("pointer_original")
        ui.onNodeWithTag("homeCharacter").performTouchInput { down(androidx.compose.ui.geometry.Offset(30f, height * .8f)) }
        ui.mainClock.advanceTimeBy(160)
        shot("pointer_held")
        ui.onNodeWithTag("homeCharacter").performTouchInput { up() }
        ui.mainClock.advanceTimeBy(300)
        shot("pointer_between_blinks")
        ui.mainClock.advanceTimeBy(120)
        shot("pointer_released_closed")
        // A second tap must not restart or extend the active response.
        ui.onNodeWithTag("homeCharacter").performTouchInput { click(androidx.compose.ui.geometry.Offset(30f, height * .8f)) }
        ui.mainClock.advanceTimeBy(400)
        shot("pointer_repeat_open")
        ui.mainClock.advanceTimeBy(1000)
        shot("pointer_finished")
        val folder = File("build/home-50-integration")
        fun pixels(name: String) = BitmapFactory.decodeFile(File(folder, "$name.png").absolutePath)
        val original = pixels("pointer_original")
        assertFalse("Holding visibly compresses the whole character", original.sameAs(pixels("pointer_held")))
        assertTrue("Release returns exactly to the original artwork and scale", original.sameAs(pixels("pointer_finished")))
        // Tap petals stay on the left, so the face reveals whether the second tap restarted the blink.
        val photo = ui.onNodeWithTag("homeCharacter").fetchSemanticsNode().boundsInRoot
        val face = android.graphics.Rect(photo.center.x.toInt() - 45, photo.top.toInt(), photo.center.x.toInt() + 70, photo.center.y.toInt())
        fun facePixels(bitmap: Bitmap) = Bitmap.createBitmap(bitmap, face.left, face.top, face.width(), face.height())
        assertTrue("The eyes open between the two blinks", facePixels(original).sameAs(facePixels(pixels("pointer_between_blinks"))))
        assertFalse("The second blink closes the eyes again", facePixels(original).sameAs(facePixels(pixels("pointer_released_closed"))))
        assertTrue("Repeated tap does not prolong closed eyes", facePixels(original).sameAs(facePixels(pixels("pointer_repeat_open"))))
        ui.onNodeWithText("已用 ¥1,000 / ¥2,000").assertExists()
        ui.onNodeWithTag("homeCharacter").performTouchInput { swipeUp() }
        ui.runOnIdle { assertEquals("Homepage vertical dragging must not navigate", 0, overviewOpens) }
        ui.mainClock.autoAdvance = true
    }
}
