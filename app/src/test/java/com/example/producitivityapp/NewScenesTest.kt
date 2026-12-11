package com.example.producitivityapp

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.example.producitivityapp.data.Army
import com.example.producitivityapp.data.GameState
import com.example.producitivityapp.data.Player
import com.example.producitivityapp.data.Shadow
import com.example.producitivityapp.data.ShadowGrade
import com.example.producitivityapp.data.ShadowLogic
import com.example.producitivityapp.data.ShadowSource
import com.example.producitivityapp.data.Stat
import com.example.producitivityapp.data.SystemMessage
import com.example.producitivityapp.fx.CinematicHost
import com.example.producitivityapp.fx.ManualBattle
import com.example.producitivityapp.prefs.UserPrefs
import com.example.producitivityapp.ui.components.HunterPortrait
import com.example.producitivityapp.ui.components.PortraitGrid
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
import kotlin.random.Random

/** The naming and revival scenes, a battle fought by hand, the hunter pictures. Leaves pictures in build/reports. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h850dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NewScenesTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val today = LocalDate.now().toEpochDay()

    @Before fun setUp() { UserPrefs.init(rule.activity) }

    private fun shot(name: String) {
        val view = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width.coerceAtLeast(1), view.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(Canvas(bmp)) }
        File("build/reports").mkdirs()
        File("build/reports/$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun scene(m: SystemMessage, vararg at: Pair<Long, String>) {
        rule.mainClock.autoAdvance = false
        rule.setContent { Box(Modifier.fillMaxSize().background(Color.Black)) { CinematicHost(m) {} } }
        var now = 0L
        at.forEach { (ms, name) -> rule.mainClock.advanceTimeBy(ms - now); now = ms; shot(name) }
    }

    private fun sh(id: Long, stat: Stat, power: Int, grade: ShadowGrade = ShadowGrade.SOLDIER) =
        Shadow(id, "Shadow of Task $id", stat, ShadowSource.DUNGEON, "test", today - 5, power = power, grade = grade)

    @Test fun aNameIsBestowed() {
        val s = sh(3, Stat.VIT, 900, ShadowGrade.COMMANDER).snap
        // "VESPER" has 6 letters: written by 1300 + 6 × 170 = 2320.
        scene(SystemMessage.ShadowNamed(s, "Vesper"), 700L to "name_kneel", 1900L to "name_letters", 2700L to "name_flare", 4600L to "name_done")
    }

    @Test fun aShadowReturnsFromTheFallen() =
        scene(SystemMessage.ShadowRevived(sh(4, Stat.AGI, 0).snap, 40), 1000L to "revive_crack", 1600L to "revive_burst", 2900L to "revive_form", 5200L to "revive_done")

    @Test fun aBattleFoughtByHand() {
        rule.mainClock.autoAdvance = false
        val army = Army(unlocked = true, mana = 300, maxMana = 300, nextId = 20,
            shadows = listOf(sh(1, Stat.STR, 120), sh(2, Stat.VIT, 100), sh(3, Stat.INT, 90)))
        val (_, m0) = ShadowLogic.battle(army, Player("T", level = 30), 3, weekly = false, rnd = Random(4), today = today)
        val m = m0!!
        var result: Pair<Int, Int>? = null
        rule.setContent { ManualBattle(m, 0) { p, s -> result = p to s } }
        rule.mainClock.advanceTimeBy(600)
        shot("manual_choose")
        // Send every glowing shadow in, guarding each time the boss winds up, until it ends.
        fun ended() = rule.onAllNodes(hasText("VICTORY")).fetchSemanticsNodes().isNotEmpty() || rule.onAllNodes(hasText("DEFEAT")).fetchSemanticsNodes().isNotEmpty()
        var guard = 0
        repeat(40) {
            if (result != null) return@repeat
            // Tap each shadow in turn; only the ones still to act this round answer.
            val send = rule.onAllNodes(hasContentDescription("Send", substring = true)).fetchSemanticsNodes()
            for (i in send.indices) {
                rule.onAllNodes(hasContentDescription("Send", substring = true))[i].performClick()
                rule.mainClock.advanceTimeBy(1100)
                if (rule.onAllNodes(hasText("GUARD")).fetchSemanticsNodes().isNotEmpty() || ended()) break
            }
            if (rule.onAllNodes(hasText("GUARD")).fetchSemanticsNodes().isNotEmpty()) {
                rule.mainClock.advanceTimeBy(1000)
                if (guard == 0) shot("manual_guard")
                rule.onNode(hasText("GUARD")).performClick(); guard++
                rule.mainClock.advanceTimeBy(1500)
            }
            if (ended()) {
                rule.mainClock.advanceTimeBy(1500)
                shot("manual_end")
                rule.onNode(hasText(if (m.won) "VICTORY" else "DEFEAT")).performClick()
                rule.mainClock.advanceTimeBy(300)
            }
        }
        assertNotNull("the battle ended", result)
        assertEquals(guard, result!!.second)
        assertTrue(result!!.first in 0..result!!.second)
    }

    @Test fun hunterPictures() {
        rule.mainClock.autoAdvance = false
        var picked = ""
        rule.setContent { Column(Modifier.fillMaxSize().background(Color(0xFF050B18)).padding(16.dp)) { PortraitGrid(HunterPortrait.STUDENT_WOMAN.key) { picked = it } } }
        rule.mainClock.advanceTimeBy(400)
        shot("hunter_pictures")
        rule.onAllNodes(hasContentDescription("Profile picture"))[0].performClick()
        assertEquals(HunterPortrait.HUNTER_MAN.key, picked)
    }

    // ---------------------------------------------------------------- rules

    @Test fun theArmyStartsWithOneFreeShadow() {
        val p = Player("T", level = ShadowLogic.UNLOCK_LEVEL)
        val (a, _) = ShadowLogic.sync(Army(hardClears = ShadowLogic.UNLOCK_HARD_CLEARS), p)
        assertTrue(a.unlocked)
        assertEquals(ShadowLogic.STARTER_NAME, a.shadows.single().name)
        assertTrue(a.starterGiven)
        // Only once: losing it doesn't bring a new one.
        val (b, _) = ShadowLogic.sync(a.copy(shadows = emptyList()), p)
        assertTrue(b.shadows.isEmpty())
        // An army that already has shadows gets none.
        val (c, _) = ShadowLogic.sync(Army(unlocked = true, shadows = listOf(sh(1, Stat.STR, 5))), p)
        assertEquals(1, c.shadows.size)
    }

    @Test fun guardsSpareInjuriesOrALife() {
        val army = Army(unlocked = true, mana = 300, maxMana = 300, nextId = 20, shadows = listOf(sh(1, Stat.STR, 50), sh(2, Stat.VIT, 40), sh(3, Stat.INT, 30)))
        val p = Player("T", level = 10)
        val (won, wm) = ShadowLogic.battle(army, p, 1, weekly = false, rnd = Random(2), today = today, forceWin = true)
        val hurt = wm!!.injured
        assertTrue(hurt.isNotEmpty())
        val spared = ShadowLogic.spared(wm, perfect = 1, strikes = 3)
        assertEquals(hurt.take(1), spared.healed)
        val healed = ShadowLogic.applySpared(won, spared)
        assertTrue(healed.shadows.single { it.displayName == hurt.first() }.injured.not())
        val (lost, lm) = ShadowLogic.battle(army, p, 3, weekly = false, rnd = Random(2), today = today, forceWin = false)
        val dead = lm!!.fallen.first()
        val strikes = lm.beats.count { it.actor < 0 }
        assertNull(ShadowLogic.spared(lm, strikes - 1, strikes).saved)
        val saved = ShadowLogic.spared(lm, strikes, strikes)
        assertEquals(dead, saved.saved)
        val back = ShadowLogic.applySpared(lost, saved)
        assertTrue(back.shadows.any { it.displayName == dead && it.injured })
        assertTrue(back.fallen.none { it.shadow.displayName == dead })
    }

    @Test fun revivingQueuesItsScene() {
        val army = Army(unlocked = true, mana = 300, maxMana = 300, nextId = 20, shadows = listOf(sh(1, Stat.STR, 50)))
        val (lost, _) = ShadowLogic.battle(army.copy(shadows = army.shadows + sh(2, Stat.AGI, 10)), Player("T", level = 10), 3, false, Random(1), today, forceWin = false)
        assertTrue(lost.fallen.isNotEmpty())
        val st = GameState(player = Player("T", level = 10), lastResetDay = today, army = lost)
        val after = ShadowLogic.revive(st.army, 0, emptyList())
        assertEquals(lost.fallen.size - 1, after.fallen.size)
    }
}
