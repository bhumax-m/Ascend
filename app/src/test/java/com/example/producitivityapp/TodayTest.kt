package com.example.producitivityapp

import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.example.producitivityapp.data.Difficulty
import com.example.producitivityapp.data.GameLogic
import com.example.producitivityapp.data.GameState
import com.example.producitivityapp.data.Habit
import com.example.producitivityapp.data.Player
import com.example.producitivityapp.data.Quest
import com.example.producitivityapp.data.QuickActions
import com.example.producitivityapp.data.Stat
import com.example.producitivityapp.data.Storage
import com.example.producitivityapp.data.SystemMessage
import com.example.producitivityapp.data.Today
import com.example.producitivityapp.data.TodayKind
import com.example.producitivityapp.evals.EvalKind
import com.example.producitivityapp.evals.EvalLogic
import com.example.producitivityapp.evals.EvalRepo
import com.example.producitivityapp.widget.WidgetTapReceiver
import com.example.producitivityapp.widget.Widgets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/** Today's list, and finishing things from the widget or a notification. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TodayTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val today = LocalDate.now().toEpochDay()
    private fun q(id: Long, title: String, daily: Boolean = false, done: Boolean = false, d: Difficulty = Difficulty.D, snooze: Long = 0) =
        Quest(id, title, Stat.STR, d, daily, done, snooze)
    private fun save(s: GameState) = Storage(ctx).save(s)
    private fun load() = Storage(ctx).load()

    @Test fun theListPutsStudyThenDailiesThenHabitsThenGatesAndDoneLast() {
        val s = GameState(
            player = Player("T"), lastResetDay = today,
            quests = listOf(q(1, "Gate"), q(2, "Push-ups", daily = true), q(3, EvalLogic.STUDY_PREFIX + "CS · Trees"), q(4, "Old", done = true), q(5, "Later", snooze = today + 1)),
            habits = listOf(Habit(9, "Read", createdDay = today - 5)),
        )
        val items = Today.items(s, today, 1)
        assertEquals(listOf("CS · Trees", "Push-ups", "Read", "Gate", "Old"), items.map { it.title })
        assertEquals(TodayKind.STUDY, items[0].kind)
        assertEquals("Q-:4", items.last().op)
        assertEquals("H+:9", items[2].op)
    }

    @Test fun aTapPaysExactlyWhatTheAppPaysAndOnlyOnce() {
        val s = GameState(player = Player("T", gold = 10), lastResetDay = today, quests = listOf(q(1, "Run", d = Difficulty.C)))
        save(s)
        val inApp = GameLogic.completeQuest(s, 1).state.player!!
        assertNotNull(QuickActions.perform(ctx, "Q+:1", today))
        assertEquals(inApp.gold, load().player!!.gold)
        assertEquals(inApp.xp, load().player!!.xp)
        // A second tap drawn before the first landed changes nothing.
        assertNull(QuickActions.perform(ctx, "Q+:1", today))
        assertEquals(inApp.gold, load().player!!.gold)
        // Taking it back returns every coin.
        QuickActions.perform(ctx, "Q-:1", today)
        assertEquals(10, load().player!!.gold)
        assertFalse(load().quests.single().done)
    }

    @Test fun habitsCanBeTickedAndUnticked() {
        save(GameState(player = Player("T"), lastResetDay = today, habits = listOf(Habit(9, "Read", createdDay = today - 5))))
        QuickActions.perform(ctx, "H+:9", today)
        assertTrue(today in load().habits.single().done)
        QuickActions.perform(ctx, "H+:9", today)
        assertTrue("a repeated tick must not untick", today in load().habits.single().done)
        QuickActions.perform(ctx, "H-:9", today)
        assertFalse(today in load().habits.single().done)
    }

    @Test fun tappingBeforeOpeningTheAppStartsTheDayAndItsPenaltySceneWaits() {
        save(GameState(
            player = Player("T", gold = 200, streak = 4), lastResetDay = today - 1,
            quests = listOf(q(1, "Missed daily", daily = true), q(2, "Gate")),
        ))
        QuickActions.perform(ctx, "Q+:2", today)
        val s = load()
        assertEquals(today, s.lastResetDay)
        assertEquals(0, s.player!!.streak)
        assertTrue(s.quests.first { it.id == 2L }.done)
        val scenes = QuickActions.drain(ctx)
        assertTrue(scenes.any { it is SystemMessage.Penalty })
        assertTrue("routine clears stay quiet", scenes.none { it is SystemMessage.QuestCleared })
        // Shown once, and showing them changed nothing.
        assertEquals(emptyList<SystemMessage>(), QuickActions.drain(ctx))
        assertEquals(s, load())
    }

    @Test fun levelUpsEarnedOnTheHomeScreenPlayLater() {
        val p = Player("T")
        save(GameState(player = p.copy(xp = p.xpToNext - 1), lastResetDay = today, quests = listOf(q(1, "Big", d = Difficulty.S))))
        QuickActions.perform(ctx, "Q+:1", today)
        assertTrue(QuickActions.drain(ctx).any { it is SystemMessage.LevelUp })
        assertTrue(load().player!!.level > p.level)
    }

    @Test fun aStudyDungeonFinishedFromTheWidgetCountsItsSession() {
        EvalRepo.init(ctx)
        var b = EvalLogic.addComponents(com.example.producitivityapp.evals.EvalBook(), 7, "Mid-sem", EvalKind.MIDSEM, 1, 30f)
        b = EvalLogic.addTopic(b, 7, "Trees", 2)
        val topic = b.topics.single().id
        EvalRepo.update { b.copy(dungeons = mapOf(3L to "T:$topic:${b.evals.single().id}")) }
        save(GameState(player = Player("T"), lastResetDay = today, quests = listOf(q(3, EvalLogic.STUDY_PREFIX + "Trees"))))
        QuickActions.perform(ctx, "Q+:3", today)
        assertEquals(1, EvalRepo.book.value.topics.single().done)
        QuickActions.perform(ctx, "Q-:3", today)
        assertEquals(0, EvalRepo.book.value.topics.single().done)
        EvalRepo.update { com.example.producitivityapp.evals.EvalBook() }
    }

    @Test fun theWidgetReceiverIgnoresYesterdaysRowsAndUnknownActions() {
        save(GameState(player = Player("T"), lastResetDay = today, quests = listOf(q(1, "Run"))))
        fun tap(op: String, day: Long) = WidgetTapReceiver().onReceive(ctx, Intent().putExtra("op", op).putExtra("day", day))
        tap("Q+:1", today - 1)
        assertFalse(load().quests.single().done)
        tap("MF:1", today)
        tap("nonsense", today)
        assertFalse(load().quests.single().done)
        tap("Q+:1", today)
        assertTrue(load().quests.single().done)
    }

    @Test fun widgetRowsCarryTheirOwnAction() {
        val item = Today.items(GameState(player = Player("T"), lastResetDay = today, quests = listOf(q(1, "Run", daily = true))), today, 1).single()
        val v = Widgets.todayRow(ctx, item, today).apply(ctx, android.widget.FrameLayout(ctx))
        assertEquals("Run", v.findViewById<android.widget.TextView>(R.id.r_title).text.toString())
        assertEquals("○", v.findViewById<android.widget.TextView>(R.id.r_circle).text.toString())
    }

    @Test fun thePlacedWidgetShowsTheDayAndUpdatesAfterATap() {
        save(GameState(player = Player("T"), lastResetDay = today, quests = listOf(q(1, "Run", daily = true), q(2, "Call home"))))
        val mgr = android.appwidget.AppWidgetManager.getInstance(ctx)
        val shadow = org.robolectric.Shadows.shadowOf(mgr)
        val id = shadow.createWidget(com.example.producitivityapp.widget.TodayWidget::class.java, R.layout.widget_today)
        Widgets.refresh(ctx)
        fun count() = shadow.getViewFor(id).findViewById<android.widget.TextView>(R.id.w_count).text.toString()
        assertEquals("0 of 2 done", count())
        WidgetTapReceiver().onReceive(ctx, Intent().putExtra("op", "Q+:1").putExtra("day", today).putExtra("title", "Run"))
        assertEquals("1 of 2 done", count())
        val rows = org.robolectric.Robolectric.buildService(com.example.producitivityapp.widget.TodayListService::class.java).create().get().onGetViewFactory(Intent())
        rows.onDataSetChanged()
        assertEquals(2, rows.count)
        val last = rows.getViewAt(1).apply(ctx, android.widget.FrameLayout(ctx))
        assertEquals("Run", last.findViewById<android.widget.TextView>(R.id.r_title).text.toString())
        assertEquals("●", last.findViewById<android.widget.TextView>(R.id.r_circle).text.toString())
    }
}