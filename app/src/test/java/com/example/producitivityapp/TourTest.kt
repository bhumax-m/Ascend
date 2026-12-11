package com.example.producitivityapp

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.producitivityapp.data.Army
import com.example.producitivityapp.data.GameState
import com.example.producitivityapp.data.NotesRepo
import com.example.producitivityapp.data.Player
import com.example.producitivityapp.data.Storage
import com.example.producitivityapp.prefs.UserPrefs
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

/** The interactive tutorial, the realm bar and quick notes, in the real app. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h850dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TourTest {
    private val today = LocalDate.now().toEpochDay()

    init {
        freshViewModels()
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        Storage(ctx).save(GameState(player = Player("Tester", level = 12), lastResetDay = today, nextId = 9, army = Army(unlocked = true, mana = 100, maxMana = 100, manaLevel = 12, hardClears = 10)))
        ctx.getSharedPreferences("settings", 0).edit().putBoolean("quotes", false).remove("firstQuest").commit()
        UserPrefs.init(ctx); UserPrefs.setCheckIn(false); UserPrefs.setDarkHours(false)
        UserPrefs.tourSeen = 0
        UserPrefs.armyGuideSeen = true
        NotesRepo.init(ctx)
    }

    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private fun vm() = androidx.lifecycle.ViewModelProvider(rule.activity)[GameViewModel::class.java]
    private fun pass(ms: Long = 1800) = rule.mainClock.advanceTimeBy(ms)
    private fun clear() = repeat(6) { pass(1500); if (vm().messages.isNotEmpty()) rule.runOnUiThread { vm().dismissMessage() } }
    private fun tab(name: String) { val n = rule.onAllNodes(hasText(name)); n[n.fetchSemanticsNodes().size - 1].performClick(); pass() }

    private fun shot(name: String) {
        val view = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(Canvas(bmp)) }
        File("build/reports").mkdirs()
        File("build/reports/$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun thePlayerDoesEachStepThemselves() {
        clear()
        rule.onNode(hasText("YOUR FIRST QUEST")).assertExists()
        shot("tour_first_quest")
        rule.onNode(hasText("Awaken as a hunter")).performClick()
        pass(600)
        assertTrue(vm().state.quests.single { it.title == "Awaken as a hunter" }.done)
        clear()
        rule.onNode(hasText("ADD ANYTHING")).assertExists()
        // Back, and it waits there; next brings it forward again.
        rule.onNode(hasText("◂ BACK")).performClick(); pass()
        rule.onNode(hasText("YOUR FIRST QUEST")).assertExists()
        rule.onNode(hasText("NEXT")).performClick(); pass()
        rule.onAllNodes(hasSetTextAction())[0].performTextInput("water plants 9pm alarm"); pass(400)
        shot("tour_add")
        rule.onNode(hasText("ADD")).performClick(); pass()
        assertTrue(vm().state.quests.any { it.title == "Water plants" })
        rule.onNode(hasText("ONE LIST")).assertExists()
        shot("tour_tabs")
        tab("Quests")
        rule.onNode(hasText("◂ BACK")).performClick(); pass()
        rule.onNode(hasText("ONE LIST")).assertExists()
        tab("Quests")
        rule.onNode(hasText("Habits", ignoreCase = true)).performClick(); pass()
        rule.onNode(hasText("5/8")).assertExists()
        tab("Focus"); tab("Plan"); tab("Hunter")
        assertTrue(UserPrefs.tourSeen < TOUR_VERSION)
        tab("Today")
        assertEquals(TOUR_VERSION, UserPrefs.tourSeen)
    }

    @Test fun theArmyIsTwoTapsAwayFromHunter() {
        UserPrefs.tourSeen = TOUR_VERSION
        rule.runOnUiThread { rule.activity.recreate() }
        clear()
        rule.onAllNodes(hasText("SKIP")).let { if (it.fetchSemanticsNodes().isNotEmpty()) { it[0].performClick(); pass() } }
        tab("Hunter")
        shot("realm_bar")
        rule.mainClock.autoAdvance = false
        rule.onNode(hasText("ARMY")).performClick()
        pass(100)
        assertTrue(vm().showRealm)
    }

    @Test fun aQuickNoteTakesOneTapAndIsKeptOnBack() {
        clear()
        rule.onAllNodes(hasText("SKIP")).let { if (it.fetchSemanticsNodes().isNotEmpty()) { it[0].performClick(); pass() } }
        rule.onNode(hasContentDescription("Quick note")).performClick(); pass(600)
        rule.onNode(hasText("✎ QUICK NOTE")).assertExists()
        rule.onNode(hasSetTextAction() and hasText("What's on your mind?")).performTextInput("bring the lab coat")
        pass(300)
        shot("quick_note")
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        pass(500)
        assertTrue(NotesRepo.notes.value.any { it.body == "bring the lab coat" })
        // Discard keeps nothing.
        rule.onNode(hasContentDescription("Quick note")).performClick(); pass(600)
        rule.onNode(hasSetTextAction() and hasText("What's on your mind?")).performTextInput("never mind this")
        rule.onNode(hasText("DISCARD")).performClick(); pass(400)
        assertFalse(NotesRepo.notes.value.any { it.body == "never mind this" })
    }
}
