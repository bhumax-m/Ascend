package com.example.producitivityapp

import android.content.Intent
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import com.example.producitivityapp.data.Backup
import com.example.producitivityapp.data.GameLogic
import com.example.producitivityapp.data.GameState
import com.example.producitivityapp.data.NotesRepo
import com.example.producitivityapp.data.Player
import com.example.producitivityapp.data.QuickAdd
import com.example.producitivityapp.data.Storage
import com.example.producitivityapp.data.SystemMessage
import com.example.producitivityapp.fx.Cracks
import com.example.producitivityapp.prefs.UserPrefs
import com.example.producitivityapp.schedule.DueReminder
import com.example.producitivityapp.schedule.Occurrence
import com.example.producitivityapp.schedule.Reminder
import com.example.producitivityapp.schedule.Repeat
import com.example.producitivityapp.schedule.ScheduleRepo
import com.example.producitivityapp.ui.screens.TOUR_VERSION
import com.example.producitivityapp.ui.screens.withAlarm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/** Gate alarms, notes from the add box, the one backup system, the quiet widget launch, and the cracks. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GateAlarmTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val today = LocalDate.now().toEpochDay()

    @Before fun setUp() {
        freshViewModels()
        UserPrefs.init(ctx); UserPrefs.setCheckIn(false); UserPrefs.tourSeen = TOUR_VERSION
        ScheduleRepo.init(ctx)
        ScheduleRepo.all.value.filter { it.id > 0 }.forEach { ScheduleRepo.delete(it.id) }
    }

    @Test fun alarmsAreReadFromTheText() {
        val p = QuickAdd.parse("gym tomorrow 6pm alarm", 100)
        assertEquals("Gym", p.title)
        assertEquals(18 * 60, p.minute)
        assertEquals(101L, p.day)
        assertTrue(p.alarm)
        assertEquals(0, p.alarmBefore)
        val q = QuickAdd.parse("lab report 5:30pm with an alarm 15 min before", 100)
        assertEquals("Lab report", q.title)
        assertEquals(15, q.alarmBefore)
        assertTrue(q.alarm)
        // Without a time it is only a word.
        val r = QuickAdd.parse("buy alarm clock", 100)
        assertEquals("Buy alarm clock", r.title)
        assertFalse(r.alarm)
    }

    @Test fun theButtonsAddATimeAndAnAlarm() {
        val p = QuickAdd.parse("call home", 100)
        val set = withAlarm(p, time = 20 * 60, alarm = true, lead = 10, today = 100, nowMinute = 9 * 60)
        assertEquals(20 * 60, set.minute)
        assertTrue(set.alarm)
        assertEquals(10, set.alarmBefore)
        assertNull(set.day)
        // A time that has already gone today rings tomorrow.
        assertEquals(101L, withAlarm(p, 8 * 60, true, 0, 100, 9 * 60).day)
        // Untouched: nothing changes.
        assertEquals(p, withAlarm(p, null, null, null, 100, 9 * 60))
    }

    @Test fun aQuickGateWithAnAlarmRingsUntilItIsDone() {
        Storage(ctx).save(GameState(player = Player("T"), lastResetDay = today, nextId = 40))
        val vm = GameViewModel(ctx)
        vm.quickAdd(QuickAdd.parse("stretch daily 11:59pm alarm", today))
        val e = ScheduleRepo.all.value.single { it.title == "Stretch" }
        assertEquals(40L, e.questId)
        assertEquals(Repeat.DAILY, e.repeat)
        assertEquals(listOf(Reminder(10), Reminder(0, alarm = true)), e.reminders)
        val due = listOf(DueReminder(0, Occurrence(e, today), e.reminders.last()))
        fun rings(day: Long) = ScheduleRepo.quietFinished(due, day) { Storage(ctx).load() }.size
        assertEquals(1, rings(today))
        // Done: it stays quiet today, and rings again tomorrow (a daily opens again).
        Storage(ctx).save(GameLogic.completeQuest(vm.state, 40).state)
        assertEquals(0, rings(today))
        assertEquals(1, rings(today + 1))
    }

    @Test fun noteInTheAddBoxBecomesANote() {
        assertEquals("Buy milk", QuickAdd.noteText("note: buy milk"))
        assertNull(QuickAdd.noteText("notebook shopping"))
        NotesRepo.init(ctx)
        Storage(ctx).save(GameState(player = Player("T"), lastResetDay = today))
        val vm = GameViewModel(ctx)
        vm.quickAdd(QuickAdd.parse("note: ask about the lab", today))
        assertTrue(NotesRepo.notes.value.any { it.body == "Ask about the lab" })
        assertTrue(vm.state.quests.isEmpty())
    }

    @Test fun testChangesNeverReplaceTheRealSave() {
        val store = Storage(ctx)
        store.save(GameState(player = Player("Real", gold = 70)))
        Backup.beginTest(ctx)
        assertTrue(Backup.testing(ctx))
        assertTrue(Backup.testSince.value > 0)
        store.save(GameState(player = Player("Real", gold = 9999)))
        // Starting again doesn't overwrite the kept save.
        Backup.beginTest(ctx)
        assertNull(Backup.endTest(ctx, keep = false))
        assertEquals(70, store.load().player!!.gold)
        assertFalse(Backup.testing(ctx))
        assertEquals(0L, Backup.testSince.value)
        // Keeping the changes just ends the test.
        Backup.beginTest(ctx)
        store.save(GameState(player = Player("Real", gold = 5)))
        assertNull(Backup.endTest(ctx, keep = true))
        assertEquals(5, store.load().player!!.gold)
        // Restoring a file ends a test as well.
        val json = Backup.export(ctx)
        Backup.beginTest(ctx)
        assertNull(Backup.restore(ctx, json))
        assertFalse(Backup.testing(ctx))
    }

    @Test fun openingFromTheWidgetShowsNoQuote() {
        Storage(ctx).save(GameState(player = Player("T"), lastResetDay = today))
        ctx.getSharedPreferences("settings", 0).edit().putBoolean("quotes", true).commit()
        fun open(quiet: Boolean): List<SystemMessage> {
            val i = Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, "today").putExtra(MainActivity.EXTRA_QUIET, quiet)
            return ViewModelProvider(Robolectric.buildActivity(MainActivity::class.java, i).create().get())[GameViewModel::class.java].messages.toList()
        }
        assertTrue(open(quiet = false).any { it is SystemMessage.DailyQuote })
        assertFalse(open(quiet = true).any { it is SystemMessage.DailyQuote })
    }

    @Test fun theFirstQuestPaysOnce() {
        ctx.getSharedPreferences("settings", 0).edit().remove("firstQuest").commit()
        Storage(ctx).save(GameState(player = Player("T"), lastResetDay = today, nextId = 5))
        val vm = GameViewModel(ctx)
        vm.claimFirstQuest()
        val after = vm.state.player!!
        assertTrue(after.xp > 0)
        vm.claimFirstQuest()
        assertEquals(after, vm.state.player)
        assertEquals(1, vm.state.quests.count { it.title == "Awaken as a hunter" })
    }

    @Test fun cracksAreFixedPerShadowAndComeInSeveralKinds() {
        val kinds = (0 until 60).map { Cracks.of(it * 7919 + 3) }
        assertEquals(Cracks.VARIANTS, kinds.map { it.variant }.toSet().size)
        kinds.forEach { p ->
            assertTrue("variant ${p.variant}: ${p.cracks.size}", p.cracks.size >= 4)
            assertTrue(p.cracks.all { it.pts.size >= 2 })
        }
        // The same seed always breaks the same way; another of the same kind breaks differently.
        assertEquals(Cracks.of(12).cracks.map { it.pts }, Cracks.of(12).cracks.map { it.pts })
        val twin = generateSequence(13) { it + 1 }.first { Cracks.of(it).variant == Cracks.of(12).variant }
        assertNotEquals(Cracks.of(12).cracks.map { it.pts }, Cracks.of(twin).cracks.map { it.pts })
        assertTrue(Cracks.of(-5).variant in 0 until Cracks.VARIANTS)
        // Soldiers raised one after the other don't all break the same way.
        fun seed(id: Long) = com.example.producitivityapp.data.Shadow(id, "Shadow of Task $id", com.example.producitivityapp.data.Stat.STR,
            com.example.producitivityapp.data.ShadowSource.DUNGEON, "", 0).seed
        assertTrue((10L..18L).map { Cracks.of(seed(it)).variant }.toSet().size >= 4)
    }
}
