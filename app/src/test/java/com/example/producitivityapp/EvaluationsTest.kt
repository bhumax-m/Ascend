package com.example.producitivityapp

import com.example.producitivityapp.data.CheckIn
import com.example.producitivityapp.data.CheckInPrompt
import com.example.producitivityapp.data.DayEntry
import com.example.producitivityapp.data.GameLogic
import com.example.producitivityapp.data.GameState
import com.example.producitivityapp.data.Note
import com.example.producitivityapp.data.NotesRepo
import com.example.producitivityapp.data.Player
import com.example.producitivityapp.evals.EvalBook
import com.example.producitivityapp.evals.EvalKind
import com.example.producitivityapp.evals.EvalLogic
import com.example.producitivityapp.evals.EvalRepo
import com.example.producitivityapp.evals.Need
import com.example.producitivityapp.evals.applyTemplate
import com.example.producitivityapp.evals.awaitingMarks
import com.example.producitivityapp.evals.setup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class EvaluationsTest {
    private val today = 20_000L
    private val course = 7L
    private val name = { _: Long -> "CS U111" }

    /** 4 quizzes out of 15 (best 3) and a mid-sem out of 60. */
    private fun book(): EvalBook {
        var b = EvalLogic.addComponents(EvalBook(), course, "Quiz", EvalKind.QUIZ, 4, 15f, bestOf = 3)
        b = EvalLogic.addComponents(b, course, "Mid-sem", EvalKind.MIDSEM, 1, 60f)
        return b
    }
    private fun EvalBook.scored(vararg s: Pair<String, Float?>) = copy(evals = evals.map { e -> s.find { it.first == e.name }?.let { e.copy(score = it.second) } ?: e })

    @Test fun bestOfCountsOnlyTheBestAndKnowsWhatsStillPossible() {
        val b = book().scored("Quiz 1" to 12f, "Quiz 2" to 6f, "Quiz 3" to 15f)
        val s = EvalLogic.standing(b, course)
        assertEquals(33f, s.earned)          // 15 + 12 + 6 (only three graded so far)
        assertEquals(45f, s.evaluated)
        assertEquals(105f, s.total)          // best 3 × 15 + 60
        assertEquals(102f, s.bestPossible)   // 15 + 15 + 12 + 60: quiz 4 can replace the 6
        val n = EvalLogic.need(b, course) as Need.Needs   // target 80% = 84
        assertEquals(51f, n.marks)
        assertEquals(69f, n.outOf)
    }

    @Test fun targetsCanBeReachedOrBeOutOfReach() {
        var b = book().scored("Quiz 1" to 15f, "Quiz 2" to 15f, "Quiz 3" to 15f, "Mid-sem" to 50f)
        assertTrue(EvalLogic.need(b, course) is Need.Reached)
        b = book().scored("Quiz 1" to 0f, "Quiz 2" to 0f, "Quiz 3" to 0f, "Quiz 4" to 0f, "Mid-sem" to 20f)
        assertTrue(EvalLogic.need(b, course) is Need.OutOfReach)
    }

    @Test fun buffersCountMissesAndFlagLowScores() {
        val b = book().scored("Quiz 1" to 14f, "Quiz 2" to 5f, "Quiz 3" to 13f, "Quiz 4" to 12f)
        val bu = EvalLogic.buffers(b, course).single()
        assertEquals(1, bu.total)
        assertEquals(listOf("Quiz 2"), bu.dropping.map { it.name })
        assertEquals(listOf("Quiz 2"), bu.risky.map { it.name })
        val missed = b.copy(evals = b.evals.map { if (it.name == "Quiz 4") it.copy(score = null, missed = true) else it })
        assertEquals(0, EvalLogic.buffers(missed, course).single().left)
        assertEquals("A", EvalLogic.grade(b.copy(courses = listOf(com.example.producitivityapp.evals.CourseMarks(course, cutoffs = mapOf("A" to 85f, "B" to 70f)))), course, 90f))
    }

    @Test fun thePlannerWorksBackFromTheExam() {
        var b = book()
        b = EvalLogic.addTopic(b, course, "Trees", 3)
        b = EvalLogic.addTopic(b, course, "Heaps", 2)
        val topics = b.topics.map { it.id }
        b = b.copy(evals = b.evals.map { if (it.kind == EvalKind.MIDSEM) it.copy(day = today + 10, topicIds = topics) else it })
        val plan = EvalLogic.plan(b, today, name, { 90 })
        val learn = plan.sessions.filter { !it.revise }
        assertEquals(5, learn.size)                                  // 3 for Trees + 2 for Heaps
        assertTrue(learn.all { it.day <= today + 8 })                // done two days before
        assertTrue(plan.sessions.groupBy { it.day }.all { (_, s) -> s.sumOf { it.minutes } <= 90 })
        assertTrue(learn.groupBy { it.topicId }.all { (_, s) -> s.map { it.day }.toSet().size == s.size })   // one per topic a day
        assertEquals(setOf(today + 7, today + 9), plan.sessions.filter { it.revise }.map { it.day }.toSet())
        assertEquals(0, plan.unplaced)
        // Tomorrow, with eight hard topics: it can't all fit, and the plan says so.
        var crunch = book()
        repeat(8) { crunch = EvalLogic.addTopic(crunch, course, "T$it", 3) }
        crunch = crunch.copy(evals = crunch.evals.map { if (it.kind == EvalKind.MIDSEM) it.copy(day = today + 1, topicIds = crunch.topics.map { t -> t.id }) else it })
        val p2 = EvalLogic.plan(crunch, today, name, { 120 })
        assertTrue(p2.unplaced > 0)
        assertTrue(p2.warnings.any { it.startsWith("Not enough time") })
    }

    @Test fun crowdedWeeksAreFlagged() {
        var b = EvalLogic.addComponents(EvalBook(), course, "Test", EvalKind.QUIZ, 3, 10f)
        b = b.copy(evals = b.evals.mapIndexed { i, e -> e.copy(day = today + 5 + i * 2) })
        assertTrue(EvalLogic.plan(b, today, name).warnings.any { it.startsWith("Busy week") })
    }

    @Test fun studyDungeonsAreAddedOnceAndCountWhenCleared() {
        var b = book()
        b = EvalLogic.addTopic(b, course, "Trees", 2)
        b = b.copy(evals = b.evals.map { if (it.kind == EvalKind.MIDSEM) it.copy(day = today + 3, topicIds = listOf(b.topics.single().id)) else it })
        val s0 = GameState(player = Player("T"), lastResetDay = today, nextId = 10)
        val plan = EvalLogic.plan(b, today, name)
        val (s1, b1) = EvalLogic.syncDungeons(s0, b, plan, today)
        val added = s1.quests.filter { it.title.startsWith(EvalLogic.STUDY_PREFIX) }
        assertEquals(plan.on(today).size, added.size)
        assertTrue(added.isNotEmpty())
        // Syncing again the same day adds nothing.
        assertEquals(s1, EvalLogic.syncDungeons(s1, b1, plan, today).first)
        // Clearing it counts a session for the topic.
        val q = added.first()
        val done = EvalLogic.onSessionDone(b1, b1.dungeons.getValue(q.id), today)
        assertEquals(1, done.topics.single().done)
        assertEquals(0, EvalLogic.onSessionDone(done, b1.dungeons.getValue(q.id), today, undo = true).topics.single().done)
        // Next day: the unfinished dungeon is taken down (the plan moved it).
        val (s2, _) = EvalLogic.syncDungeons(s1, b1, EvalLogic.plan(b1, today + 1, name), today + 1)
        assertTrue(s2.quests.none { it.id == q.id })
        // A finished one stays.
        val cleared = GameLogic.completeQuest(s1, q.id).state
        assertTrue(EvalLogic.syncDungeons(cleared, b1, EvalLogic.plan(b1, today + 1, name), today + 1).first.quests.any { it.id == q.id })
    }

    @Test fun theBookSurvivesSaving() {
        var b = book().scored("Quiz 1" to 12.5f)
        b = EvalLogic.addTopic(b, course, "Trees", 3)
        b = b.copy(evals = b.evals.map { if (it.name == "Quiz 2") it.copy(missed = true, day = today, revised = setOf(today - 1)) else it },
            dungeons = mapOf(4L to "T:1:2"), offered = setOf("T:1:2"), offeredDay = today, dailyMinutes = 180,
            courses = listOf(com.example.producitivityapp.evals.CourseMarks(course, 75, mapOf("A" to 85f))))
        assertEquals(b, EvalRepo.decode(EvalRepo.encode(b)))
    }

    @Test fun templatesAndTheDevSampleGiveAWorkingSetup() {
        val b = EvalLogic.run { applyTemplate(EvalBook(), course, com.example.producitivityapp.evals.CourseTemplate.WITH_LAB) }
        assertEquals(100f, EvalLogic.standing(b, course).total)    // best 6 of 8 labs × 5 + 20 + 20 + 30
        assertEquals(2, EvalLogic.buffers(b, course).single().total)
        val sample = com.example.producitivityapp.data.DevTools.sampleEvals(EvalBook(), course, today)
        val s = EvalLogic.run { setup(sample, course) }
        assertTrue(s.done)
        assertEquals(listOf("Quiz 1"), EvalLogic.run { awaitingMarks(sample, today) }.map { it.name })
        assertTrue(EvalLogic.plan(sample, today, name).sessions.isNotEmpty())
        val marked = com.example.producitivityapp.data.DevTools.randomMarks(sample, course, today)
        assertTrue(EvalLogic.run { awaitingMarks(marked, today) }.isEmpty())
        val shifted = com.example.producitivityapp.data.DevTools.shiftDates(sample, course, 3)
        assertEquals(sample.evals.mapNotNull { it.day?.minus(3) }, shifted.evals.mapNotNull { it.day })
    }

    // ---------------------------------------------------------------- check-in

    @Test fun theCheckInAsksTonightThenFallsToTomorrowMorning() {
        val none = emptyList<DayEntry>()
        assertNull(CheckIn.due(today, 15, none, emptySet(), setOf(today - 1)))              // afternoon, yesterday handled
        assertEquals(CheckInPrompt(today, false), CheckIn.due(today, 21, none, emptySet(), emptySet()))
        assertEquals(CheckInPrompt(today, false), CheckIn.due(today + 1, 2, none, emptySet(), emptySet()))   // 2 AM is still tonight
        // Skipped tonight: nothing more tonight…
        assertNull(CheckIn.due(today, 23, none, setOf(today), emptySet()))
        // …and the next morning it asks about yesterday, once.
        assertEquals(CheckInPrompt(today, true), CheckIn.due(today + 1, 8, none, setOf(today), emptySet()))
        assertNull(CheckIn.due(today + 1, 8, none, setOf(today), setOf(today)))
        // Logged: never asked again.
        val logged = listOf(DayEntry(today, 4, "", today, 0))
        assertNull(CheckIn.due(today, 22, logged, emptySet(), emptySet()))
        assertNull(CheckIn.due(today + 1, 9, logged, emptySet(), emptySet()))
        assertTrue(DayEntry(today, 3, "", today + 1, 0).late)
    }

    @Test fun notesSortPinnedFirstAndSearch() {
        val a = Note(1, "Groceries", "milk", updated = 3)
        val b = Note(2, "Formulas", "Gauss law", pinned = true, updated = 1)
        val c = Note(3, "", "gauss again", updated = 2)
        assertEquals(listOf(2L, 1L, 3L), NotesRepo.sorted(listOf(a, b, c)).map { it.id })
        assertEquals(listOf(2L, 3L), NotesRepo.sorted(listOf(a, b, c), "gauss").map { it.id })
        assertFalse(NotesRepo.sorted(listOf(a), "zzz").isNotEmpty())
    }
}
