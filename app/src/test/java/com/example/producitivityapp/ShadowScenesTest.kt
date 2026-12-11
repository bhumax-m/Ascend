package com.example.producitivityapp

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.example.producitivityapp.data.Army
import com.example.producitivityapp.data.FallenShadow
import com.example.producitivityapp.data.Player
import com.example.producitivityapp.data.Shadow
import com.example.producitivityapp.data.ShadowGrade
import com.example.producitivityapp.data.ShadowLogic
import com.example.producitivityapp.data.ShadowSource
import com.example.producitivityapp.data.Stat
import com.example.producitivityapp.data.SystemMessage
import com.example.producitivityapp.fx.CinematicHost
import com.example.producitivityapp.fx.DyingShadow
import com.example.producitivityapp.fx.EnemySprites
import com.example.producitivityapp.fx.FullScreenCanvas
import com.example.producitivityapp.fx.TutorialBattle
import com.example.producitivityapp.fx.drawEnemy
import com.example.producitivityapp.prefs.UserPrefs
import com.example.producitivityapp.ui.screens.FallenMiniCard
import com.example.producitivityapp.ui.screens.ShadowRealm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate

/** The realm's cards, deaths, namings, enemies and first fight. Leaves pictures in build/reports. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h850dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ShadowScenesTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val today = LocalDate.now().toEpochDay()

    @Before fun setUp() { UserPrefs.init(rule.activity); UserPrefs.armyGuideSeen = true }

    private fun s(id: Long, stat: Stat, g: ShadowGrade, power: Int) =
        Shadow(id, "Shadow of Task $id", stat, ShadowSource.DUNGEON, "A-rank dungeon \"Task $id\"", today - 12, power = power, grade = g, kills = 7, loyalty = 88)

    private fun army() = Army(
        unlocked = true, hardClears = 12, mana = 400, maxMana = 400, nextId = 90,
        shadows = listOf(s(1, Stat.STR, ShadowGrade.COMMANDER, 900), s(2, Stat.INT, ShadowGrade.KNIGHT, 320), s(3, Stat.AGI, ShadowGrade.SOLDIER, 20), s(4, Stat.VIT, ShadowGrade.MARSHAL, 2100)),
        fallen = (10L..18L).map { FallenShadow(s(it, Stat.entries[(it % 5).toInt()], ShadowGrade.entries[(it % 5).toInt()], 50), today - it, "Fell to The Sloth Wraith", it % 4 != 0L) },
    )

    private fun shot(name: String, dialog: Boolean = false) {
        val roots = android.view.inspector.WindowInspector.getGlobalWindowViews()
        val view = if (dialog) roots.last() else rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width.coerceAtLeast(1), view.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(Canvas(bmp)) }
        File("build/reports").mkdirs()
        File("build/reports/$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun realm(a: Army, onRename: (Long, String) -> Unit = { _, _ -> }) {
        rule.mainClock.autoAdvance = false
        rule.setContent { ShadowRealm(a, Player("T", level = 15), emptyList(), today, {}, {}, {}, {}, {}, onRename, {}) }
    }

    @Test fun everyEnemyHasItsPictureAndBreaksApart() {
        rule.mainClock.autoAdvance = false
        val res = rule.activity.resources
        Stat.entries.forEach { st -> EnemySprites.of(res, st).let { assertEquals(768, it.body.first().height); assertEquals(3, it.glow.size) } }
        rule.setContent {
            Column(Modifier.fillMaxSize().background(Color(0xFF120306))) {
                listOf(0f, .35f).forEach { sh ->
                    Row(Modifier.weight(1f)) {
                        Stat.entries.forEach { st ->
                            val e = EnemySprites.of(res, st)
                            Box(Modifier.weight(1f).fillMaxSize()) { FullScreenCanvas { drawEnemy(e, Offset(center.x, size.height * .9f), size.width * 1.55f, 900f, 1f, sh, 5) } }
                        }
                    }
                }
            }
        }
        rule.mainClock.advanceTimeBy(200)
        shot("enemies")
    }

    @Test fun battlesShowTheBossAndThenTheDead() {
        rule.mainClock.autoAdvance = false
        val a = army()
        val (_, m) = ShadowLogic.battle(a, Player("T", level = 12), 1, true, kotlin.random.Random(4), today, forceWin = false)
        var done = false
        rule.setContent { CinematicHost(m!!) { done = true } }
        rule.mainClock.advanceTimeBy(3600)
        shot("battle")
        rule.onRoot().performTouchInput { click(center) }
        rule.mainClock.advanceTimeBy(2600)
        rule.onRoot().performTouchInput { click(center) }
        rule.mainClock.advanceTimeBy(1700)
        rule.onNode(hasText("FALLEN IN BATTLE")).assertExists()
        rule.onNode(hasText(m!!.fallen.first().uppercase())).assertExists()
        shot("death_cracking")
        rule.mainClock.advanceTimeBy(1300)
        shot("death_crumbling")
        assertTrue(!done)
        repeat(m.fallen.size) { rule.onRoot().performTouchInput { click(center) }; rule.mainClock.advanceTimeBy(2500) }
        assertTrue(done)
    }

    @Test fun aDeathFromStartToEnd() {
        rule.mainClock.autoAdvance = false
        val one = s(5, Stat.STR, ShadowGrade.KNIGHT, 300).snap
        val two = s(6, Stat.INT, ShadowGrade.MARSHAL, 2300).snap
        rule.setContent {
            Column(Modifier.fillMaxSize().background(Color(0xFF080512))) {
                listOf(one, two).forEach { sn -> listOf(listOf(.1f, .25f, .4f), listOf(.6f, .72f, .85f)).forEach { row ->
                    Row { row.forEach { k -> DyingShadow(sn, k, Modifier.size(130.dp, 200.dp)) } }
                } }
            }
        }
        rule.mainClock.advanceTimeBy(300)
        shot("death_stages")
    }

    @Test fun namingShowsTheSoldierAndItsName() {
        rule.mainClock.autoAdvance = false
        val c = s(1, Stat.STR, ShadowGrade.COMMANDER, 900)
        rule.setContent { CinematicHost(SystemMessage.ShadowNamed(c.snap, "Vesper")) {} }
        rule.mainClock.advanceTimeBy(1800)
        shot("naming_letters")
        rule.mainClock.advanceTimeBy(1900)
        rule.onNode(hasText("A NAME IS GIVEN")).assertExists()
        shot("naming_done")
    }

    @Test fun theDeckSwipesAndNamesFromTheCard() {
        var named = ""
        realm(army()) { _, n -> named = n }
        rule.mainClock.advanceTimeBy(3200)
        shot("realm")
        // The Marshal stands first; its card opens, and the Commander's peeks in from the side.
        rule.onNode(hasText("Shadow of Task 4")).performScrollTo().performClick()
        rule.mainClock.advanceTimeBy(2800)
        rule.onNode(hasText("‹  1 / 4  ›")).assertExists()
        shot("deck", dialog = true)
        rule.onNode(hasText("ARISEN")).assertExists()
        rule.onNode(hasText("‹  1 / 4  ›")).assertExists()
        val card = rule.onNode(hasText("SHADOW OF TASK 4"))
        card.performTouchInput { down(center) }
        repeat(12) { card.performTouchInput { moveBy(Offset(-30f, 0f)) }; rule.mainClock.advanceTimeBy(16) }
        card.performTouchInput { up() }
        rule.mainClock.advanceTimeBy(1500)
        rule.onNode(hasText("‹  2 / 4  ›")).assertExists()
        rule.onNode(hasText("SHADOW OF TASK 1")).assertExists()
        shot("deck2", dialog = true)
        rule.onNode(hasText("Give it a name", ignoreCase = true)).performScrollTo().performClick()
        rule.mainClock.advanceTimeBy(300)
        rule.onNode(androidx.compose.ui.test.hasSetTextAction()).performTextInput("Igor")
        rule.mainClock.advanceTimeBy(200)
        rule.onNode(hasText("Bestow name", ignoreCase = true)).performScrollTo().performClick()
        rule.mainClock.advanceTimeBy(900)
        assertEquals("Igor", named)
        rule.onNode(hasText("BESTOWING A NAME")).assertExists()
    }

    @Test fun fallenCardsAreCrackedOnTheWallAndWhenOpened() {
        realm(army())
        rule.mainClock.advanceTimeBy(3200)
        rule.onNode(hasText("FALLEN", substring = true)).performClick()
        rule.mainClock.advanceTimeBy(500)
        shot("fallen_wall")
        rule.onAllNodes(hasText("†", substring = true))[1].performScrollTo().performClick()
        rule.mainClock.advanceTimeBy(2800)
        rule.onNode(hasText("FELL")).assertExists()
        shot("fallen_card", dialog = true)
    }

    @Test fun everyKindOfCrack() {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            Column(Modifier.fillMaxSize().background(Color.Black).padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                (0 until 4).forEach { r -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { (0 until 3).forEach { c ->
                    // Ids chosen so that the twelve cards cover every kind of break twice.
                    val want = (r * 3 + c) % 6
                    val sh = generateSequence(100L + r * 40 + c) { it + 1 }.map { s(it, Stat.entries[(it % 5).toInt()], ShadowGrade.entries[(it % 5).toInt()], 50) }
                        .first { com.example.producitivityapp.fx.Cracks.of(it.seed).variant == want }
                    FallenMiniCard(FallenShadow(sh, today, "", c != 2), Modifier.weight(1f)) {}
                } } }
            }
        }
        rule.mainClock.advanceTimeBy(200)
        shot("cracks")
    }

    @Test fun theFirstFightCanBeWon() {
        rule.mainClock.autoAdvance = false
        var done = false
        val a = army()
        rule.setContent { TutorialBattle(a) { done = true } }
        rule.mainClock.advanceTimeBy(2000)
        shot("first_fight")
        var guard = false
        for (i in 0 until 12) {
            if (rule.onAllNodes(hasText("VICTORY")).fetchSemanticsNodes().isNotEmpty()) break
            val ready = rule.onAllNodes(hasContentDescription("Send", substring = true) and androidx.compose.ui.test.isEnabled())
            if (ready.fetchSemanticsNodes().isNotEmpty()) ready[0].performClick()
            rule.mainClock.advanceTimeBy(1200)
            val g = rule.onAllNodes(hasText("GUARD"))
            if (g.fetchSemanticsNodes().isNotEmpty()) {
                if (!guard) shot("first_fight_guard")
                rule.mainClock.advanceTimeBy(900)
                rule.onNode(hasText("GUARD")).performClick()
                guard = true
            }
            rule.mainClock.advanceTimeBy(2200)
        }
        assertTrue(guard)
        rule.onNode(hasText("VICTORY")).assertExists()
        rule.mainClock.advanceTimeBy(1500)
        rule.onRoot().performTouchInput { click(center) }
        rule.mainClock.advanceTimeBy(100)
        assertTrue(done)
    }

    @Test fun theArmyGuideMovesOnWhenYouDoWhatItAsks() {
        UserPrefs.armyGuideSeen = false
        realm(army())
        rule.mainClock.advanceTimeBy(3300)
        fun next() { rule.onNode(hasText("NEXT")).performClick(); rule.mainClock.advanceTimeBy(600) }
        next()
        rule.onNode(hasText("SHADOW CARDS")).assertExists()
        shot("army_guide")
        // Touches reach the realm behind the guide.
        rule.onNode(hasText("Shadow of Task 4")).performClick(); rule.mainClock.advanceTimeBy(2600)
        rule.onNode(hasText("CLOSE")).performClick(); rule.mainClock.advanceTimeBy(1500)
        rule.onAllNodes(hasText("AWAITING", substring = true))[0].performClick(); rule.mainClock.advanceTimeBy(1500)
        rule.onNode(hasText("EXTRACTION")).assertExists()
        rule.onAllNodes(hasText("FALLEN", substring = true))[0].performClick(); rule.mainClock.advanceTimeBy(1500)
        rule.onNode(hasText("LOYALTY & THE FALLEN")).assertExists()
        next()
        rule.onNode(hasText("YOUR FIRST BATTLE")).assertExists()
        rule.onNode(hasText("⚔ FIGHT")).performClick(); rule.mainClock.advanceTimeBy(2000)
        rule.onNode(hasText("STRAY HOUND")).assertExists()
        rule.onNode(hasText("SKIP FIGHT")).performClick(); rule.mainClock.advanceTimeBy(1500)
        rule.onNode(hasText("THE WAY BACK")).assertExists()
        rule.onNode(hasText("ANY PAGE")).assertExists()
        next()
        rule.onNode(hasText("SHADOW MARKET")).assertExists()
        rule.onNode(hasText("DONE")).performClick(); rule.mainClock.advanceTimeBy(400)
        assertTrue(UserPrefs.armyGuideSeen)
    }
}
