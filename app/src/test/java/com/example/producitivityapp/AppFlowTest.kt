package com.example.producitivityapp

import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.example.producitivityapp.data.GameState
import com.example.producitivityapp.data.Player
import com.example.producitivityapp.data.Storage
import com.example.producitivityapp.prefs.UserPrefs
import com.example.producitivityapp.ui.screens.TOUR_VERSION
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Drives the real app: a registered player opens it for the first time and walks the whole tour. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppFlowTest {
    init {
        freshViewModels()
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        Storage(ctx).save(GameState(player = Player("Tester")))
        // The evening check-in would pop up depending on the clock; it has its own tests.
        com.example.producitivityapp.prefs.UserPrefs.init(ctx)
        com.example.producitivityapp.prefs.UserPrefs.setCheckIn(false)
    }

    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun walksTheWholeTour() {
        repeat(60) {
            rule.mainClock.advanceTimeBy(1500)
            val next = hasText("Next", ignoreCase = true) or hasText("Done", ignoreCase = true)
            val button = rule.onAllNodes(next).fetchSemanticsNodes()
            if (button.isNotEmpty()) rule.onAllNodes(next)[0].performClick()
            else if (UserPrefs.tourSeen < TOUR_VERSION) rule.onRoot().performTouchInput { click(center) }
        }
        rule.mainClock.advanceTimeBy(2000)
        assertEquals(TOUR_VERSION, UserPrefs.tourSeen)
    }
}
