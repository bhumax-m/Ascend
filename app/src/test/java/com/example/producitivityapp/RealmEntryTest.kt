package com.example.producitivityapp

import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import com.example.producitivityapp.data.GameState
import com.example.producitivityapp.data.Player
import com.example.producitivityapp.data.Storage
import com.example.producitivityapp.ui.screens.TOUR_VERSION
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The two secret ways into the Shadow Realm work in the real app. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RealmEntryTest {
    init {
        freshViewModels()
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        Storage(ctx).save(GameState(player = Player("Tester"), lastResetDay = java.time.LocalDate.now().toEpochDay()))
        ctx.getSharedPreferences("settings", 0).edit().putInt("tourSeen", TOUR_VERSION).putBoolean("quotes", false).commit()
        com.example.producitivityapp.prefs.UserPrefs.init(ctx)
        com.example.producitivityapp.prefs.UserPrefs.setCheckIn(false)
    }

    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun vm() = androidx.lifecycle.ViewModelProvider(rule.activity)[GameViewModel::class.java]

    private fun clearMessages() {
        repeat(10) {
            rule.mainClock.advanceTimeBy(2000)
            if (vm().messages.isEmpty()) return
            rule.runOnUiThread { vm().dismissMessage() }
        }
    }

    @Test fun swipingUpOnTheBottomBarOpensTheRealm() {
        clearMessages()
        val bar = rule.onAllNodes(hasText("Hunter"))
        bar[bar.fetchSemanticsNodes().size - 1].performTouchInput { swipeUp(startY = centerY, endY = centerY - 300f) }
        rule.mainClock.advanceTimeBy(2500)
        assertTrue(vm().showRealm)
        rule.onNode(hasText("The shadows do not answer you", substring = true)).assertExists()
    }

    @Test fun typingDevOpensThePanelAndRestoreBringsTheRealSaveBack() {
        clearMessages()
        assertTrue("test build should be debuggable", vm().devAvailable)
        val goldBefore = vm().state.player!!.gold
        val field = rule.onAllNodes(hasSetTextAction())[0]
        field.performTextInput("dev")
        rule.mainClock.advanceTimeBy(300)
        rule.onAllNodes(hasText("ADD", ignoreCase = true))[0].performClick()
        rule.mainClock.advanceTimeBy(500)
        assertTrue(vm().showDev)
        // Looking changes nothing, so no test session yet.
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        org.junit.Assert.assertFalse(com.example.producitivityapp.data.Backup.testing(ctx))
        // Sections start folded: open "Player" first.
        rule.onNode(hasText("PLAYER")).performScrollTo().performClick()
        rule.mainClock.advanceTimeBy(300)
        rule.onNode(hasText("+100 gold", ignoreCase = true)).performScrollTo().performClick()
        rule.mainClock.advanceTimeBy(300)
        org.junit.Assert.assertEquals(goldBefore + 100, vm().state.player!!.gold)
        // The first change kept the real save aside; ending the test brings it back (the app then restarts).
        assertTrue(com.example.producitivityapp.data.Backup.testing(ctx))
        rule.onNode(hasText("Back to real save", ignoreCase = true)).assertExists()
        org.junit.Assert.assertNull(com.example.producitivityapp.data.Backup.endTest(ctx, keep = false))
        org.junit.Assert.assertEquals(goldBefore, Storage(ctx).load().player!!.gold)
        org.junit.Assert.assertFalse(com.example.producitivityapp.data.Backup.testing(ctx))
        assertTrue(vm().state.quests.none { it.title.equals("dev", true) })
    }

    @Test fun typingAriseInQuickGateOpensTheRealm() {
        clearMessages()
        val field = rule.onAllNodes(hasSetTextAction())[0]
        field.performTextInput("arise")
        rule.mainClock.advanceTimeBy(300)
        rule.onAllNodes(hasText("ADD", ignoreCase = true))[0].performClick()
        rule.mainClock.advanceTimeBy(500)
        assertTrue(vm().showRealm)
        assertTrue(vm().state.quests.none { it.title.equals("arise", true) })
    }
}
