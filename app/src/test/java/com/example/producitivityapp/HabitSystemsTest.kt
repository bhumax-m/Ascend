package com.example.producitivityapp

import com.example.producitivityapp.data.DarkHours
import com.example.producitivityapp.data.DayLog
import com.example.producitivityapp.data.Difficulty
import com.example.producitivityapp.data.GameLogic
import com.example.producitivityapp.data.GameState
import com.example.producitivityapp.data.Growth
import com.example.producitivityapp.data.Habit
import com.example.producitivityapp.data.HabitForm
import com.example.producitivityapp.data.HabitLogic
import com.example.producitivityapp.data.Intervals
import com.example.producitivityapp.data.Measure
import com.example.producitivityapp.data.QuickAdd
import com.example.producitivityapp.data.Rank
import com.example.producitivityapp.data.Stat
import com.example.producitivityapp.data.SystemMessage
import com.example.producitivityapp.nudge.HabitReminders
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class HabitSystemsTest {
    private val monday = LocalDate.of(2026, 11, 9).toEpochDay()

    private fun withHabit(h: Habit, today: Long = monday, gold: Int = 100): Pair<GameState, Long> {
        var s = GameLogic.awaken("a", today)
        s = s.copy(player = s.player!!.copy(gold = gold, allocated = Stat.entries.associateWith { 2 }))
        s = GameLogic.addHabit(s, h)
        return s to s.habits.last().id
    }

    // ---------------------------------------------------------------- lite + intensity

    @Test
    fun liteCheckInPaysHalfAndKeepsTheStreak() {
        val (s, id) = withHabit(Habit(0, "Read", createdDay = monday - 5, done = (monday - 3 until monday).toSet()))
        val gold0 = s.player!!.gold
        val lite = GameLogic.toggleHabit(s, id, monday, lite = true).state
        assertEquals(gold0 + HabitLogic.gold(s.habits.last(), lite = true), lite.player!!.gold)
        assertEquals(4, HabitLogic.streak(lite.habits.last(), monday, 1))
        // Upgrading to a full check-in pays the difference; tapping full again undoes it.
        val full = GameLogic.toggleHabit(lite, id, monday, lite = false).state
        assertEquals(gold0 + HabitLogic.GOLD, full.player!!.gold)
        assertFalse(monday in full.habits.last().lite)
        val undone = GameLogic.toggleHabit(full, id, monday, lite = false).state
        assertEquals(gold0, undone.player!!.gold)
        assertFalse(monday in undone.habits.last().done)
    }

    @Test
    fun raisingIntensityNeedsAStrongWeekAndPaysMoreAfter() {
        val h = Habit(0, "Push-ups", measure = Measure.REPS, target = 20, sets = 3, createdDay = monday - 20,
            done = (monday - 6..monday).toSet())
        val (s, id) = withHabit(h)
        assertTrue(HabitLogic.canRaise(s.habits.last(), monday))
        val r = GameLogic.raiseIntensity(s, id)
        val raised = r.state.habits.last()
        assertEquals(22, raised.target)
        assertEquals(1, raised.level)
        assertEquals(s.player!!.gold + HabitLogic.RAISE_GOLD, r.state.player!!.gold)
        assertTrue(r.messages.any { it is SystemMessage.IntensityUp })
        assertEquals(HabitLogic.GOLD + 1, HabitLogic.gold(raised))
        assertEquals("3 × 22 reps", HabitLogic.amountText(raised))
        // Not again for a week.
        assertEquals(r.state, GameLogic.raiseIntensity(r.state, id).state)
        // Lite days don't count as a strong week.
        assertFalse(HabitLogic.canRaise(h.copy(lite = h.done), monday))
    }

    // ---------------------------------------------------------------- never miss twice

    @Test
    fun oneMissIsAWarningTwoInARowCost() {
        // Missed only yesterday: a warning, no cost.
        var (s, _) = withHabit(Habit(0, "Stretch", stat = Stat.AGI, createdDay = monday - 10, done = (monday - 10..monday - 2).toSet()))
        s = s.copy(lastResetDay = monday - 1, quests = emptyList())
        var r = GameLogic.rollover(s, monday)
        val warn = r.messages.filterIsInstance<SystemMessage.HabitSlips>().single()
        assertEquals(listOf("Stretch"), warn.warned)
        assertEquals(s.player!!.gold, r.state.player!!.gold)

        // Missed the last two days: gold and a point of the habit's stat.
        var (s2, _) = withHabit(Habit(0, "Stretch", stat = Stat.AGI, createdDay = monday - 10, done = (monday - 10..monday - 3).toSet()))
        s2 = s2.copy(lastResetDay = monday - 2, quests = emptyList())
        r = GameLogic.rollover(s2, monday)
        val slip = r.messages.filterIsInstance<SystemMessage.HabitSlips>().single().slips.single()
        assertEquals(HabitLogic.SLIP_GOLD, slip.gold)
        assertEquals(1, slip.points)
        assertEquals(s2.player!!.gold - HabitLogic.SLIP_GOLD, r.state.player!!.gold)
        assertEquals(s2.player!!.statValue(Stat.AGI) - 1, r.state.player!!.statValue(Stat.AGI))
    }

    // ---------------------------------------------------------------- vacation

    @Test
    fun vacationFreezesStreaksAndSkipsPenalties() {
        var s = GameLogic.awaken("a", monday)
        s = GameLogic.addHabit(s, Habit(0, "Read", createdDay = monday - 3, done = (monday - 3..monday).toSet()))
        s.quests.filter { it.daily }.forEach { q -> s = GameLogic.completeQuest(s, q.id).state }
        val streak0 = s.player!!.streak
        s = GameLogic.startVacation(s, monday + 1, monday + 3, pauseClasses = true).state
        assertTrue(s.onVacation(monday + 2))
        // Back on Friday (monday + 4 is the recovery day): no daily penalty, no habit slips.
        val r = GameLogic.rollover(s, monday + 5)
        assertTrue(r.messages.none { it is SystemMessage.Penalty })
        assertTrue(r.messages.any { it is SystemMessage.WelcomeBack })
        assertEquals(streak0, r.state.player!!.streak)
        assertNull(r.state.vacation)
        // Habit streak skips the vacation days.
        val h = r.state.habits.single().let { it.copy(done = it.done + (monday + 4) + (monday + 5)) }
        assertEquals(6, HabitLogic.streak(h, monday + 5, 1)) // 4 before + 2 after; the 3 vacation days don't break it
    }

    @Test
    fun endingVacationEarlyRestoresTheDaysAhead() {
        var s = GameLogic.awaken("a", monday)
        s = GameLogic.addHabit(s, Habit(0, "Read", createdDay = monday))
        s = GameLogic.startVacation(s, monday, monday + 6, pauseClasses = false).state
        s = GameLogic.endVacation(s, monday + 2)
        assertNull(s.vacation)
        val h = s.habits.single()
        assertTrue(monday + 2 in h.paused)
        assertFalse(monday + 3 in h.paused)
        assertFalse(monday + 3 in s.restDays)
    }

    // ---------------------------------------------------------------- quick add, snooze, rank stamp

    @Test
    fun quickAddUnderstandsPlainWords() {
        val a = QuickAdd.parse("gym tomorrow 6pm B rank STR", monday)
        assertEquals("Gym", a.title)
        assertEquals(Difficulty.B, a.difficulty)
        assertEquals(Stat.STR, a.stat)
        assertEquals(monday + 1, a.day)
        assertEquals(18 * 60, a.minute)

        val b = QuickAdd.parse("call mom on friday at 18:30 easy", monday)
        assertEquals("Call mom", b.title)
        assertEquals(Difficulty.E, b.difficulty)
        assertEquals(monday + 4, b.day)
        assertEquals(18 * 60 + 30, b.minute)
        assertTrue(b.statGuessed)

        val c = QuickAdd.parse("Read 20 pages", monday)
        assertEquals("Read 20 pages", c.title)
        assertEquals(Stat.INT, c.stat)
        assertEquals(Difficulty.D, c.difficulty)
        assertNull(c.day)

        val d = QuickAdd.parse("meditate daily S-rank", monday)
        assertTrue(d.daily)
        assertEquals(Difficulty.S, d.difficulty)
        assertEquals("Meditate", d.title)
    }

    @Test
    fun snoozeHidesOneOffGatesButNotDailies() {
        var s = GameLogic.awaken("a", monday)
        s = GameLogic.addQuest(s, "Clean room", Stat.SEN, Difficulty.E, daily = false)
        val gate = s.quests.last()
        val daily = s.quests.first { it.daily }
        s = GameLogic.snoozeQuest(s, gate.id, monday + 1)
        s = GameLogic.snoozeQuest(s, daily.id, monday + 1)
        assertTrue(s.quests.last().snoozed(monday))
        assertFalse(s.quests.last().snoozed(monday + 1))
        assertFalse(s.quests.first { it.daily }.snoozed(monday))
    }

    @Test
    fun rankDaysAreStampedOnce() {
        var s = GameLogic.awaken("a", monday)
        s = GameLogic.stampRank(s)
        assertEquals(monday, s.player!!.rankDays[Rank.E])
        s = s.copy(player = s.player!!.copy(level = 10), lastResetDay = monday + 9)
        s = GameLogic.stampRank(GameLogic.stampRank(s))
        assertEquals(monday + 9, s.player!!.rankDays[Rank.D])
        assertEquals(monday, s.player!!.rankDays[Rank.E])
    }

    // ---------------------------------------------------------------- growth, intervals, dark hours

    @Test
    fun steadyEffortTracksTheOnePercentCurve() {
        val log = (monday - 40..monday).associateWith { DayLog(xp = 50) }
        val curve = Growth.curve(log, monday)
        assertEquals(curve.last().ideal, curve.last().actual, .01f)
        assertEquals(31, curve.size) // the starting line + 30 days
        assertEquals(0, Growth.score(log, monday).pct)
        val idle = log + ((monday - 6..monday).associateWith { DayLog() })
        assertTrue(Growth.curve(idle, monday).last().actual < 100f * 1.01f.let { Math.pow(it.toDouble(), 24.0).toFloat() })
        assertEquals(-100, Growth.score(idle, monday).pct)
    }

    /** A real first fortnight: started on day 0, a quiet first week, a strong second one. */
    @Test
    fun theChartStartsOnYourFirstDayAndSmallWeeksArentPercentages() {
        val day0 = monday - 16
        fun l(xp: Int, gold: Int = 0, quests: Int = 0, habits: Int = 0) = DayLog(xp, gold, quests, habits)
        val log = mapOf(
            day0 to l(0, 1), day0 + 1 to l(70, 23, 3), day0 + 2 to l(0, 6), day0 + 6 to l(0, 4), day0 + 7 to l(10, 11, habits = 1),
            day0 + 8 to l(0, 1), day0 + 9 to l(10, 3, habits = 1), day0 + 10 to l(10, 20, habits = 1), day0 + 11 to l(100, 30, 4),
            day0 + 12 to l(380, 82, 4), day0 + 13 to l(100, 38, 3), day0 + 14 to l(0, 6), day0 + 16 to l(360, 116, 5),
        )
        val curve = Growth.curve(log, monday)
        // Nothing before the first day counts: the chart is 17 days long plus the starting line.
        assertEquals(day0 - 1, curve.first().day)
        assertEquals(18, curve.size)
        assertTrue("index ${curve.last().actual}", curve.last().actual > 95f)
        // Last week had 20 EXP: the score is the EXP difference, not +4650%.
        val s = Growth.score(log, monday)
        assertEquals(null, s.pct)
        assertEquals(930, s.change)
        // A habit-only day holds the index; a gold-only day (clean hours) is a day with nothing done.
        val habitOnly = Growth.curve(mapOf(monday - 2 to l(50, quests = 1), monday - 1 to l(0, habits = 1)), monday).map { it.actual }
        assertEquals(habitOnly[1], habitOnly[2], .001f)
        val goldOnly = Growth.curve(mapOf(monday - 2 to l(50, quests = 1), monday - 1 to l(0, gold = 5)), monday).map { it.actual }
        assertEquals(goldOnly[1] * .99f, goldOnly[2], .001f)
    }

    @Test
    fun intervalsAndNightWeighting() {
        assertEquals(listOf(0L..20L, 30L..50L, 60L..100L), Intervals.subtract(listOf(0L..100L), listOf(20L..30L, 50L..60L)))
        val start = LocalDate.ofEpochDay(monday).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() + (22 * 60 + 30) * 60_000L
        assertEquals(90 * 60_000L, DarkHours.weighted(listOf(start..start + 60 * 60_000L), ZoneOffset.UTC))
    }

    // ---------------------------------------------------------------- blueprint + reminders

    @Test
    fun blueprintsReadAsSentences() {
        assertEquals("After I pour my coffee, I will meditate.", HabitLogic.blueprint(Habit(1, "meditate", form = HabitForm.STACK, anchor = "pour my coffee")))
        assertEquals("After I do 20 push-ups, I will check Instagram.", HabitLogic.blueprint(Habit(1, "do 20 push-ups", form = HabitForm.BUNDLE, want = "check Instagram")))
        assertEquals("I will study at 18:00 in the library.", HabitLogic.blueprint(Habit(1, "study", form = HabitForm.PLAN, time = 18 * 60, location = "the library")))
        assertNull(HabitLogic.blueprint(Habit(1, "x")))
    }

    @Test
    fun remindersAreAmpleAndAlarmsComeLate() {
        val slots = HabitReminders.slotsFor(Habit(1, "x", alarms = 2))
        assertEquals(listOf(600, 780, 1110, 1230), slots.filter { !it.alarm }.map { it.minute })
        assertEquals(listOf(1260, 1335), slots.filter { it.alarm }.map { it.minute })
        // A muted-today habit gets nothing; done habits get nothing.
        var (s, id) = withHabit(Habit(0, "x", createdDay = monday))
        assertEquals(1, HabitReminders.open(s, monday, 1).size)
        s = GameLogic.muteHabit(s, id, monday, forever = false)
        assertTrue(HabitReminders.open(s, monday, 1).isEmpty())
        assertEquals(1, HabitReminders.open(s, monday + 1, 1).size)
        s = GameLogic.muteHabit(s, id, monday, forever = true)
        assertTrue(HabitReminders.open(s, monday + 1, 1).isEmpty())
        assertTrue(HabitReminders.compose(s.habits.last(), 0, missedYesterday = true, hour = 12).contains("Never miss twice"))
    }
}
