package com.example.producitivityapp.evals

import java.time.LocalDate
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// ==================================================================== the pieces

enum class EvalKind(val label: String, val short: String, /** Study sessions planned when it has no topics. */ val prepSessions: Int) {
    QUIZ("Quiz", "QZ", 1),
    LAB("Lab", "LAB", 1),
    ASSIGNMENT("Assignment", "ASN", 1),
    MIDSEM("Mid-sem", "MID", 3),
    COMPRE("Comprehensive", "CMP", 5),
    PROJECT("Project", "PRJ", 2),
    OTHER("Other", "OTH", 1),
}

/**
 * A syllabus topic of a course. Topics are shared: one topic can be in the quiz, the mid-sem and
 * the comprehensive, and studying it counts for all of them.
 */
data class Topic(
    val id: Long,
    val courseId: Long,
    val name: String,
    /** 1 easy … 3 hard: how many study sessions it needs. */
    val difficulty: Int = 2,
    /** 0 not rated, 1 shaky, 2 okay, 3 solid. Shaky topics get an extra session. */
    val confidence: Int = 0,
    /** Study sessions done. */
    val done: Int = 0,
) {
    val needed get() = difficulty.coerceIn(1, 3) + if (confidence == 1) 1 else 0
    val remaining get() = (needed - done).coerceAtLeast(0)
}

/** One graded component of a course: a quiz, a lab, the mid-sem… */
data class Evaluative(
    val id: Long,
    val courseId: Long,
    val name: String,
    val kind: EvalKind,
    /** Marks it is out of (its weight in the course total). */
    val max: Float,
    val day: Long? = null,
    val score: Float? = null,
    /** Missed or skipped: counts as 0 and uses a buffer if it is in a best-of group. */
    val missed: Boolean = false,
    /** Best-of group name ("" = always counts). */
    val group: String = "",
    val topicIds: List<Long> = emptyList(),
    /** Prep sessions done (for components without topics). */
    val prep: Int = 0,
    /** Days a revision session was done. */
    val revised: Set<Long> = emptySet(),
) {
    val graded get() = score != null || missed
    val earned get() = if (missed) 0f else score ?: 0f
}

/** "Best [keep] of the components in [group]" for a course. */
data class BestOf(val courseId: Long, val group: String, val keep: Int)

/** Per-course settings: the target percentage and optional grade cutoffs (percent of the total). */
data class CourseMarks(val courseId: Long, val target: Int = 80, val cutoffs: Map<String, Float> = emptyMap())

data class EvalBook(
    val evals: List<Evaluative> = emptyList(),
    val topics: List<Topic> = emptyList(),
    val groups: List<BestOf> = emptyList(),
    val courses: List<CourseMarks> = emptyList(),
    /** Study time the planner may fill each day. */
    val dailyMinutes: Int = 120,
    val nextId: Long = 1,
    /** Study dungeons on the board: quest id → plan key. */
    val dungeons: Map<Long, String> = emptyMap(),
    /** Day the dungeons were last synced, and the plan keys already offered that day. */
    val offeredDay: Long = 0,
    val offered: Set<String> = emptySet(),
) {
    fun course(id: Long) = courses.find { it.courseId == id } ?: CourseMarks(id)
}

// ==================================================================== marks

/** Where a course stands. */
data class Standing(
    /** Marks counted so far (best-of applied). */
    val earned: Float,
    /** Marks of the components graded so far (best-of applied). */
    val evaluated: Float,
    /** The course total. */
    val total: Float,
    /** The most you can still finish with. */
    val bestPossible: Float,
) {
    val pctSoFar get() = if (evaluated > 0f) earned / evaluated * 100f else null
}

/** What the target needs from what's left. */
sealed interface Need {
    data object NoComponents : Need
    data class Reached(val targetMarks: Float) : Need
    data class Needs(val targetMarks: Float, val marks: Float, val outOf: Float) : Need { val pct get() = marks / outOf * 100f }
    data class OutOfReach(val targetMarks: Float, val bestPct: Float) : Need
}

/** A best-of group's buffers. */
data class Buffers(val group: String, val keep: Int, val size: Int, val used: Int, val dropping: List<Evaluative>, val risky: List<Evaluative>) {
    val total get() = (size - keep).coerceAtLeast(0)
    val left get() = (total - used).coerceAtLeast(0)
}

object EvalLogic {
    fun evalsOf(b: EvalBook, courseId: Long) = b.evals.filter { it.courseId == courseId }
    fun topicsOf(b: EvalBook, courseId: Long) = b.topics.filter { it.courseId == courseId }

    private fun keepOf(b: EvalBook, courseId: Long, group: String, size: Int) =
        (b.groups.find { it.courseId == courseId && it.group == group }?.keep ?: size).coerceIn(0, size)

    /** Course components split into always-counting ones and best-of groups (name → members, keep). */
    private fun parts(b: EvalBook, courseId: Long): Pair<List<Evaluative>, List<Triple<String, List<Evaluative>, Int>>> {
        val all = evalsOf(b, courseId)
        val single = all.filter { it.group.isBlank() }
        val groups = all.filter { it.group.isNotBlank() }.groupBy { it.group }.map { (g, members) -> Triple(g, members, keepOf(b, courseId, g, members.size)) }
        return single to groups
    }

    private fun topSum(values: List<Float>, keep: Int) = values.sortedDescending().take(keep).sum()

    fun standing(b: EvalBook, courseId: Long): Standing {
        val (single, groups) = parts(b, courseId)
        var earned = single.filter { it.graded }.sumOf { it.earned.toDouble() }.toFloat()
        var evaluated = single.filter { it.graded }.sumOf { it.max.toDouble() }.toFloat()
        var total = single.sumOf { it.max.toDouble() }.toFloat()
        var best = single.sumOf { (if (it.graded) it.earned else it.max).toDouble() }.toFloat()
        for ((_, members, keep) in groups) {
            val graded = members.filter { it.graded }
            // The best [keep] graded results count; their maxes are what has been evaluated.
            val counted = graded.sortedByDescending { if (it.max > 0f) it.earned / it.max else 0f }.take(keep)
            earned += counted.sumOf { it.earned.toDouble() }.toFloat()
            evaluated += counted.sumOf { it.max.toDouble() }.toFloat()
            total += topSum(members.map { it.max }, keep)
            best += topSum(members.map { if (it.graded) it.earned else it.max }, keep)
        }
        return Standing(earned, evaluated, total, best)
    }

    fun need(b: EvalBook, courseId: Long): Need {
        val s = standing(b, courseId)
        if (s.total <= 0f) return Need.NoComponents
        val targetMarks = s.total * b.course(courseId).target / 100f
        if (s.earned >= targetMarks) return Need.Reached(targetMarks)
        if (s.bestPossible < targetMarks - .001f) return Need.OutOfReach(targetMarks, s.bestPossible / s.total * 100f)
        return Need.Needs(targetMarks, targetMarks - s.earned, (s.bestPossible - s.earned).coerceAtLeast(.001f))
    }

    /** The grade a percentage gets with the course's cutoffs (highest one reached), if any are set. */
    fun grade(b: EvalBook, courseId: Long, pct: Float): String? =
        b.course(courseId).cutoffs.entries.filter { pct >= it.value }.maxByOrNull { it.value }?.key

    fun buffers(b: EvalBook, courseId: Long): List<Buffers> = parts(b, courseId).second.map { (g, members, keep) ->
        val graded = members.filter { it.graded }
        val dropping = if (graded.size > keep) graded.sortedBy { if (it.max > 0f) it.earned / it.max else 0f }.take(graded.size - keep) else emptyList()
        Buffers(g, keep, members.size, members.count { it.missed }, dropping,
            risky = graded.filter { !it.missed && it.max > 0f && it.earned / it.max < .6f })
    }

    // ---------------------------------------------------------------- readiness

    fun topicReady(t: Topic): Float {
        val study = if (t.needed == 0) 1f else min(t.done, t.needed) / t.needed.toFloat()
        val conf = if (t.confidence == 0) study else t.confidence / 3f
        return (study * .7f + conf * .3f).coerceIn(0f, 1f)
    }

    /** 0..1 how prepared you are for [e]: its topics, or its prep and revision sessions. */
    fun readiness(b: EvalBook, e: Evaluative): Float {
        val topics = b.topics.filter { it.id in e.topicIds }
        val base = if (topics.isNotEmpty()) topics.map(::topicReady).average().toFloat()
        else min(e.prep, e.kind.prepSessions) / e.kind.prepSessions.toFloat()
        val revision = if (e.revised.isNotEmpty()) .1f else 0f
        return (base * .9f + revision + if (topics.isEmpty() && e.prep >= e.kind.prepSessions) .1f else 0f).coerceIn(0f, 1f)
    }

    // ---------------------------------------------------------------- the planner

    /**
     * Plans study sessions for every upcoming evaluation, working back from its date:
     * - each topic gets the sessions it still needs (difficulty, +1 if shaky), finished two days
     *   before its first exam; components without topics get prep sessions by kind;
     * - every exam gets a revision session 3 days before and a final one the day before;
     * - sessions go into the earliest free day (up to [capacity] minutes, one session per topic a
     *   day), nearest deadlines first, no earlier than three weeks out.
     * Sessions that can't fit before their deadline are reported, and so are crowded weeks.
     */
    fun plan(b: EvalBook, today: Long, courseName: (Long) -> String, capacity: (Long) -> Int = { b.dailyMinutes }, sessionMin: Int = 45): StudyPlan {
        val upcoming = b.evals.filter { it.day != null && it.day >= today && !it.graded }.sortedBy { it.day }
        data class Unit(val key: String, val evalId: Long, val courseId: Long, val topicId: Long?, val title: String, val deadline: Long, val weight: Float, val group: String)
        val units = ArrayList<Unit>()
        val pinned = ArrayList<StudySession>()
        // Topics: once each, due before the first exam that uses it.
        val topicFirst = HashMap<Long, Evaluative>()
        upcoming.forEach { e -> e.topicIds.forEach { id -> if (id !in topicFirst) topicFirst[id] = e } }
        for ((tid, e) in topicFirst) {
            val t = b.topics.find { it.id == tid } ?: continue
            val day = e.day!!
            val deadline = if (day - 2 >= today) day - 2 else day - 1
            repeat(t.remaining) { n ->
                units += Unit("T:$tid:${e.id}#$n", e.id, e.courseId, tid, "${courseName(e.courseId)} · ${t.name}", deadline, e.max, "T$tid")
            }
        }
        // Components without topics: prep sessions.
        upcoming.filter { it.topicIds.isEmpty() }.forEach { e ->
            repeat((e.kind.prepSessions - e.prep).coerceAtLeast(0)) { n ->
                units += Unit("G:${e.id}#$n", e.id, e.courseId, null, "${courseName(e.courseId)} · Prepare ${e.name}", e.day!! - 1, e.max, "G${e.id}")
            }
        }
        // Revision, pinned to fixed days.
        upcoming.filter { it.kind != EvalKind.LAB && it.kind != EvalKind.ASSIGNMENT }.forEach { e ->
            val day = e.day!!
            listOf(day - 3 to "Revise", day - 1 to "Final revision").forEach { (d, label) ->
                if (d >= today && d !in e.revised && (d != day - 3 || day - 3 > today - 1)) {
                    pinned += StudySession(d, e.id, e.courseId, null, revise = true, minutes = sessionMin, title = "${courseName(e.courseId)} · $label: ${e.name}", key = "R:${e.id}:$d")
                }
            }
        }
        // Fill the days.
        val used = HashMap<Long, Int>()
        val topicDays = HashMap<String, MutableSet<Long>>()
        val sessions = ArrayList<StudySession>()
        pinned.sortedBy { it.day }.forEach { s ->
            used[s.day] = (used[s.day] ?: 0) + s.minutes
            sessions += s
        }
        var unplaced = 0
        val short = HashMap<Long, Int>()
        units.sortedWith(compareBy<Unit>({ it.deadline }, { -it.weight })).forEach { u ->
            val start = max(today, u.deadline - 21)
            var placed = false
            var d = start
            while (d <= u.deadline) {
                val cap = capacity(d)
                val days = topicDays.getOrPut(u.group) { HashSet() }
                if ((used[d] ?: 0) + sessionMin <= cap && d !in days) {
                    used[d] = (used[d] ?: 0) + sessionMin
                    days += d
                    sessions += StudySession(d, u.evalId, u.courseId, u.topicId, revise = false, minutes = sessionMin, title = u.title, key = u.key.substringBefore('#'))
                    placed = true
                    break
                }
                d++
            }
            if (!placed) { unplaced++; short[u.evalId] = (short[u.evalId] ?: 0) + 1 }
        }
        // Crowded stretches: three or more evaluations within a week.
        val warnings = ArrayList<String>()
        val graded = upcoming.filter { it.kind != EvalKind.LAB }
        val seenWeeks = HashSet<Long>()
        graded.forEach { e ->
            val day = e.day!!
            val inWeek = graded.filter { it.day!! in day..(day + 6) }
            if (inWeek.size >= 3 && seenWeeks.none { kotlin.math.abs(it - day) < 7 }) {
                seenWeeks.add(day)
                warnings += "Busy week from ${LocalDate.ofEpochDay(day).let { "${it.dayOfMonth} ${it.month.name.take(3).lowercase().replaceFirstChar(Char::uppercase)}" }}: " +
                    "${inWeek.size} evaluations. Study for them early."
            }
        }
        short.forEach { (id, n) ->
            b.evals.find { it.id == id }?.let { e -> warnings += "Not enough time before ${courseName(e.courseId)} ${e.name}: $n session${if (n == 1) "" else "s"} short. Add study time or start sooner." }
        }
        return StudyPlan(sessions.sortedWith(compareBy({ it.day }, { it.revise }, { it.title })), unplaced, warnings)
    }

    // ---------------------------------------------------------------- study dungeons

    /** A study session was finished (its dungeon cleared): credit its topic, prep or revision. */
    fun onSessionDone(b: EvalBook, key: String, day: Long, undo: Boolean = false): EvalBook {
        val parts = key.split(':')
        val step = if (undo) -1 else 1
        return when (parts.getOrNull(0)) {
            "T" -> { val tid = parts[1].toLong(); b.copy(topics = b.topics.map { if (it.id == tid) it.copy(done = (it.done + step).coerceAtLeast(0)) else it }) }
            "G" -> { val id = parts[1].toLong(); b.copy(evals = b.evals.map { if (it.id == id) it.copy(prep = (it.prep + step).coerceAtLeast(0)) else it }) }
            "R" -> {
                val id = parts[1].toLong(); val d = parts.getOrNull(2)?.toLongOrNull() ?: day
                b.copy(evals = b.evals.map { if (it.id == id) it.copy(revised = if (undo) it.revised - d else it.revised + d) else it })
            }
            else -> b
        }
    }

    const val STUDY_PREFIX = "📖 "

    /**
     * Puts today's planned sessions on the dungeon board (each once a day). On a new day, the
     * study dungeons still open from before are taken down: the plan has already moved them.
     */
    fun syncDungeons(
        s: com.example.producitivityapp.data.GameState, b: EvalBook, plan: StudyPlan, today: Long,
    ): Pair<com.example.producitivityapp.data.GameState, EvalBook> {
        var state = s
        var book = b
        if (book.offeredDay != today) {
            val stale = book.dungeons.keys.filter { id -> state.quests.find { it.id == id }?.done == false }
            stale.forEach { state = com.example.producitivityapp.data.GameLogic.deleteQuest(state, it) }
            book = book.copy(offeredDay = today, offered = emptySet(), dungeons = emptyMap())
        }
        for (session in plan.on(today)) {
            if (session.key in book.offered) continue
            val diff = com.example.producitivityapp.data.Difficulty.valueOf(dungeonRank(book, session).toString())
            state = com.example.producitivityapp.data.GameLogic.addQuest(state, STUDY_PREFIX + session.title, com.example.producitivityapp.data.Stat.INT, diff, false)
            book = book.copy(dungeons = book.dungeons + ((state.nextId - 1) to session.key), offered = book.offered + session.key)
        }
        return state to book
    }

    /** Difficulty letter for a study dungeon: harder topics are bigger gates. */
    fun dungeonRank(b: EvalBook, s: StudySession): Char = when {
        s.revise -> 'C'
        s.topicId != null -> when (b.topics.find { it.id == s.topicId }?.difficulty ?: 2) { 1 -> 'D'; 3 -> 'B'; else -> 'C' }
        else -> 'C'
    }

    // ---------------------------------------------------------------- editing

    /**
     * Adds [count] components named "[name] 1…n" (or just [name] for one). With [bestOf] > 0 they
     * form a best-of group that keeps the best [bestOf].
     */
    fun addComponents(b: EvalBook, courseId: Long, name: String, kind: EvalKind, count: Int, maxEach: Float, bestOf: Int = 0): EvalBook {
        val n = count.coerceIn(1, 30)
        val group = if (bestOf in 1 until n) uniqueGroup(b, courseId, name) else ""
        var id = b.nextId
        val made = (1..n).map { i ->
            Evaluative(id++, courseId, if (n == 1) name else "$name $i", kind, maxEach, group = group)
        }
        val groups = if (group.isNotBlank()) b.groups + BestOf(courseId, group, bestOf) else b.groups
        return b.copy(evals = b.evals + made, groups = groups, nextId = id)
    }

    private fun uniqueGroup(b: EvalBook, courseId: Long, base: String): String {
        var g = base.ifBlank { "Group" }
        var k = 2
        while (b.groups.any { it.courseId == courseId && it.group == g }) g = "$base ${k++}"
        return g
    }

    fun addTopic(b: EvalBook, courseId: Long, name: String, difficulty: Int = 2) =
        b.copy(topics = b.topics + Topic(b.nextId, courseId, name.trim(), difficulty), nextId = b.nextId + 1)

    fun upsertEval(b: EvalBook, e: Evaluative) = b.copy(evals = b.evals.map { if (it.id == e.id) e else it })
    fun upsertTopic(b: EvalBook, t: Topic) = b.copy(topics = b.topics.map { if (it.id == t.id) t else it })

    fun deleteEval(b: EvalBook, id: Long): EvalBook {
        val e = b.evals.find { it.id == id } ?: return b
        val rest = b.evals - e
        // A group with no members left goes too.
        val groups = b.groups.filter { g -> g.courseId != e.courseId || rest.any { it.courseId == g.courseId && it.group == g.group } }
            .map { g -> val size = rest.count { it.courseId == g.courseId && it.group == g.group }; g.copy(keep = g.keep.coerceAtMost(size)) }
        return b.copy(evals = rest, groups = groups)
    }

    fun deleteTopic(b: EvalBook, id: Long) = b.copy(
        topics = b.topics.filterNot { it.id == id },
        evals = b.evals.map { it.copy(topicIds = it.topicIds - id) },
    )

    fun setKeep(b: EvalBook, courseId: Long, group: String, keep: Int) =
        b.copy(groups = b.groups.map { if (it.courseId == courseId && it.group == group) it.copy(keep = keep.coerceAtLeast(1)) else it })

    fun setCourse(b: EvalBook, c: CourseMarks) = b.copy(courses = b.courses.filterNot { it.courseId == c.courseId } + c)

    /** Everything for a course, e.g. when the course itself is deleted. */
    fun removeCourse(b: EvalBook, courseId: Long) = b.copy(
        evals = b.evals.filterNot { it.courseId == courseId }, topics = b.topics.filterNot { it.courseId == courseId },
        groups = b.groups.filterNot { it.courseId == courseId }, courses = b.courses.filterNot { it.courseId == courseId },
    )

    fun fmt(x: Float) = if (x == x.roundToInt().toFloat()) "${x.roundToInt()}" else "%.1f".format(x)
}

/**
 * Starting shapes for a course's scheme, out of 100. They only save typing: the marks should be
 * edited to match the course handout.
 */
enum class CourseTemplate(val label: String, val blurb: String, val parts: List<TemplatePart>) {
    THEORY("Theory course", "3 quizzes (best 2) · mid-sem · compre", listOf(
        TemplatePart("Quiz", EvalKind.QUIZ, 3, 10f, 2), TemplatePart("Mid-sem", EvalKind.MIDSEM, 1, 30f), TemplatePart("Compre", EvalKind.COMPRE, 1, 50f),
    )),
    WITH_LAB("Theory + lab", "8 labs (best 6) · 2 quizzes · mid-sem · compre", listOf(
        TemplatePart("Lab", EvalKind.LAB, 8, 5f, 6), TemplatePart("Quiz", EvalKind.QUIZ, 2, 10f),
        TemplatePart("Mid-sem", EvalKind.MIDSEM, 1, 20f), TemplatePart("Compre", EvalKind.COMPRE, 1, 30f),
    )),
    PROJECT("Project course", "4 assignments · project · compre", listOf(
        TemplatePart("Assignment", EvalKind.ASSIGNMENT, 4, 10f), TemplatePart("Project", EvalKind.PROJECT, 1, 30f), TemplatePart("Compre", EvalKind.COMPRE, 1, 30f),
    )),
}

data class TemplatePart(val name: String, val kind: EvalKind, val count: Int, val max: Float, val best: Int = 0)

fun EvalLogic.applyTemplate(b: EvalBook, courseId: Long, t: CourseTemplate): EvalBook =
    t.parts.fold(b) { acc, p -> addComponents(acc, courseId, p.name, p.kind, p.count, p.max, p.best) }

/** What a course still needs set up before the planner can help. */
data class Setup(val components: Boolean, val dates: Boolean, val topics: Boolean) {
    val done get() = components && dates && topics
}

fun EvalLogic.setup(b: EvalBook, courseId: Long): Setup {
    val ev = evalsOf(b, courseId)
    return Setup(ev.isNotEmpty(), ev.any { it.day != null }, topicsOf(b, courseId).isNotEmpty())
}

/** Components whose date has passed but have no marks yet. */
fun EvalLogic.awaitingMarks(b: EvalBook, today: Long) = b.evals.filter { it.day != null && it.day < today && !it.graded }.sortedBy { it.day }

/** One planned study session. [key] identifies it for the study dungeons. */
data class StudySession(
    val day: Long,
    val evalId: Long,
    val courseId: Long,
    val topicId: Long?,
    val revise: Boolean,
    val minutes: Int,
    val title: String,
    val key: String,
)

data class StudyPlan(val sessions: List<StudySession>, val unplaced: Int, val warnings: List<String>) {
    fun on(day: Long) = sessions.filter { it.day == day }
}
