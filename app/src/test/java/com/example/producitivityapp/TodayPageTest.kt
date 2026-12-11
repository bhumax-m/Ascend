package com.example.producitivityapp

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.producitivityapp.data.Difficulty
import com.example.producitivityapp.data.GameState
import com.example.producitivityapp.data.Habit
import com.example.producitivityapp.data.Player
import com.example.producitivityapp.data.Quest
import com.example.producitivityapp.data.Stat
import com.example.producitivityapp.data.Storage
import com.example.producitivityapp.ui.screens.TOUR_VERSION
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h850dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TodayPageTest {
    private val today = LocalDate.now().toEpochDay()

    init {
        freshViewModels()
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        Storage(ctx).save(GameState(
            player = Player("Tester", level = 12, gold = 240, streak = 5), lastResetDay = today, nextId = 20,
            quests = listOf(
                Quest(1, "50 push-ups", Stat.STR, Difficulty.D, daily = true), Quest(2, "Read 20 pages", Stat.INT, Difficulty.D, daily = true),
                Quest(3, "Finish lab report", Stat.INT, Difficulty.B, daily = false), Quest(4, "Call home", Stat.SEN, Difficulty.E, daily = false),
            ),
            habits = listOf(Habit(9, "Morning walk", createdDay = today - 9, done = setOf(today - 1, today - 2, today - 3))),
        ))
        ctx.getSharedPreferences("settings", 0).edit().putInt("tourSeen", TOUR_VERSION).putBoolean("quotes", false).commit()
        com.example.producitivityapp.prefs.UserPrefs.init(ctx)
        com.example.producitivityapp.prefs.UserPrefs.setCheckIn(false)
        com.example.producitivityapp.prefs.UserPrefs.tourSeen = TOUR_VERSION
        com.example.producitivityapp.prefs.UserPrefs.setDarkHours(false)
    }

    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private fun vm() = androidx.lifecycle.ViewModelProvider(rule.activity)[GameViewModel::class.java]

    private fun settle() = repeat(8) {
        rule.mainClock.advanceTimeBy(1500)
        if (vm().messages.isNotEmpty()) rule.runOnUiThread { vm().dismissMessage() }
    }

    private fun shot(name: String) {
        val view = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(Canvas(bmp)) }
        File("build/reports").mkdirs()
        File("build/reports/$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun oneTapFinishesAndUndoTakesItBack() {
        settle()
        shot("today")
        rule.onNode(hasText("DO THIS NOW")).assertDoesNotExist()
        rule.onNode(hasContentDescription("Finish Call home")).performScrollTo().performClick()
        rule.mainClock.advanceTimeBy(400)
        assertTrue(vm().state.quests.first { it.id == 4L }.done)
        // A one-tap clear shows a short banner, never the full scene.
        assertTrue(vm().messages.filterIsInstance<com.example.producitivityapp.data.SystemMessage.QuestCleared>().all { it.quick })
        rule.onNode(hasText("UNDO")).performClick()
        rule.mainClock.advanceTimeBy(400)
        assertFalse(vm().state.quests.first { it.id == 4L }.done)
        assertEquals(240, vm().state.player!!.gold)
    }

    @Test fun everyPlaceIsOneTapAway() {
        settle()
        fun tab(name: String) { val n = rule.onAllNodes(hasText(name)); n[n.fetchSemanticsNodes().size - 1].performClick(); rule.mainClock.advanceTimeBy(1500) }
        tab("Quests"); shot("quests")
        rule.onNode(hasText("Active Gates", ignoreCase = true)).assertExists()
        rule.onNode(hasText("Habits", ignoreCase = true)).performClick(); rule.mainClock.advanceTimeBy(1200); shot("habits")
        tab("Focus"); shot("focus")
        tab("Plan"); shot("plan")
        tab("Hunter"); shot("more")
        rule.onNode(hasText("SANCTUARY")).performClick(); rule.mainClock.advanceTimeBy(1500); shot("hunter_sanctuary")
        assertTrue(vm().showSanctuary)
        rule.runOnUiThread { vm().showSanctuary = false }; rule.mainClock.advanceTimeBy(1200)
        rule.onNode(hasContentDescription("Settings")).performClick(); rule.mainClock.advanceTimeBy(1500); shot("settings")
        rule.onNode(hasText("SETTINGS")).assertExists()
        rule.onNode(hasText("◂ BACK")).performClick(); rule.mainClock.advanceTimeBy(1200)
        rule.onNode(hasText("SHOP")).performClick(); rule.mainClock.advanceTimeBy(1500); shot("shop")
        rule.onAllNodes(hasText("SHOP"))[0].assertExists()
    }

    @Test fun linksFromNotificationsStillLand() {
        settle()
        listOf("habits", "dungeons", "timers", "schedule", "shop", "today").forEach {
            rule.runOnUiThread { vm().requestedTab = it }
            rule.mainClock.advanceTimeBy(1500)
            assertEquals(it, null, vm().requestedTab)
        }
    }
}
