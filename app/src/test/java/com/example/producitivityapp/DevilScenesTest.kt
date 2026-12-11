package com.example.producitivityapp

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.producitivityapp.data.Army
import com.example.producitivityapp.data.Devil
import com.example.producitivityapp.data.GameLogic
import com.example.producitivityapp.data.GameState
import com.example.producitivityapp.data.Player
import com.example.producitivityapp.data.Reward
import com.example.producitivityapp.data.Shadow
import com.example.producitivityapp.data.ShadowGrade
import com.example.producitivityapp.data.ShadowSource
import com.example.producitivityapp.data.Stat
import com.example.producitivityapp.data.SystemMessage
import com.example.producitivityapp.data.ExtractionOffer
import com.example.producitivityapp.fx.CinematicHost
import com.example.producitivityapp.guard.AppGuard
import com.example.producitivityapp.prefs.UserPrefs
import com.example.producitivityapp.ui.screens.ShadowRealm
import com.example.producitivityapp.ui.screens.ShopScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate

/** The devil's corner of the Shop and his scenes. Leaves pictures in build/reports. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h850dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DevilScenesTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val today = LocalDate.now().toEpochDay()

    @Before fun setUp() { UserPrefs.init(rule.activity); UserPrefs.armyGuideSeen = true; AppGuard.init(rule.activity) }

    private val marshal = Shadow(4, "Shadow of Deadlift Day", Stat.STR, ShadowSource.DUNGEON, "A-rank dungeon", today - 9, power = 900, grade = ShadowGrade.COMMANDER)
    private fun army() = Army(unlocked = true, hardClears = 12, mana = 300, maxMana = 300, nextId = 90, manaLevel = 12,
        shadows = listOf(marshal, marshal.copy(id = 5, name = "Shadow of Essay", stat = Stat.INT, power = 40, grade = ShadowGrade.SOLDIER)))

    private fun shot(name: String, dialog: Boolean = false) {
        val roots = android.view.inspector.WindowInspector.getGlobalWindowViews()
        val view = if (dialog) roots.last() else rule.activity.window.decorView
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

    @Test fun theDealIsSigned() = scene(SystemMessage.LoanTaken(60, today + 7), 2400L to "devil_sign", 3700L to "devil_gold")
    @Test fun heCollects() = scene(SystemMessage.LoanLate(118, marshal.snap), 2600L to "devil_chains", 3900L to "devil_drag")
    @Test fun heCollectsWithNoArmy() = scene(SystemMessage.LoanLate(118, null), 3900L to "devil_late_alone")
    @Test fun theDebtIsPaid() = scene(SystemMessage.LoanRepaid(118, marshal.snap), 1300L to "devil_burn", 2100L to "devil_break", 3500L to "devil_free")

    @Test fun borrowingAndPayingInTheShop() {
        rule.mainClock.autoAdvance = false
        var s by mutableStateOf(GameState(
            player = Player("T", level = 12, gold = 12), lastResetDay = today, army = army(),
            rewards = listOf(Reward(1, "15 min of YouTube", 30, passMinutes = 15), Reward(2, "Episode", 40)),
        ))
        rule.setContent {
            Box(Modifier.fillMaxSize().background(Color(0xFF050B18))) {
                ShopScreen(s.player!!.gold, s.rewards, { s = GameLogic.buyReward(s, it).state }, {}, {}, {}, army = s.army,
                    state = s, onBorrow = { s = Devil.borrow(s, it).state }, onRepay = { s = Devil.repay(s, it).state })
            }
        }
        rule.mainClock.advanceTimeBy(1500)
        rule.onNode(hasText("Borrow 30 G", ignoreCase = true)).performScrollTo()
        rule.mainClock.advanceTimeBy(300)
        shot("devil_offer")
        rule.onNode(hasText("+")).performScrollTo().performClick(); rule.mainClock.advanceTimeBy(200)
        rule.onNode(hasText("Borrow 40 G", ignoreCase = true)).performScrollTo().performClick()
        rule.mainClock.advanceTimeBy(2500)
        assertNull(s.loan) // nothing is signed by a single tap
        shot("devil_confirm", dialog = true)
        rule.onNode(hasText("Sign", ignoreCase = true)).performClick()
        rule.mainClock.advanceTimeBy(900)
        assertNotNull(s.loan); assertEquals(52, s.player!!.gold)
        rule.onNode(hasText("You owe 40 G")).performScrollTo()
        rule.mainClock.advanceTimeBy(300)
        shot("devil_debt")
        rule.onNode(hasText("Borrowed gold: pass 1 of 2")).assertExists()
        rule.onNode(hasText("Pay all 40 G", ignoreCase = true)).performScrollTo().performClick()
        rule.mainClock.advanceTimeBy(600)
        assertNull(s.loan); assertEquals(12, s.player!!.gold)
        rule.onNode(hasText("He lends again in 7 days", ignoreCase = true)).assertExists()
        s = Devil.devLate(Devil.borrow(s.copy(lastLoanDay = Devil.NEVER), 50).state).state
        rule.mainClock.advanceTimeBy(900)
        rule.onNode(hasText("He holds Shadow of Deadlift Day.")).performScrollTo()
        rule.mainClock.advanceTimeBy(300)
        shot("devil_overdue")
    }

    @Test fun theRealmShowsTheHostageAndTodaysLimit() {
        rule.mainClock.autoAdvance = false
        val a = army().let { it.copy(shadows = it.shadows.drop(1), hostage = marshal, ariseDay = today, ariseCount = 2,
            offers = listOf(ExtractionOffer(60, "Shadow of Lab Report", Stat.INT, ShadowSource.DUNGEON, "B-rank dungeon", 3, 20, false, today))) }
        var asked = 0
        rule.setContent { ShadowRealm(a, Player("T", level = 15), emptyList(), today, {}, { asked++ }, {}, {}, {}, { _, _ -> }, {}) }
        rule.mainClock.advanceTimeBy(3300)
        rule.onNode(hasText("HELD BY THE DEVIL")).assertExists()
        rule.onNode(hasText("2 / 20")).assertExists()
        shot("realm_hostage")
        rule.onNode(hasText("AWAITING", substring = true)).performClick()
        rule.mainClock.advanceTimeBy(500)
        rule.onNode(hasText("TOMORROW")).performClick()
        rule.mainClock.advanceTimeBy(200)
        assertEquals(0, asked)
        shot("realm_spent")
    }
}
