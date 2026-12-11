package com.example.producitivityapp

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.Modifier
import androidx.compose.foundation.verticalScroll
import androidx.test.core.app.ApplicationProvider
import com.example.producitivityapp.data.Player
import com.example.producitivityapp.data.Quote
import com.example.producitivityapp.data.SystemMessage
import com.example.producitivityapp.fx.CinematicHost
import com.example.producitivityapp.prefs.UserPrefs
import com.example.producitivityapp.ui.screens.StatusScreen
import com.example.producitivityapp.ui.screens.TOUR
import com.example.producitivityapp.ui.screens.TourOverlay
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/** Renders real screens on the JVM so crashes show up as test failures with a stack trace. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ScreensSmokeTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() {
        UserPrefs.init(ApplicationProvider.getApplicationContext())
    }

    @Test fun statusScreenRenders() {
        rule.setContent {
            StatusScreen(Player("Tester"), emptyMap(), emptySet(), LocalDate.now().toEpochDay(), {}, {}, {}, {})
        }
        rule.mainClock.advanceTimeBy(3000)
        rule.waitForIdle()
    }

    @Test fun quoteSurvivesEarlyTaps() {
        var done = 0
        rule.mainClock.autoAdvance = false
        rule.setContent { CinematicHost(SystemMessage.DailyQuote(Quote("Discipline is choosing what you want most.", "Someone")), onDone = { done++ }) }
        rule.mainClock.advanceTimeBy(450)
        rule.onRoot().performTouchInput { click() }
        rule.mainClock.advanceTimeBy(100)
        // The first tap only finishes the line.
        assertEquals(0, done)
        rule.onNode(androidx.compose.ui.test.hasText("TAP TO CONTINUE", substring = true)).assertExists()
        rule.onRoot().performTouchInput { click() }
        rule.onRoot().performTouchInput { click() }
        rule.mainClock.advanceTimeBy(8000)
        assertEquals(1, done)
    }

    @Test fun habitEditorOpensEveryLine() {
        val today = LocalDate.now().toEpochDay()
        val habits = listOf(com.example.producitivityapp.data.Habit(id = 1, name = "Read", createdDay = today - 10))
        rule.setContent {
            com.example.producitivityapp.ui.screens.HabitsScreen(habits, today, 1, { _, _, _ -> }, {}, { _, _ -> }, {}, false)
        }
        rule.mainClock.advanceTimeBy(1500)
        val all = rule.onAllNodes(androidx.compose.ui.test.hasText("Read"))
        all[all.fetchSemanticsNodes().size - 1].performScrollTo().performClick()
        rule.mainClock.advanceTimeBy(800)
        listOf("Repeat", "Goal", "Trains", "Reminder", "Colour", "Check in").forEach {
            rule.onNode(androidx.compose.ui.test.hasText(it)).performScrollTo().performClick()
            rule.mainClock.advanceTimeBy(500)
        }
        rule.onNode(androidx.compose.ui.test.hasText(com.example.producitivityapp.data.HabitForm.STACK.label.uppercase())).performScrollTo().performClick()
        rule.mainClock.advanceTimeBy(300)
        rule.onNode(androidx.compose.ui.test.hasText("current habit")).performScrollTo().performClick()
        rule.mainClock.advanceTimeBy(800)
        rule.onNode(androidx.compose.ui.test.hasText("After I…", ignoreCase = true)).assertExists()
    }

    @Test fun backupRoundTrips() {
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        val store = com.example.producitivityapp.data.Storage(ctx)
        store.save(com.example.producitivityapp.data.GameState(player = Player("Saved Hunter", gold = 777)))
        ctx.getSharedPreferences("misc", 0).edit().putStringSet("s", setOf("a", "b")).putFloat("f", .25f).commit()
        java.io.File(ctx.filesDir, "avatar.png").writeBytes(byteArrayOf(1, 2, 3))
        val json = com.example.producitivityapp.data.Backup.export(ctx)

        store.save(com.example.producitivityapp.data.GameState(player = Player("Someone Else")))
        ctx.getSharedPreferences("misc", 0).edit().clear().commit()
        java.io.File(ctx.filesDir, "avatar.png").delete()
        assertEquals(null, com.example.producitivityapp.data.Backup.restore(ctx, json))

        val back = store.load().player!!
        assertEquals("Saved Hunter", back.name)
        assertEquals(777, back.gold)
        assertEquals(setOf("a", "b"), ctx.getSharedPreferences("misc", 0).getStringSet("s", null))
        assertEquals(.25f, ctx.getSharedPreferences("misc", 0).getFloat("f", 0f))
        assertEquals(3, java.io.File(ctx.filesDir, "avatar.png").readBytes().size)
        org.junit.Assert.assertNotNull(com.example.producitivityapp.data.Backup.restore(ctx, "{\"hello\":1}"))
    }

    @Test fun settingsRenders() {
        rule.setContent {
            com.example.producitivityapp.ui.screens.SettingsScreen(true, {}, {}, {}, true, {}, null, LocalDate.now().toEpochDay(), { _, _, _ -> }, {}, {})
        }
        rule.mainClock.advanceTimeBy(1500)
        rule.onNode(androidx.compose.ui.test.hasText("PHONE")).performClick()
        rule.mainClock.advanceTimeBy(1500)
        org.junit.Assert.assertTrue(rule.onAllNodes(androidx.compose.ui.test.hasText("FIX")).fetchSemanticsNodes().isNotEmpty())
        rule.onNode(androidx.compose.ui.test.hasText("Back up now", ignoreCase = true)).assertExists()
        rule.onNode(androidx.compose.ui.test.hasText("ascend-backup.json", substring = true)).assertExists()
    }

    @Test fun automaticBackupIsOnByDefaultAndNeverCrashes() {
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        com.example.producitivityapp.data.Storage(ctx).save(com.example.producitivityapp.data.GameState(player = Player("T")))
        org.junit.Assert.assertTrue(com.example.producitivityapp.data.Backup.autoEnabled(ctx))
        com.example.producitivityapp.data.Backup.autoSave(ctx) // no real Downloads folder here, but must not throw
        com.example.producitivityapp.data.Backup.setAutoEnabled(ctx, false)
        org.junit.Assert.assertFalse(com.example.producitivityapp.data.Backup.autoEnabled(ctx))
    }

    // ---------------------------------------------------------------- shadow army

    private fun sampleArmy(): com.example.producitivityapp.data.Army {
        val today = LocalDate.now().toEpochDay()
        fun s(id: Long, stat: com.example.producitivityapp.data.Stat, g: com.example.producitivityapp.data.ShadowGrade, power: Int, injured: Boolean = false, loyalty: Int = 80) =
            com.example.producitivityapp.data.Shadow(id, "Shadow of Task $id", stat, com.example.producitivityapp.data.ShadowSource.DUNGEON, "A B-rank dungeon", today,
                power = power, grade = g, injured = injured, loyalty = loyalty)
        return com.example.producitivityapp.data.Army(
            unlocked = true, hardClears = 12, mana = 60, maxMana = 200, nextId = 50,
            shadows = listOf(
                s(1, com.example.producitivityapp.data.Stat.STR, com.example.producitivityapp.data.ShadowGrade.COMMANDER, 900),
                s(2, com.example.producitivityapp.data.Stat.INT, com.example.producitivityapp.data.ShadowGrade.KNIGHT, 320),
                s(3, com.example.producitivityapp.data.Stat.AGI, com.example.producitivityapp.data.ShadowGrade.SOLDIER, 20, injured = true),
                s(4, com.example.producitivityapp.data.Stat.VIT, com.example.producitivityapp.data.ShadowGrade.ELITE, 120, loyalty = 20),
                s(5, com.example.producitivityapp.data.Stat.SEN, com.example.producitivityapp.data.ShadowGrade.SOLDIER, 10),
            ),
            offers = listOf(com.example.producitivityapp.data.ExtractionOffer(9, "Shadow of Exam", com.example.producitivityapp.data.Stat.INT,
                com.example.producitivityapp.data.ShadowSource.DUNGEON, "A-rank dungeon", 4, 45, true, today)),
            fallen = listOf(com.example.producitivityapp.data.FallenShadow(s(7, com.example.producitivityapp.data.Stat.STR, com.example.producitivityapp.data.ShadowGrade.SOLDIER, 5), today, "Fell to The Sloth Wraith", true)),
        )
    }

    @Test fun shadowRealmRendersEveryTab() {
        val army = sampleArmy()
        var extracted = -1L
        com.example.producitivityapp.prefs.UserPrefs.armyGuideSeen = true
        rule.setContent {
            com.example.producitivityapp.ui.screens.ShadowRealm(army, Player("T", level = 15), emptyList(), LocalDate.now().toEpochDay(),
                {}, { extracted = it }, {}, {}, {}, { _, _ -> }, {})
        }
        rule.mainClock.advanceTimeBy(3000)
        rule.onNode(androidx.compose.ui.test.hasText("POWER")).assertExists()
        rule.onNode(androidx.compose.ui.test.hasText("Shadow of Task 1")).performScrollTo().performClick()
        rule.mainClock.advanceTimeBy(2600)
        // The card: rating, arisen date and origin, plus the Commander's naming button.
        rule.onNode(androidx.compose.ui.test.hasText("ARISEN")).assertExists()
        rule.onNode(androidx.compose.ui.test.hasText("Give it a name", ignoreCase = true)).assertExists()
        rule.onNode(androidx.compose.ui.test.hasText("CLOSE")).performClick()
        rule.mainClock.advanceTimeBy(400)
        rule.onNode(androidx.compose.ui.test.hasText("AWAITING", substring = true)).performClick()
        rule.mainClock.advanceTimeBy(400)
        rule.onNode(androidx.compose.ui.test.hasText("ARISE")).performClick()
        assertEquals(9L, extracted)
        rule.onNode(androidx.compose.ui.test.hasText("FALLEN", substring = true)).performClick()
        rule.mainClock.advanceTimeBy(400)
        // The Fallen Wall is a grid of small cards; tapping one opens its card with the death date and cause.
        rule.onAllNodes(androidx.compose.ui.test.hasText("†", substring = true))[0].performScrollTo().performClick()
        rule.mainClock.advanceTimeBy(2600)
        rule.onNode(androidx.compose.ui.test.hasText("FELL")).assertExists()
        rule.onNode(androidx.compose.ui.test.hasText("Fell to The Sloth Wraith", substring = true)).assertExists()
    }

    @Test fun examsPaneShowsMarksBuffersAndThePlan() {
        val today = LocalDate.now().toEpochDay()
        val c = com.example.producitivityapp.schedule.Course(7, "CS U111", "Computing", 0xFF3FA9FF, startDay = today)
        var b = com.example.producitivityapp.evals.EvalLogic.addComponents(com.example.producitivityapp.evals.EvalBook(), 7, "Quiz", com.example.producitivityapp.evals.EvalKind.QUIZ, 4, 15f, 3)
        b = b.copy(evals = b.evals.mapIndexed { i, e -> when (i) { 0 -> e.copy(score = 12f); 1 -> e.copy(day = today + 4); else -> e } })
        val plan = com.example.producitivityapp.evals.EvalLogic.plan(b, today, { "CS U111" })
        rule.setContent {
            androidx.compose.foundation.layout.Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                com.example.producitivityapp.ui.screens.ExamsPane(listOf(c), b, plan, today) {}
            }
        }
        rule.onNode(androidx.compose.ui.test.hasText("CS U111 · Quiz 2", substring = true)).assertExists()
        rule.onNode(androidx.compose.ui.test.hasText("12 / 45")).assertExists()
        rule.onNode(androidx.compose.ui.test.hasText("best 3 of 4", substring = true)).assertExists()
        rule.onNode(androidx.compose.ui.test.hasText("Prepare Quiz 2", substring = true)).assertExists()
    }

    @Test fun theCheckInSavesTheMood() {
        var saved = 0
        rule.setContent {
            com.example.producitivityapp.ui.screens.CheckInDialog(com.example.producitivityapp.data.CheckInPrompt(LocalDate.now().toEpochDay() - 1, late = true),
                onSave = { m, _ -> saved = m }, onSkip = {})
        }
        rule.onNode(androidx.compose.ui.test.hasText("How did yesterday feel?")).assertExists()
        rule.onNode(androidx.compose.ui.test.hasText("GOOD")).performClick()
        rule.onNode(androidx.compose.ui.test.hasText("Save", ignoreCase = true)).performClick()
        assertEquals(4, saved)
    }

    @Test fun aNoteCanBeWrittenAndFound() {
        com.example.producitivityapp.data.NotesRepo.init(ApplicationProvider.getApplicationContext())
        rule.setContent { com.example.producitivityapp.ui.screens.NotesPage(onClose = {}) }
        rule.onNode(androidx.compose.ui.test.hasText("+ New note", ignoreCase = true)).performClick()
        rule.onAllNodes(androidx.compose.ui.test.hasSetTextAction())[0].performTextInput("Maxwell's equations")
        rule.onAllNodes(androidx.compose.ui.test.hasText("SAVE"))[0].performClick()
        rule.mainClock.advanceTimeBy(500)
        org.junit.Assert.assertTrue(com.example.producitivityapp.data.NotesRepo.notes.value.any { it.title == "Maxwell's equations" })
        rule.onNode(androidx.compose.ui.test.hasText("Maxwell's equations")).assertExists()
    }

    @Test fun theArmyGuideShowsOnTheFirstVisit() {
        com.example.producitivityapp.prefs.UserPrefs.armyGuideSeen = false
        rule.setContent {
            com.example.producitivityapp.ui.screens.ShadowRealm(sampleArmy(), Player("T", level = 15), emptyList(), LocalDate.now().toEpochDay(),
                {}, {}, {}, {}, {}, { _, _ -> }, {})
        }
        rule.mainClock.advanceTimeBy(3200)
        rule.onNode(androidx.compose.ui.test.hasText("YOUR SHADOW ARMY")).assertExists()
        repeat(com.example.producitivityapp.ui.screens.ARMY_GUIDE.size) {
            rule.onNode(androidx.compose.ui.test.hasText(if (it == com.example.producitivityapp.ui.screens.ARMY_GUIDE.lastIndex) "Done" else "Next", ignoreCase = true)).performClick()
            rule.mainClock.advanceTimeBy(500)
            // Back, and forward again.
            if (it == 1) {
                rule.onNode(androidx.compose.ui.test.hasText("◂ BACK")).performClick(); rule.mainClock.advanceTimeBy(500)
                rule.onNode(androidx.compose.ui.test.hasText("SHADOW CARDS")).assertExists()
                rule.onNode(androidx.compose.ui.test.hasText("Next", ignoreCase = true)).performClick(); rule.mainClock.advanceTimeBy(500)
            }
        }
        org.junit.Assert.assertTrue(com.example.producitivityapp.prefs.UserPrefs.armyGuideSeen)
    }

    @Test fun battleSceneReplaysTheFight() {
        val army = sampleArmy()
        val (_, m) = com.example.producitivityapp.data.ShadowLogic.battle(army, Player("T", level = 12), 1, true, kotlin.random.Random(4), LocalDate.now().toEpochDay())
        var done = false
        rule.mainClock.autoAdvance = false
        rule.setContent { com.example.producitivityapp.fx.CinematicHost(m!!) { done = true } }
        rule.mainClock.advanceTimeBy(3500)
        rule.onNode(androidx.compose.ui.test.hasText("WEAK TO", substring = true)).assertExists()
        rule.onNode(androidx.compose.ui.test.hasText("TAP TO SKIP", substring = true)).assertExists()
        // Skip to the end.
        rule.onRoot().performTouchInput { click(center) }
        rule.mainClock.advanceTimeBy(2500)
        rule.onAllNodes(androidx.compose.ui.test.hasText(if (m!!.won) "VICTORY" else "DEFEAT"))[0].assertExists()
        rule.onRoot().performTouchInput { click(center) }
        rule.mainClock.advanceTimeBy(200)
        org.junit.Assert.assertTrue(done)
    }

    @Test fun lockedRealmShowsRequirements() {
        rule.setContent {
            com.example.producitivityapp.ui.screens.ShadowRealm(com.example.producitivityapp.data.Army(hardClears = 3), Player("T", level = 4), emptyList(), 0,
                {}, {}, {}, {}, {}, { _, _ -> }, {})
        }
        rule.mainClock.advanceTimeBy(2500)
        rule.onNode(androidx.compose.ui.test.hasText("3 / 10")).assertExists()
    }

    @Test fun holdingAriseExtractsAShadow() {
        val offer = sampleArmy().offers.single()
        var tries = 0
        var bonus = -1
        var done = false
        val made = sampleArmy().shadows.first().copy(id = 60, name = offer.name)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            com.example.producitivityapp.fx.ExtractionScene(offer, 70, false,
                onAttempt = { b -> tries++; bonus = b; com.example.producitivityapp.data.ExtractResult.Success(made) }, onRest = {}, onDone = { done = true })
        }
        rule.mainClock.advanceTimeBy(1800)
        // Held all the way: no resonance. Then the binding: five taps, +5%.
        rule.onNode(androidx.compose.ui.test.hasText("HOLD")).performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(2000)
        rule.onRoot().performTouchInput { up() }
        assertEquals(0, tries)
        rule.onNode(androidx.compose.ui.test.hasText("TAP TO BIND")).assertExists()
        repeat(5) { rule.onRoot().performTouchInput { click(center) }; rule.mainClock.advanceTimeBy(120) }
        rule.mainClock.advanceTimeBy(1800)
        assertEquals(1, tries)
        assertEquals(5, bonus)
        rule.mainClock.advanceTimeBy(3200)
        rule.onNode(androidx.compose.ui.test.hasText("SHADOW EXTRACTED")).assertExists()
        rule.onRoot().performTouchInput { click() }
        rule.mainClock.advanceTimeBy(100)
        org.junit.Assert.assertTrue(done)
    }

    @Test fun releasingAriseEarlyDoesNotExtract() {
        val offer = sampleArmy().offers.single()
        var tries = 0
        rule.mainClock.autoAdvance = false
        rule.setContent {
            com.example.producitivityapp.fx.ExtractionScene(offer, 70, false,
                onAttempt = { tries++; com.example.producitivityapp.data.ExtractResult.Lost }, onRest = {}, onDone = {})
        }
        rule.mainClock.advanceTimeBy(1800)
        rule.onNode(androidx.compose.ui.test.hasText("HOLD")).performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(600)
        rule.onRoot().performTouchInput { up() }
        rule.mainClock.advanceTimeBy(2500)
        assertEquals(0, tries)
    }

    @Test fun armyScenesRender() {
        val army = sampleArmy()
        val snaps = army.shadows.map { com.example.producitivityapp.data.ShadowSnap(it.displayName, it.form, it.grade, it.seed) }
        val msgs = listOf(
            com.example.producitivityapp.data.SystemMessage.ArmyAwakened,
            com.example.producitivityapp.data.SystemMessage.ShadowBattle("The Sloth Wraith", com.example.producitivityapp.data.Stat.VIT, 200, 600, true, false, snaps, listOf("Shadow of Task 3"), emptyList(), ""),
            com.example.producitivityapp.data.SystemMessage.ShadowBattle("Weekly Boss: The Fog Lich", com.example.producitivityapp.data.Stat.INT, 900, 300, false, true, snaps, emptyList(), listOf("Shadow of Task 5"), ""),
            com.example.producitivityapp.data.SystemMessage.ShadowPromoted("Shadow of Task 2", com.example.producitivityapp.data.ShadowForm.MAGE,
                com.example.producitivityapp.data.ShadowGrade.KNIGHT, com.example.producitivityapp.data.ShadowGrade.COMMANDER, 4),
            com.example.producitivityapp.data.SystemMessage.ShadowsFaded(snaps.take(2)),
            com.example.producitivityapp.data.SystemMessage.ShadowNamed(snaps.first(), "Vesper"),
            com.example.producitivityapp.data.SystemMessage.ArmyReview(100, 600, 5, 2, 1, 1, 1, 1, 80, snaps.first()),
        )
        val i = androidx.compose.runtime.mutableIntStateOf(0)
        rule.setContent {
            val n = i.intValue
            msgs.getOrNull(n)?.let { m -> androidx.compose.runtime.key(n) { CinematicHost(m) { i.intValue = n + 1 } } }
        }
        // Two deaths, and a death after the lost battle, each take a tap of their own.
        repeat(msgs.size + 8) {
            rule.mainClock.advanceTimeBy(8000)
            if (i.intValue < msgs.size) rule.onRoot().performTouchInput { click() }
            rule.mainClock.advanceTimeBy(300)
        }
        assertEquals(msgs.size, i.intValue)
    }

    @Test fun everyDevSceneRenders() {
        val state = com.example.producitivityapp.data.GameState(player = Player("T", level = 12), lastResetDay = LocalDate.now().toEpochDay(), army = sampleArmy())
        val msgs = com.example.producitivityapp.data.DevTools.sampleScenes(state, 1).map { it.second }
        val i = androidx.compose.runtime.mutableIntStateOf(0)
        rule.setContent {
            val n = i.intValue
            msgs.getOrNull(n)?.let { m -> androidx.compose.runtime.key(n) { CinematicHost(m) { i.intValue = n + 1 } } }
        }
        repeat(msgs.size + 8) {
            rule.mainClock.advanceTimeBy(8000)
            if (i.intValue < msgs.size) rule.onRoot().performTouchInput { click() }
            rule.mainClock.advanceTimeBy(300)
        }
        assertEquals(msgs.size, i.intValue)
    }

    @Test fun armySurvivesSaveAndLoad() {
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        val store = com.example.producitivityapp.data.Storage(ctx)
        val army = sampleArmy()
        store.save(com.example.producitivityapp.data.GameState(player = Player("T"), army = army))
        assertEquals(army, store.load().army)
    }

    @Test fun registrationRenders() {
        rule.setContent { com.example.producitivityapp.fx.AwakeningCinematic("Tester") {} }
        rule.mainClock.advanceTimeBy(3200)
        rule.onNode(androidx.compose.ui.test.hasText("TESTER")).assertExists()
    }

    @Test fun tourCardsRender() {
        val step = androidx.compose.runtime.mutableIntStateOf(0)
        val ended = androidx.compose.runtime.mutableStateOf(false)
        rule.setContent {
            if (!ended.value) TourOverlay(step.intValue, onNext = { if (step.intValue >= TOUR.lastIndex) ended.value = true else step.intValue++ },
                onBack = { step.intValue-- }, onSkip = { ended.value = true })
        }
        repeat(TOUR.size) {
            rule.onNode(androidx.compose.ui.test.hasText(if (it == TOUR.lastIndex) "DONE" else "NEXT")).performClick()
            rule.mainClock.advanceTimeBy(500)
        }
        org.junit.Assert.assertTrue(ended.value)
    }
}
