package com.example.producitivityapp

import com.example.producitivityapp.data.CleanHours
import com.example.producitivityapp.data.GameLogic
import com.example.producitivityapp.data.Habit
import com.example.producitivityapp.data.HabitFreq
import com.example.producitivityapp.data.HabitLogic
import com.example.producitivityapp.data.Player
import com.example.producitivityapp.data.Rank
import com.example.producitivityapp.data.Stat
import com.example.producitivityapp.data.SystemMessage
import com.example.producitivityapp.schedule.ClassKind
import com.example.producitivityapp.schedule.Course
import com.example.producitivityapp.schedule.CourseSession
import com.example.producitivityapp.schedule.EventKinds
import com.example.producitivityapp.schedule.Repeat
import com.example.producitivityapp.schedule.ScheduleEvent
import com.example.producitivityapp.schedule.ScheduleLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class HabitsAndCoursesTest {
    private val monday = LocalDate.of(2026, 11, 9).toEpochDay()
    private val utc = ZoneOffset.UTC

    // ---------------------------------------------------------------- habits

    @Test
    fun dailyStreakCountsBackFromTodayOrYesterday() {
        val h = Habit(1, "Read", createdDay = monday - 10, done = setOf(monday - 3, monday - 2, monday - 1))
        assertEquals(3, HabitLogic.streak(h, monday, 1)) // today not done yet doesn't break it
        assertEquals(4, HabitLogic.streak(h.copy(done = h.done + monday), monday, 1))
        assertEquals(0, HabitLogic.streak(h, monday + 1, 1)) // missed today (Monday) -> broken by Tuesday
    }

    @Test
    fun setDayHabitsOnlyCountTheirDays() {
        // Mon + Thu habit, done on the last three of those days.
        val h = Habit(1, "Gym", freq = HabitFreq.DAYS, days = setOf(1, 4), createdDay = monday - 30,
            done = setOf(monday - 7, monday - 4, monday))
        assertEquals(3, HabitLogic.streak(h, monday + 2, 1))
        assertFalse(HabitLogic.isDueOn(h, monday + 1, 1)) // Tuesday
        assertTrue(HabitLogic.isDueOn(h, monday + 3, 1))  // Thursday
    }

    @Test
    fun weeklyHabitsCountWeeksAndDropOffOnceMet() {
        val h = Habit(1, "Call family", freq = HabitFreq.WEEKLY, perWeek = 2, createdDay = monday - 21,
            done = setOf(monday - 13, monday - 11, monday - 6, monday - 2))
        assertEquals(2, HabitLogic.streak(h, monday + 1, 1)) // last two weeks met, this week pending
        val thisWeek = h.copy(done = h.done + setOf(monday, monday + 1))
        assertFalse(HabitLogic.isDueOn(thisWeek, monday + 2, 1)) // target met -> off today's list
        assertEquals(3, HabitLogic.streak(thisWeek, monday + 2, 1))
    }

    @Test
    fun weekStartChangesTheWeek() {
        assertEquals(monday, HabitLogic.weekStartOf(monday + 3, 1))
        assertEquals(monday - 1, HabitLogic.weekStartOf(monday + 3, 7)) // Sunday start
        assertEquals(listOf(7, 1, 2, 3, 4, 5, 6), ScheduleLogic.weekOrder(7))
    }

    @Test
    fun habitCheckInPaysAndUndoRefunds() {
        var s = GameLogic.awaken("a", monday)
        s = GameLogic.addHabit(s, Habit(0, "Stretch", stat = Stat.AGI, createdDay = monday))
        val id = s.habits.single().id
        val before = s.player!!
        val done = GameLogic.toggleHabit(s, id, monday).state
        assertEquals(before.gold + HabitLogic.GOLD, done.player!!.gold)
        assertEquals(HabitLogic.XP, done.player!!.statXp[Stat.AGI])
        assertEquals(1, done.log[monday]!!.habits)
        val undone = GameLogic.toggleHabit(done, id, monday).state
        assertEquals(before.gold, undone.player!!.gold)
        assertEquals(before.xp, undone.player!!.xp)
        // Two days ago is too late to log.
        assertEquals(s, GameLogic.toggleHabit(s, id, monday - 2).state)
    }

    @Test
    fun streakMilestoneFiresOnce() {
        var s = GameLogic.awaken("a", monday)
        s = GameLogic.addHabit(s, Habit(0, "Read", createdDay = monday - 10, done = emptySet()))
        val id = s.habits.single().id
        s = s.copy(habits = s.habits.map { it.copy(done = (monday - 6 until monday).toSet()) })
        val r = GameLogic.toggleHabit(s, id, monday)
        assertTrue(r.messages.any { it is SystemMessage.HabitMilestone && it.streak == 7 })
    }

    // ---------------------------------------------------------------- reward side effects + rank ladder

    @Test
    fun unhealthyRewardDrainsTrainedPointsThenAllocated() {
        val p = Player("a", statXp = Stat.entries.associateWith { 0 } + (Stat.VIT to 75), allocated = Stat.entries.associateWith { 0 } + (Stat.VIT to 2))
        assertEquals(13, p.statValue(Stat.VIT))
        val drained = GameLogic.drainStat(p, Stat.VIT, 2)
        assertEquals(11, drained.statValue(Stat.VIT))
        assertEquals(25, drained.statXp[Stat.VIT]) // partial progress kept
        assertEquals(10, GameLogic.drainStat(p, Stat.VIT, 9).statValue(Stat.VIT)) // never below base
    }

    @Test
    fun buyingASnackCostsVitality() {
        var s = GameLogic.awaken("a", monday)
        val snack = s.rewards.first { it.hasPenalty }
        s = s.copy(player = s.player!!.copy(gold = 500, allocated = Stat.entries.associateWith { 1 }))
        val r = GameLogic.buyReward(s, snack.id)
        assertEquals(s.player!!.statValue(snack.penaltyStat!!) - snack.penaltyPoints, r.state.player!!.statValue(snack.penaltyStat!!))
        assertEquals(snack.penaltyStat, (r.messages.single() as SystemMessage.RewardClaimed).penaltyStat)
    }

    @Test
    fun rankLadderListsEveryRank() {
        val ladder = GameLogic.rankLadder(Player("a", level = 12, xp = 0))
        assertEquals(Rank.entries.size, ladder.size)
        assertTrue(ladder.first { it.rank == Rank.D }.reached)
        val c = ladder.first { it.rank == Rank.C }
        assertEquals((12 until 20).sumOf { GameLogic.xpForLevel(it) }, c.expNeeded)
        assertTrue(ladder.last().expNeeded > c.expNeeded)
    }

    // ---------------------------------------------------------------- clean hours + weekly report

    @Test
    fun cleanHoursSkipTouchedAndSleepingHours() {
        val day = LocalDate.ofEpochDay(monday).atStartOfDay(utc).toInstant().toEpochMilli()
        val h = 3_600_000L
        // 06:00–12:00: 06 is asleep, 09:10–09:20 on Instagram -> 07, 08, 10, 11 are clean.
        val used = listOf((day + 9 * h + 600_000)..(day + 9 * h + 1_200_000))
        assertEquals(4, CleanHours.count(used, day + 6 * h, day + 12 * h, utc))
        val r = GameLogic.cleanHoursReward(GameLogic.awaken("a", monday), 4)
        assertEquals(4 * CleanHours.GOLD_PER_HOUR, r.state.player!!.gold)
    }

    @Test
    fun weeklyReportSumsTheLog() {
        var s = GameLogic.awaken("a", monday)
        s = GameLogic.completeQuest(s, s.quests.first().id).state
        s = GameLogic.rollover(s, monday + 1).state
        s = GameLogic.completeQuest(s, s.quests.first().id).state
        val r = GameLogic.weekReport(s, monday)
        assertEquals(2, r.quests)
        assertEquals(s.quests.first().difficulty.xp * 2, r.xp)
        assertEquals(0, r.prevQuests)
    }

    // ---------------------------------------------------------------- courses, types, clashes

    @Test
    fun courseClassesBecomeColouredWeeklyEvents() {
        val c = Course(3, "CS F211", "Data Structures", 0xFF52F0B4, startDay = monday, endDay = monday + 27, sessions = listOf(
            CourseSession(ClassKind.LECTURE, setOf(1, 3, 5), 600, 650, "F102"),
            CourseSession(ClassKind.LAB, setOf(4), 840, 960, "Lab 2", skips = setOf(monday + 10)),
        ))
        val events = c.toEvents()
        assertEquals(2, events.size)
        assertTrue(events.all { it.repeat == Repeat.WEEKLY && it.courseId == 3L && it.id < 0 })
        assertEquals(1, Course.sessionIndex(events[1].id))
        assertEquals(3, ScheduleLogic.occurrencesOn(events, monday + 2).size + ScheduleLogic.occurrencesOn(events, monday + 3).size + 1)
        assertFalse(events[1].occursOn(monday + 10)) // skipped lab
        assertEquals("Lab", EventKinds.resolve(events[1], EventKinds.defaults).label)
        assertEquals(0xFF52F0B4, EventKinds.resolve(events[1], EventKinds.defaults).argb)
    }

    @Test
    fun oneLectureCardCanHaveDifferentTimesPerDay() {
        // Mon/Wed 10:00–10:50, Fri 14:00–14:50, all in one session.
        val lec = CourseSession(ClassKind.LECTURE, setOf(1, 3, 5), 600, 650, dayTimes = mapOf(5 to (840 to 890), 2 to (0 to 50)))
        val c = Course(7, "MATH F111", "", 0xFF3FA9FF, startDay = monday, sessions = listOf(
            CourseSession(ClassKind.TUTORIAL, setOf(2), 480, 530), lec))
        val events = c.toEvents()
        assertEquals(3, events.size)
        val lecEvents = events.filter { Course.sessionIndex(it.id) == 1 }
        assertEquals(listOf(setOf(1, 3), setOf(5)), lecEvents.map { it.days })
        assertEquals(listOf(600, 840), lecEvents.map { it.startMin })
        assertTrue(events.all { Course.courseIdOf(it.id) == 7L })
        assertEquals(events.size, events.map { it.id }.toSet().size)
        assertEquals(840, ScheduleLogic.occurrencesOn(events, monday + 4).single().event.startMin)
        // Overrides for unchosen days, or equal to the default, are dropped.
        assertEquals(mapOf(5 to (840 to 890)), lec.copy(dayTimes = lec.dayTimes + (1 to (600 to 650))).cleaned().dayTimes)
        assertFalse(lec.copy(dayTimes = mapOf(5 to (900 to 840))).valid)
    }

    @Test
    fun deletedTypesFallBackToOther() {
        val e = ScheduleEvent(1, "x", type = "custom_1", date = monday, startMin = 0, endMin = 60)
        assertEquals(EventKinds.OTHER, EventKinds.resolve(e, EventKinds.defaults))
    }

    @Test
    fun clashesAreFoundButNotAdjacentEvents() {
        val lecture = ScheduleEvent(1, "Lecture", date = monday, startMin = 600, endMin = 660, repeat = Repeat.WEEKLY, days = setOf(1, 3))
        val gym = ScheduleEvent(2, "Gym", date = monday + 2, startMin = 630, endMin = 700)        // Wed, overlaps
        val after = ScheduleEvent(3, "Lunch", date = monday, startMin = 660, endMin = 720)        // starts as it ends
        val clashes = ScheduleLogic.clashes(lecture, listOf(gym, after), monday)
        assertEquals(listOf(2L), clashes.map { it.event.id })
        assertEquals(monday + 2, clashes.single().day)
    }
}
