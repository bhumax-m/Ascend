package com.example.producitivityapp

import com.example.producitivityapp.data.Difficulty
import com.example.producitivityapp.data.GameLogic
import com.example.producitivityapp.data.Stat
import com.example.producitivityapp.schedule.Occurrence
import com.example.producitivityapp.schedule.Reminder
import com.example.producitivityapp.schedule.Repeat
import com.example.producitivityapp.schedule.ScheduleEvent
import com.example.producitivityapp.schedule.ScheduleLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class ScheduleAndEditTest {
    private val utc = ZoneOffset.UTC
    private val monday = LocalDate.of(2026, 11, 9).toEpochDay() // a Monday

    private fun ev(id: Long = 1, date: Long = monday, start: Int = 9 * 60, end: Int = 10 * 60, repeat: Repeat = Repeat.ONCE,
                   days: Set<Int> = emptySet(), until: Long? = null, reminder: Int = 10, skips: Set<Long> = emptySet()) =
        ScheduleEvent(id, "E$id", date = date, startMin = start, endMin = end, repeat = repeat, days = days,
            until = until, reminders = if (reminder < 0) emptyList() else listOf(Reminder(reminder)), skips = skips)

    @Test
    fun oneTimeEventOnlyOnItsDay() {
        val e = ev()
        assertTrue(e.occursOn(monday))
        assertFalse(e.occursOn(monday + 1))
        assertFalse(e.occursOn(monday - 7))
    }

    @Test
    fun weeklyOnChosenDaysUntilEndDateWithSkips() {
        val e = ev(repeat = Repeat.WEEKLY, days = setOf(1, 3), until = monday + 13, skips = setOf(monday + 7))
        assertTrue(e.occursOn(monday))          // Mon wk1
        assertTrue(e.occursOn(monday + 2))      // Wed wk1
        assertFalse(e.occursOn(monday + 1))     // Tue
        assertFalse(e.occursOn(monday + 7))     // skipped Mon wk2
        assertTrue(e.occursOn(monday + 9))      // Wed wk2
        assertFalse(e.occursOn(monday + 14))    // past the end date
    }

    @Test
    fun weekdaysAndMonthly() {
        val wd = ev(repeat = Repeat.WEEKDAYS)
        assertTrue(wd.occursOn(monday + 4))     // Fri
        assertFalse(wd.occursOn(monday + 5))    // Sat
        val mo = ev(repeat = Repeat.MONTHLY)    // the 9th of each month
        assertTrue(mo.occursOn(LocalDate.of(2026, 12, 9).toEpochDay()))
        assertFalse(mo.occursOn(LocalDate.of(2026, 12, 10).toEpochDay()))
    }

    @Test
    fun remindersFireBeforeTheStartAndOnlyOnce() {
        val e = ev(repeat = Repeat.DAILY, reminder = 15)
        val start = Occurrence(e, monday).startMillis(utc)
        val next = ScheduleLogic.nextReminderAt(listOf(e), start - 3_600_000, utc)
        assertEquals(start - 15 * 60_000, next)
        // After that reminder has fired, the next one is tomorrow's.
        val after = ScheduleLogic.nextReminderAt(listOf(e), next!!, utc)
        assertEquals(next + 86_400_000, after)
        // Events with reminders off never fire.
        assertNull(ScheduleLogic.nextReminderAt(listOf(ev(reminder = -1)), start - 3_600_000, utc))
    }

    @Test
    fun overlappingEventsShareLanes() {
        val a = Occurrence(ev(1, start = 540, end = 660), monday)
        val b = Occurrence(ev(2, start = 600, end = 630), monday)
        val c = Occurrence(ev(3, start = 700, end = 760), monday)
        val lanes = ScheduleLogic.lanes(listOf(a, b, c))
        assertEquals(0 to 2, lanes[a])
        assertEquals(1 to 2, lanes[b])
        assertEquals(0 to 1, lanes[c])
    }

    @Test
    fun nextSkipsFinishedEvents() {
        val morning = ev(1, start = 540, end = 600)
        val evening = ev(2, start = 1080, end = 1140)
        val noon = Occurrence(morning, monday).startMillis(utc) + 4 * 3_600_000
        assertEquals(2L, ScheduleLogic.next(listOf(morning, evening), noon, utc)?.event?.id)
    }

    // ---------------------------------------------------------------- Edit Raid

    @Test
    fun revertingAClearTakesBackExactlyWhatItPaid() {
        var s = GameLogic.awaken("a", monday)
        s = GameLogic.addQuest(s, "Boss", Stat.STR, Difficulty.S, daily = false)
        val before = s.player!!
        val id = s.quests.last().id
        val cleared = GameLogic.completeQuest(s, id).state
        assertEquals(2, cleared.player!!.level)
        val reverted = GameLogic.uncompleteQuest(cleared, id).state
        val p = reverted.player!!
        assertEquals(before.level, p.level)
        assertEquals(before.xp, p.xp)
        assertEquals(before.gold, p.gold)
        assertEquals(0, p.statPoints)
        assertEquals(0, p.statXp[Stat.STR])
        assertFalse(reverted.quests.last().done)
    }

    @Test
    fun revertingTheLastDailyAlsoRevertsTheBonusAndStreak() {
        var s = GameLogic.awaken("a", monday)
        s.quests.filter { it.daily }.forEach { s = GameLogic.completeQuest(s, it.id).state }
        assertEquals(1, s.player!!.streak)
        s = GameLogic.uncompleteQuest(s, s.quests.first().id).state
        assertEquals(0, s.player!!.streak)
        assertFalse(s.dailyBonusClaimed)
    }

    @Test
    fun clearedDungeonsOnlyAllowTitleEdits() {
        var s = GameLogic.awaken("a", monday)
        s = GameLogic.addQuest(s, "Old", Stat.INT, Difficulty.D, daily = false)
        val id = s.quests.last().id
        s = GameLogic.completeQuest(s, id).state
        s = GameLogic.editQuest(s, id, "New", Stat.STR, Difficulty.S, daily = true)
        val q = s.quests.last()
        assertEquals("New", q.title)
        assertEquals(Difficulty.D, q.difficulty)
        assertEquals(Stat.INT, q.stat)
        assertFalse(q.daily)
    }
}
