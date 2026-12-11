package com.example.producitivityapp

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.example.producitivityapp.data.Army
import com.example.producitivityapp.data.GameState
import com.example.producitivityapp.data.Habit
import com.example.producitivityapp.data.Player
import com.example.producitivityapp.data.Sanctuary
import com.example.producitivityapp.data.Shadow
import com.example.producitivityapp.data.ShadowGrade
import com.example.producitivityapp.data.ShadowSource
import com.example.producitivityapp.data.Species
import com.example.producitivityapp.data.Stage
import com.example.producitivityapp.data.Stat
import com.example.producitivityapp.data.SystemMessage
import com.example.producitivityapp.data.RaidResult
import com.example.producitivityapp.fx.CinematicHost
import com.example.producitivityapp.fx.CommanderBackdrop
import com.example.producitivityapp.fx.PlantIcon
import com.example.producitivityapp.prefs.UserPrefs
import com.example.producitivityapp.ui.components.SystemBackground
import com.example.producitivityapp.ui.screens.SanctuaryScreen
import com.example.producitivityapp.ui.screens.StatusScreen
import com.example.producitivityapp.ui.theme.AppTheme
import com.example.producitivityapp.ui.theme.ProducitivityAppTheme
import com.example.producitivityapp.ui.theme.ThemeState
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate

/** The Sanctuary, its raids, themes and the commander backdrop. Leaves pictures in build/reports. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h850dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SanctuaryScenesTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val today = LocalDate.now().toEpochDay()

    @Before fun setUp() { UserPrefs.init(rule.activity) }
    @After fun tearDown() { ThemeState.current = AppTheme.SYSTEM; ThemeState.chosen = AppTheme.SYSTEM; ThemeState.unlockAll = false }

    private fun shot(name: String) {
        val view = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width.coerceAtLeast(1), view.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(Canvas(bmp)) }
        File("build/reports").mkdirs()
        File("build/reports/$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun sh(id: Long, stat: Stat, grade: ShadowGrade, power: Int) = Shadow(id, "Shadow of Task $id", stat, ShadowSource.DUNGEON, "t", today - 5, power = power, grade = grade)
    private val army = Army(unlocked = true, mana = 400, maxMana = 400, starterGiven = true,
        shadows = listOf(sh(1, Stat.VIT, ShadowGrade.COMMANDER, 900), sh(2, Stat.INT, ShadowGrade.KNIGHT, 350), sh(3, Stat.AGI, ShadowGrade.SOLDIER, 40)))

    private fun habit(id: Long, name: String, stat: Stat, done: Int, missed: Int = 0) =
        Habit(id, name, stat = stat, createdDay = today - 60, done = (today - done - missed until today - missed).toSet())

    @Test fun everyPlantAtEveryStage() {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            Column(Modifier.fillMaxSize().background(Color(0xFF071022))) {
                Species.entries.forEach { sp -> Row { Stage.entries.forEach { st -> PlantIcon(sp, st, Modifier.size(78.dp, 110.dp), seed = sp.ordinal) } } }
                Row { Species.entries.forEach { sp -> PlantIcon(sp, Stage.BLOOM, Modifier.size(78.dp, 110.dp), droop = .6f) } }
            }
        }
        rule.mainClock.advanceTimeBy(500)
        shot("plants")
    }

    @Test fun theSanctuary() {
        rule.mainClock.autoAdvance = false
        val s = GameState(
            player = Player("T", level = 12), lastResetDay = today, army = army, sanctuary = Sanctuary(firstRaid = true),
            habits = listOf(habit(1, "Read", Stat.INT, 15), habit(2, "Gym", Stat.STR, 8), habit(3, "Stretch", Stat.AGI, 4, missed = 1), habit(4, "Meditate", Stat.SEN, 22)),
        )
        rule.setContent { SanctuaryScreen(s, {}, { _, _ -> }, { _, _ -> }) }
        rule.mainClock.advanceTimeBy(800)
        shot("sanctuary")
        rule.onNode(hasText("Gym")).performClick()
        rule.mainClock.advanceTimeBy(800)
        rule.onNode(hasText("Guard", substring = true, ignoreCase = true).and(hasText("GUARD"))).assertExists()
    }

    private fun scene(m: SystemMessage, vararg at: Pair<Long, String>) {
        rule.mainClock.autoAdvance = false
        rule.setContent { Box(Modifier.fillMaxSize().background(Color.Black)) { CinematicHost(m) {} } }
        var now = 0L
        at.forEach { (ms, name) -> rule.mainClock.advanceTimeBy(ms - now); now = ms; shot(name) }
    }

    @Test fun aRaidDefended() = scene(SystemMessage.SanctuaryRaid(listOf(RaidResult("Read", Species.MOON_LILY, Stage.BLOOM, army.shadows[0].snap, false))),
        1100L to "raid_coming", 2600L to "raid_defended")

    @Test fun aRaidLost() = scene(SystemMessage.SanctuaryRaid(listOf(RaidResult("Stretch", Species.WINDREED, Stage.SPROUT, null, true))), 2600L to "raid_lost")

    @Test fun theFirstRaid() = scene(SystemMessage.FirstRaid("Read", Species.MOON_LILY, Stage.SPROUT, sh(9, Stat.STR, ShadowGrade.SOLDIER, 20).snap, true),
        1800L to "first_eyes", 3300L to "first_creep", 5000L to "first_arise", 7400L to "first_done")

    @Test fun aThemeWithItsCommander() {
        rule.mainClock.autoAdvance = false
        ThemeState.current = AppTheme.GUARDIAN
        rule.setContent { ProducitivityAppTheme { SystemBackground { CommanderBackdrop(AppTheme.GUARDIAN, army) } } }
        rule.mainClock.advanceTimeBy(1500)
        shot("theme_guardian")
    }

    @Config(qualifiers = "w400dp-h2000dp-mdpi")
    @Test fun theHunterTabAndItsThemes() {
        rule.mainClock.autoAdvance = false
        ThemeState.chosen = AppTheme.MAGE; ThemeState.current = AppTheme.MAGE
        val s = GameState(player = Player("T", level = 12, statPoints = 3), lastResetDay = today, army = army, sanctuary = Sanctuary(firstRaid = true),
            habits = listOf(habit(1, "Read", Stat.INT, 15), habit(2, "Stretch", Stat.AGI, 4, missed = 1)))
        var opened = ""
        rule.setContent {
            ProducitivityAppTheme {
                SystemBackground {
                    com.example.producitivityapp.ui.screens.HunterScreen(s, { opened = "army" }, { opened = "sanctuary" }, { opened = "shop" }, { opened = "status" }, { opened = "notes" }, null, Modifier.fillMaxSize())
                }
            }
        }
        rule.mainClock.advanceTimeBy(1500)
        shot("hunter")
        rule.onNode(hasText("1 thirsty")).assertExists()
        rule.onNode(hasText("3 points to spend")).assertExists()
        rule.onNode(hasText("SANCTUARY")).performClick()
        assert(opened == "sanctuary")
        rule.onNode(hasText("Themes")).performClick()
        rule.mainClock.advanceTimeBy(500)
        rule.onNode(hasText("NIGHTSHADE")).performClick() // locked: nothing happens
        rule.onNode(hasText("VERDANT WARD")).performClick()
        rule.mainClock.advanceTimeBy(500)
        shot("themes_panel")
        assert(ThemeState.chosen == AppTheme.GUARDIAN)
    }

    @Config(qualifiers = "w400dp-h3200dp-mdpi")
    @Test fun growthExplainsItselfFromItsInfoButton() {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            ProducitivityAppTheme { SystemBackground { StatusScreen(Player("T", level = 12), emptyMap(), emptySet(), today, {}, {}, {}, {}, Modifier.fillMaxSize(), army = army) } }
        }
        rule.mainClock.advanceTimeBy(1500)
        rule.onNode(hasText("THE GOLD LINE")).assertDoesNotExist()
        rule.onNode(hasText("ⓘ")).performClick()
        rule.mainClock.advanceTimeBy(600)
        rule.onNode(hasText("THE GOLD LINE")).assertExists()
    }
}
