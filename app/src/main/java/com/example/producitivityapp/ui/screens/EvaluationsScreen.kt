package com.example.producitivityapp.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.producitivityapp.evals.CourseTemplate
import com.example.producitivityapp.evals.EvalBook
import com.example.producitivityapp.evals.EvalKind
import com.example.producitivityapp.evals.EvalLogic
import com.example.producitivityapp.evals.Evaluative
import com.example.producitivityapp.evals.Need
import com.example.producitivityapp.evals.StudyPlan
import com.example.producitivityapp.evals.Topic
import com.example.producitivityapp.evals.applyTemplate
import com.example.producitivityapp.evals.awaitingMarks
import com.example.producitivityapp.evals.setup
import com.example.producitivityapp.fx.Sfx
import com.example.producitivityapp.fx.SoundFx
import com.example.producitivityapp.schedule.Course
import com.example.producitivityapp.ui.components.SystemButton
import com.example.producitivityapp.ui.components.SystemPanel
import com.example.producitivityapp.ui.theme.Danger
import com.example.producitivityapp.ui.theme.Glow
import com.example.producitivityapp.ui.theme.Gold
import com.example.producitivityapp.ui.theme.Ice
import com.example.producitivityapp.ui.theme.Muted
import com.example.producitivityapp.ui.theme.Success
import com.example.producitivityapp.ui.theme.Violet
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val shortDate = DateTimeFormatter.ofPattern("EEE d MMM")
private fun fmt(x: Float) = EvalLogic.fmt(x)
private fun daysLeft(day: Long, today: Long) = when (val d = day - today) { 0L -> "today"; 1L -> "tomorrow"; -1L -> "yesterday"; else -> if (d < 0) "${-d}d ago" else "in ${d}d" }
private fun parseMarks(s: String) = s.replace(',', '.').trim().toFloatOrNull()?.coerceAtLeast(0f)

private enum class CourseTab(val label: String) { OVERVIEW("OVERVIEW"), COMPONENTS("COMPONENTS"), TOPICS("TOPICS") }

/** Which course page is open, on which tab, with which component unfolded. */
private data class OpenCourse(val courseId: Long, val tab: CourseTab = CourseTab.OVERVIEW, val focus: Long? = null)

/**
 * Schedule → EXAMS. Top to bottom: a summary strip, a setup guide (until something is set up),
 * marks waiting to be entered, what's coming, the study plan, and each course's standing.
 * Edits go through [onEdit] (which also refreshes today's study dungeons).
 */
@Composable
internal fun ExamsPane(
    courses: List<Course>,
    book: EvalBook,
    plan: StudyPlan,
    today: Long,
    onEdit: ((EvalBook) -> EvalBook) -> Unit,
) {
    var open by remember { mutableStateOf<OpenCourse?>(null) }
    // Text read from a handout, and the course it was picked from (if any).
    var handout by remember { mutableStateOf<Pair<HandoutFile, Long?>?>(null) }
    handout?.let { (txt, cid) -> HandoutReview(txt, courses, book, cid, today, onEdit) { handout = null } }
    if (courses.isEmpty()) {
        SystemPanel(Modifier.fillMaxWidth(), title = "Exams & marks", accent = Gold) {
            Step(1, "Add your courses in the COURSES tab.", false)
            Step(2, "Come back here and enter each course's quizzes, labs, mid-sem and compre.", false)
            Step(3, "The System plans your study, tracks marks and buffers, and tells you what you need.", false)
        }
        return
    }
    val byId = courses.associateBy { it.id }
    val upcoming = book.evals.filter { it.day != null && it.day >= today && !it.graded && it.courseId in byId }.sortedBy { it.day }
    val awaiting = EvalLogic.awaitingMarks(book, today).filter { it.courseId in byId }
    val todays = plan.on(today)

    // ---- summary strip
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val next = upcoming.firstOrNull()
        Tile("NEXT", next?.let { "${byId[it.courseId]?.displayName} ${it.name}" } ?: "Nothing dated", next?.let { daysLeft(it.day!!, today) } ?: "",
            if (next != null && next.day!! - today <= 2) Danger else Gold) { next?.let { open = OpenCourse(it.courseId, CourseTab.COMPONENTS, it.id) } }
        Tile("STUDY TODAY", "${todays.size} session${if (todays.size == 1) "" else "s"}", if (todays.isEmpty()) "free" else "${todays.sumOf { it.minutes }} min", Violet) {}
        Tile("MARKS DUE", "${awaiting.size}", if (awaiting.isEmpty()) "all entered" else "to enter", if (awaiting.isEmpty()) Success else Glow) {}
    }

    HandoutPickButton("📄 Import a course handout (PDF or Word)", Gold, Modifier.fillMaxWidth()) { handout = it to null }

    // ---- first-time guide
    val anySetUp = book.evals.any { it.courseId in byId }
    if (!anySetUp) SystemPanel(Modifier.fillMaxWidth(), title = "Set up in three steps", accent = Gold, animate = false) {
        Step(1, "Import the course handout above, or pick a course below and add its components (a ready-made scheme gets you started).", false)
        Step(2, "Give them dates: the plan works back from each one.", false)
        Step(3, "Add syllabus topics and link them, so study sessions are about something real.", false)
        Spacer(Modifier.height(8.dp))
        courses.take(6).chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { c -> SystemButton("Set up ${c.displayName}", { open = OpenCourse(c.id, CourseTab.COMPONENTS) }, Modifier.weight(1f), accent = Color(c.argb)) }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }

    // ---- marks to enter
    if (awaiting.isNotEmpty()) SystemPanel(Modifier.fillMaxWidth(), title = "Enter your marks", accent = Glow, animate = false) {
        Text("These have happened. Type what you got and tap ✓.", style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(bottom = 4.dp))
        awaiting.take(6).forEach { e -> QuickMarks(e, byId[e.courseId], today, onEdit) }
        if (awaiting.size > 6) Text("+${awaiting.size - 6} more inside the courses.", style = MaterialTheme.typography.labelSmall, color = Muted)
    }

    // ---- what's coming
    if (anySetUp) SystemPanel(Modifier.fillMaxWidth(), title = "Up next", accent = Gold, animate = false) {
        if (upcoming.isEmpty()) Text("No dates ahead. Open a course and give its components dates.", style = MaterialTheme.typography.labelSmall, color = Muted)
        upcoming.take(8).forEach { e -> UpcomingRow(e, byId[e.courseId], EvalLogic.readiness(book, e), today) { open = OpenCourse(e.courseId, CourseTab.COMPONENTS, e.id) } }
        plan.warnings.forEach { w -> Text("⚠ $w", style = MaterialTheme.typography.labelSmall, color = Gold, modifier = Modifier.padding(top = 6.dp)) }
    }

    // ---- the plan
    if (anySetUp) SystemPanel(Modifier.fillMaxWidth(), title = "Study plan", accent = Violet, animate = false) {
        Text("TODAY", style = MaterialTheme.typography.labelSmall, color = Violet)
        if (todays.isEmpty()) Text(if (upcoming.isEmpty()) "Nothing to plan yet." else "Nothing planned today. Rest, or get ahead.",
            style = MaterialTheme.typography.labelSmall, color = Muted)
        todays.forEach { s -> PlanLine(s.title, if (s.revise) "REVISE" else "${s.minutes}m", if (s.revise) Gold else Ice) }
        if (todays.isNotEmpty()) Text("They're on your Dungeons board as 📖 study dungeons: clearing one counts the session.",
            style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 4.dp))
        (1..6).map { today + it }.forEach { d ->
            val ss = plan.on(d)
            if (ss.isNotEmpty()) {
                Text(LocalDate.ofEpochDay(d).format(shortDate).uppercase(), style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 8.dp))
                ss.forEach { s -> PlanLine(s.title, if (s.revise) "REVISE" else "${s.minutes}m", if (s.revise) Gold.copy(alpha = .8f) else Ice.copy(alpha = .8f)) }
            }
        }
        val later = plan.sessions.count { it.day > today + 6 }
        if (later > 0) Text("+ $later more sessions after that.", style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 6.dp))
        Text("STUDY TIME A DAY", style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 12.dp))
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(60, 90, 120, 180, 240).forEach { m ->
                Choice(if (m % 60 == 0) "${m / 60}H" else "${m / 60}.5H", book.dailyMinutes == m, Violet) { onEdit { it.copy(dailyMinutes = m) } }
            }
        }
    }

    // ---- courses
    SystemPanel(Modifier.fillMaxWidth(), title = "Courses", animate = false) {
        courses.forEach { c -> CourseMarksCard(c, book) { SoundFx.play(Sfx.CLICK); open = OpenCourse(c.id) } }
    }

    open?.let { o -> byId[o.courseId]?.let { c -> CourseEvalEditor(c, book, today, o, onEdit, onDismiss = { open = null }, onHandout = { handout = it to c.id }) } }
}

@Composable
private fun RowScope.Tile(label: String, value: String, sub: String, color: Color, onClick: () -> Unit) {
    Column(
        Modifier.weight(1f).fillMaxHeight().background(color.copy(alpha = .08f)).border(1.dp, color.copy(alpha = .4f)).clickable(onClick = onClick).padding(8.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = color)
        Text(value, style = MaterialTheme.typography.labelLarge, color = Ice, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.labelSmall, color = Muted)
    }
}

@Composable
private fun Step(n: Int, text: String, done: Boolean) {
    Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.Top) {
        Text(if (done) "✓" else "$n", style = MaterialTheme.typography.labelLarge, color = if (done) Success else Gold,
            modifier = Modifier.width(24.dp).border(1.dp, (if (done) Success else Gold).copy(alpha = .6f)), textAlign = TextAlign.Center)
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.labelSmall, color = if (done) Muted else Ice)
    }
}

/** One row of "enter your marks": type the score, ✓, done. */
@Composable
private fun QuickMarks(e: Evaluative, c: Course?, today: Long, onEdit: ((EvalBook) -> EvalBook) -> Unit) {
    var v by remember(e.id) { mutableStateOf("") }
    val m = parseMarks(v)
    val ok = m != null && m <= e.max
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("${c?.displayName ?: ""} · ${e.name}", style = MaterialTheme.typography.labelLarge, color = c?.let { Color(it.argb) } ?: Ice, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${daysLeft(e.day!!, today)} · out of ${fmt(e.max)}" + if (m != null && m > e.max) " · more than the max" else "",
                style = MaterialTheme.typography.labelSmall, color = if (m != null && m > e.max) Danger else Muted)
            Text("MISSED IT", style = MaterialTheme.typography.labelSmall, color = Muted.copy(alpha = .8f),
                modifier = Modifier.clickable { onEdit { EvalLogic.upsertEval(it, e.copy(missed = true)) } }.padding(vertical = 2.dp))
        }
        Box(Modifier.width(96.dp)) { SystemTextField(v, { v = it.take(6) }, "/${fmt(e.max)}", KeyboardType.Decimal) }
        Text("✓", style = MaterialTheme.typography.titleMedium, color = if (ok) Success else Muted.copy(alpha = .4f),
            modifier = Modifier.clickable(enabled = ok) { SoundFx.play(Sfx.STAT_UP); onEdit { EvalLogic.upsertEval(it, e.copy(score = m, missed = false)) } }.padding(12.dp))
    }
}

@Composable
private fun UpcomingRow(e: Evaluative, c: Course?, ready: Float, today: Long, onClick: () -> Unit) {
    val color = c?.let { Color(it.argb) } ?: Glow
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(vertical = 4.dp).background(color.copy(alpha = .06f)).clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(4.dp).fillMaxHeight().background(color))
        Column(Modifier.width(70.dp).padding(start = 8.dp)) {
            Text(LocalDate.ofEpochDay(e.day!!).format(DateTimeFormatter.ofPattern("d MMM")).uppercase(), style = MaterialTheme.typography.labelLarge, color = Ice)
            Text(daysLeft(e.day, today), style = MaterialTheme.typography.labelSmall, color = if (e.day - today <= 2) Danger else Muted)
        }
        Column(Modifier.weight(1f).padding(vertical = 6.dp, horizontal = 6.dp)) {
            Text("${c?.displayName ?: ""} · ${e.name}", style = MaterialTheme.typography.labelLarge, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).height(5.dp).background(Muted.copy(alpha = .2f))) {
                    Box(Modifier.fillMaxWidth(ready).height(5.dp).background(if (ready >= .75f) Success else if (ready >= .4f) Gold else Danger))
                }
                Text("  READY ${(ready * 100).toInt()}% · /${fmt(e.max)}", style = MaterialTheme.typography.labelSmall, color = Muted)
            }
        }
    }
}

@Composable
private fun PlanLine(title: String, tag: String, color: Color) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("▸ $title", style = MaterialTheme.typography.labelSmall, color = color, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(tag, style = MaterialTheme.typography.labelSmall, color = Muted)
    }
}

/** "62% of what's left" etc. */
private fun needText(n: Need): Pair<String, Color> = when (n) {
    Need.NoComponents -> "Add components to see what you need." to Muted
    is Need.Reached -> "Target reached: ${fmt(n.targetMarks)} marks are already banked." to Success
    is Need.Needs -> "For your target: ${fmt(n.marks)} more of the ${fmt(n.outOf)} left (${n.pct.toInt()}%)." to (if (n.pct > 85f) Danger else if (n.pct > 65f) Gold else Ice)
    is Need.OutOfReach -> "Target out of reach: the best you can now finish with is ${n.bestPct.toInt()}%." to Danger
}

/** Banked marks (solid), what's still possible (faint) and the target (gold tick). */
@Composable
private fun MarksBar(earned: Float, best: Float, total: Float, target: Int, color: Color, height: Int = 6) {
    if (total <= 0f) return
    Box(Modifier.fillMaxWidth().padding(vertical = 5.dp).height(height.dp).background(Muted.copy(alpha = .15f))) {
        Box(Modifier.fillMaxWidth((best / total).coerceIn(0f, 1f)).height(height.dp).background(color.copy(alpha = .25f)))
        Box(Modifier.fillMaxWidth((earned / total).coerceIn(0f, 1f)).height(height.dp).background(color))
        Box(Modifier.fillMaxWidth(target / 100f).height(height.dp)) { Box(Modifier.align(Alignment.CenterEnd).width(2.dp).height(height.dp).background(Gold)) }
    }
}

@Composable
private fun CourseMarksCard(c: Course, book: EvalBook, onClick: () -> Unit) {
    val color = Color(c.argb)
    val s = EvalLogic.standing(book, c.id)
    val target = book.course(c.id).target
    val setup = EvalLogic.setup(book, c.id)
    Column(Modifier.fillMaxWidth().padding(vertical = 5.dp).background(color.copy(alpha = .06f)).border(1.dp, color.copy(alpha = .3f)).clickable(onClick = onClick).padding(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(c.displayName, style = MaterialTheme.typography.titleMedium, color = color, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (s.total > 0f) "${fmt(s.earned)} / ${fmt(s.total)}" else "SET UP ▸", style = MaterialTheme.typography.labelLarge, color = if (s.total > 0f) Ice else Gold)
        }
        if (!setup.done) Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf("Components" to setup.components, "Dates" to setup.dates, "Topics" to setup.topics).forEach { (l, ok) ->
                Text((if (ok) "✓ " else "◻ ") + l, style = MaterialTheme.typography.labelSmall, color = if (ok) Success else Muted)
            }
        }
        if (s.total > 0f) {
            MarksBar(s.earned, s.bestPossible, s.total, target, color)
            val pct = s.pctSoFar
            Text(
                (if (pct != null) "${pct.toInt()}% on what's been graded" + (EvalLogic.grade(book, c.id, pct)?.let { " · on track for $it" } ?: "") else "Nothing graded yet") + " · target $target%",
                style = MaterialTheme.typography.labelSmall, color = Muted,
            )
            val (txt, col) = needText(EvalLogic.need(book, c.id))
            Text(txt, style = MaterialTheme.typography.labelSmall, color = col)
            EvalLogic.buffers(book, c.id).forEach { bu ->
                Text("${bu.group}: best ${bu.keep} of ${bu.size} · ${bu.left} buffer${if (bu.left == 1) "" else "s"} left", style = MaterialTheme.typography.labelSmall,
                    color = if (bu.left == 0 && bu.total > 0) Gold else Ice)
                if (bu.risky.isNotEmpty()) Text("Under 60%: ${bu.risky.joinToString { it.name }}", style = MaterialTheme.typography.labelSmall, color = Danger)
            }
        }
    }
}

// ==================================================================== one course

@Composable
private fun CourseEvalEditor(c: Course, book: EvalBook, today: Long, start: OpenCourse, onEdit: ((EvalBook) -> EvalBook) -> Unit, onDismiss: () -> Unit, onHandout: (HandoutFile) -> Unit) {
    val color = Color(c.argb)
    val evals = EvalLogic.evalsOf(book, c.id)
    val topics = EvalLogic.topicsOf(book, c.id)
    var tab by remember { mutableStateOf(start.tab) }
    var expanded by remember { mutableStateOf(start.focus) }
    EditorPage(c.displayName.uppercase(), color, valid = true, onDismiss = onDismiss, onSave = onDismiss) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CourseTab.entries.forEach { t ->
                val n = when (t) { CourseTab.COMPONENTS -> " ${evals.size}"; CourseTab.TOPICS -> " ${topics.size}"; else -> "" }
                Choice(t.label + n, tab == t, color) { tab = t }
            }
        }
        when (tab) {
            CourseTab.OVERVIEW -> Overview(c, book, today, color, onEdit) { t, focus -> tab = t; expanded = focus }
            CourseTab.COMPONENTS -> Components(c, book, today, color, expanded, { expanded = if (expanded == it) null else it }, onEdit, onHandout)
            CourseTab.TOPICS -> Topics(c, topics, evals, color, onEdit)
        }
    }
}

@Composable
private fun Overview(c: Course, book: EvalBook, today: Long, color: Color, onEdit: ((EvalBook) -> EvalBook) -> Unit, go: (CourseTab, Long?) -> Unit) {
    val s = EvalLogic.standing(book, c.id)
    val cm = book.course(c.id)
    val setup = EvalLogic.setup(book, c.id)
    if (!setup.done) SystemPanel(Modifier.fillMaxWidth(), title = "Set up", accent = Gold, animate = false) {
        Row(Modifier.clickable { go(CourseTab.COMPONENTS, null) }) { Step(1, "Add the components (quizzes, labs, mid-sem, compre).", setup.components) }
        Row(Modifier.clickable { go(CourseTab.COMPONENTS, null) }) { Step(2, "Give them dates.", setup.dates) }
        Row(Modifier.clickable { go(CourseTab.TOPICS, null) }) { Step(3, "Add syllabus topics.", setup.topics) }
    }
    SystemPanel(Modifier.fillMaxWidth(), accent = color, animate = false) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Big("BANKED", if (s.total > 0f) "${fmt(s.earned)}/${fmt(s.total)}" else "—", Ice)
            Big("SO FAR", s.pctSoFar?.let { "${it.toInt()}%" } ?: "—", color)
            Big("BEST POSSIBLE", if (s.total > 0f) "${(s.bestPossible / s.total * 100).toInt()}%" else "—", Muted)
        }
        MarksBar(s.earned, s.bestPossible, s.total, cm.target, color, height = 8)
        val (txt, col) = needText(EvalLogic.need(book, c.id))
        Text(txt, style = MaterialTheme.typography.labelLarge, color = col)
        s.pctSoFar?.let { p -> EvalLogic.grade(book, c.id, p)?.let { Text("On track for $it.", style = MaterialTheme.typography.labelSmall, color = Muted) } }
    }
    SystemPanel(Modifier.fillMaxWidth(), title = "Your target", accent = color, animate = false) {
        listOf(50, 55, 60, 65, 70, 75, 80, 85, 90, 95).chunked(5).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { p -> Choice("$p%", cm.target == p, color) { onEdit { EvalLogic.setCourse(it, cm.copy(target = p)) } } }
            }
        }
        Spacer(Modifier.height(8.dp))
        var cut by remember(c.id) { mutableStateOf(cm.cutoffs.entries.sortedByDescending { it.value }.joinToString(", ") { "${it.key} ${fmt(it.value)}" }) }
        SystemTextField(cut, { v ->
            cut = v
            val parsed = Regex("([A-Za-z][+-]?)\\s*[=:]?\\s*(\\d+(?:\\.\\d+)?)").findAll(v).associate { it.groupValues[1].uppercase() to it.groupValues[2].toFloat() }
            onEdit { EvalLogic.setCourse(it, cm.copy(cutoffs = parsed)) }
        }, "Grade cutoffs % (optional): A 85, A- 78, B 70")
        Text("With cutoffs, the System names the grade you're on track for.", style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 4.dp))
    }
    val buffers = EvalLogic.buffers(book, c.id)
    if (buffers.isNotEmpty()) SystemPanel(Modifier.fillMaxWidth(), title = "Buffers", accent = color, animate = false) {
        buffers.forEach { bu ->
            Text("${bu.group.uppercase()} · BEST ${bu.keep} OF ${bu.size}", style = MaterialTheme.typography.labelSmall, color = color)
            Row(Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(bu.total) { i -> Box(Modifier.width(18.dp).height(8.dp).background(if (i < bu.left) Success else Danger.copy(alpha = .5f))) }
                Text("  ${bu.left} of ${bu.total} left", style = MaterialTheme.typography.labelSmall, color = Ice)
            }
            if (bu.dropping.isNotEmpty()) Text("Not counting: ${bu.dropping.joinToString { it.name }}", style = MaterialTheme.typography.labelSmall, color = Muted)
            if (bu.risky.isNotEmpty()) Text("Under 60%: ${bu.risky.joinToString { it.name }}", style = MaterialTheme.typography.labelSmall, color = Danger)
        }
    }
    val next = EvalLogic.evalsOf(book, c.id).filter { it.day != null && it.day >= today && !it.graded }.sortedBy { it.day }.take(3)
    if (next.isNotEmpty()) SystemPanel(Modifier.fillMaxWidth(), title = "Coming up", accent = Gold, animate = false) {
        next.forEach { e -> UpcomingRow(e, c, EvalLogic.readiness(book, e), today) { go(CourseTab.COMPONENTS, e.id) } }
    }
}

@Composable
private fun RowScope.Big(label: String, value: String, color: Color) {
    Column(Modifier.weight(1f)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = Muted)
        Text(value, style = MaterialTheme.typography.titleMedium, color = color)
    }
}

@Composable
private fun Components(
    c: Course, book: EvalBook, today: Long, color: Color, expanded: Long?, onToggle: (Long) -> Unit, onEdit: ((EvalBook) -> EvalBook) -> Unit,
    onHandout: (HandoutFile) -> Unit = {},
) {
    val context = LocalContext.current
    val evals = EvalLogic.evalsOf(book, c.id)
    val topics = EvalLogic.topicsOf(book, c.id)
    var building by remember { mutableStateOf(false) }
    HandoutPickButton(if (evals.isEmpty()) "📄 Fill in from the handout" else "📄 Update dates from the handout", Gold, Modifier.fillMaxWidth(), onPicked = onHandout)
    if (evals.isEmpty()) SystemPanel(Modifier.fillMaxWidth(), title = "Start from a scheme", accent = Gold, animate = false) {
        Text("Pick the closest one, then tap each component to fix its marks and date to match your handout.", style = MaterialTheme.typography.labelSmall, color = Muted)
        CourseTemplate.entries.forEach { t ->
            Column(Modifier.fillMaxWidth().padding(top = 6.dp).border(1.dp, Gold.copy(alpha = .35f))
                .clickable { SoundFx.play(Sfx.GATE_OPEN); onEdit { EvalLogic.applyTemplate(it, c.id, t) } }.padding(10.dp)) {
                Text(t.label.uppercase(), style = MaterialTheme.typography.labelLarge, color = Gold)
                Text(t.blurb, style = MaterialTheme.typography.labelSmall, color = Ice)
            }
        }
        Text("…or build your own below.", style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 8.dp))
    }
    if (evals.isNotEmpty()) SystemPanel(Modifier.fillMaxWidth(), title = "Components", accent = color, animate = false) {
        Text("Tap one to enter marks, set its date or link topics.", style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(bottom = 4.dp))
        // Dated ones in date order, then the rest; best-of groups show their rule once.
        val sorted = evals.sortedWith(compareBy<Evaluative>({ it.day == null }, { it.day ?: 0 }, { it.id }))
        val shownGroups = HashSet<String>()
        sorted.forEach { e ->
            if (e.group.isNotBlank() && shownGroups.add(e.group)) GroupRule(c.id, e.group, evals.count { it.group == e.group }, book, color, onEdit)
            ComponentRow(e, topics, expanded == e.id, color, today, { onToggle(e.id) }, onEdit, context)
        }
    }
    if (building || evals.isEmpty()) ComponentBuilder(c.id, color, onEdit, onDone = { building = false })
    else SystemButton("+ Add components", { building = true }, Modifier.fillMaxWidth(), accent = color)
}

@Composable
private fun GroupRule(courseId: Long, group: String, size: Int, book: EvalBook, color: Color, onEdit: ((EvalBook) -> EvalBook) -> Unit) {
    val keep = book.groups.find { it.courseId == courseId && it.group == group }?.keep ?: size
    Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp).background(color.copy(alpha = .08f)).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("${group.uppercase()}: BEST", style = MaterialTheme.typography.labelSmall, color = color)
        Text(" − ", style = MaterialTheme.typography.titleMedium, color = Ice, modifier = Modifier.clickable { onEdit { EvalLogic.setKeep(it, courseId, group, (keep - 1).coerceAtLeast(1)) } }.padding(6.dp))
        Text("$keep", style = MaterialTheme.typography.labelLarge, color = Ice)
        Text(" + ", style = MaterialTheme.typography.titleMedium, color = Ice, modifier = Modifier.clickable { onEdit { EvalLogic.setKeep(it, courseId, group, (keep + 1).coerceAtMost(size)) } }.padding(6.dp))
        Text("OF $size · ${size - keep} BUFFER${if (size - keep == 1) "" else "S"}", style = MaterialTheme.typography.labelSmall, color = Muted)
    }
}

@Composable
private fun ComponentRow(
    e: Evaluative, topics: List<Topic>, open: Boolean, color: Color, today: Long,
    onToggle: () -> Unit, onEdit: ((EvalBook) -> EvalBook) -> Unit, context: android.content.Context,
) {
    fun set(ne: Evaluative) = onEdit { EvalLogic.upsertEval(it, ne) }
    Column(Modifier.fillMaxWidth().padding(vertical = 3.dp).border(1.dp, color.copy(alpha = if (open) .8f else .25f))) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(e.kind.short, style = MaterialTheme.typography.labelSmall, color = color, modifier = Modifier.width(36.dp))
            Column(Modifier.weight(1f)) {
                Text(e.name, style = MaterialTheme.typography.labelLarge, color = Ice, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    (e.day?.let { LocalDate.ofEpochDay(it).format(shortDate) + " · " + daysLeft(it, today) } ?: "no date") +
                        if (e.topicIds.isNotEmpty()) " · ${e.topicIds.size} topic${if (e.topicIds.size == 1) "" else "s"}" else "",
                    style = MaterialTheme.typography.labelSmall, color = if (e.day == null) Gold.copy(alpha = .8f) else Muted,
                )
            }
            Text(
                when { e.missed -> "MISSED"; e.score != null -> "${fmt(e.score)} / ${fmt(e.max)}"; else -> "— / ${fmt(e.max)}" },
                style = MaterialTheme.typography.labelLarge, color = when { e.missed -> Danger; e.score != null -> if (e.max > 0 && e.score / e.max < .6f) Gold else Success; else -> Muted },
            )
            Text(if (open) "  ▴" else "  ▾", color = Muted)
        }
        if (!open) return@Column
        Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            var score by remember(e.id) { mutableStateOf(e.score?.let(::fmt) ?: "") }
            var max by remember(e.id) { mutableStateOf(fmt(e.max)) }
            var name by remember(e.id) { mutableStateOf(e.name) }
            SectionLabel("Marks", color)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f)) { SystemTextField(score, { v -> score = v; set(e.copy(score = parseMarks(v), missed = false)) }, "You got", KeyboardType.Decimal) }
                Box(Modifier.weight(1f)) { SystemTextField(max, { v -> max = v; parseMarks(v)?.takeIf { it > 0f }?.let { set(e.copy(max = it)) } }, "Out of", KeyboardType.Decimal) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Choice(if (e.missed) "MISSED ✓" else "I MISSED IT", e.missed, Danger) { score = ""; set(e.copy(missed = !e.missed, score = null)) }
                Choice("NO MARKS YET", e.score == null && !e.missed, Muted) { score = ""; set(e.copy(score = null, missed = false)) }
            }
            SectionLabel("When", color)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                PickerField("DATE", e.day?.let { LocalDate.ofEpochDay(it).format(shortDate) } ?: "Set date", Modifier.weight(1f)) {
                    pickDate(context, e.day ?: today) { d -> set(e.copy(day = d)) }
                }
                if (e.day != null) Text("✕", color = Muted, modifier = Modifier.clickable { set(e.copy(day = null)) }.padding(10.dp))
            }
            if (topics.isNotEmpty()) {
                SectionLabel("Syllabus (tap to include)", color)
                topics.chunked(3).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { t ->
                            val on = t.id in e.topicIds
                            Choice(t.name.uppercase(), on, color) { set(e.copy(topicIds = if (on) e.topicIds - t.id else e.topicIds + t.id)) }
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            } else Text("Add topics in the TOPICS tab to link them here.", style = MaterialTheme.typography.labelSmall, color = Muted)
            SectionLabel("Details", color)
            SystemTextField(name, { v -> name = v.take(40); if (v.isNotBlank()) set(e.copy(name = v.take(40))) }, "Name")
            EvalKind.entries.chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { k -> Choice(k.short, e.kind == k, color) { set(e.copy(kind = k)) } }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            var confirm by remember(e.id) { mutableStateOf(false) }
            Text(if (confirm) "TAP AGAIN TO DELETE" else "DELETE THIS COMPONENT", style = MaterialTheme.typography.labelSmall, color = Danger,
                modifier = Modifier.clickable { if (confirm) onEdit { EvalLogic.deleteEval(it, e.id) } else confirm = true }.padding(vertical = 6.dp))
        }
    }
}

/** Adds one or many components at once: "10 × Lab out of 3, best 8". */
@Composable
private fun ComponentBuilder(courseId: Long, color: Color, onEdit: ((EvalBook) -> EvalBook) -> Unit, onDone: () -> Unit) {
    var kind by remember { mutableStateOf(EvalKind.QUIZ) }
    var name by remember { mutableStateOf("") }
    var count by remember { mutableIntStateOf(1) }
    var max by remember { mutableStateOf("") }
    var best by remember { mutableIntStateOf(0) }
    SystemPanel(Modifier.fillMaxWidth(), title = "Add components", accent = color, animate = false) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SectionLabel("What kind")
            EvalKind.entries.chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { k -> Choice(k.label.uppercase().take(10), kind == k, color) { kind = k } }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            SystemTextField(name, { name = it.take(30) }, "Name (default: ${kind.label})")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Stepper("HOW MANY", count, { count = it.coerceIn(1, 30); if (best >= count) best = 0 }, Modifier.weight(1f))
                Box(Modifier.weight(1f)) { SystemTextField(max, { max = it.take(6) }, "Marks each", KeyboardType.Decimal) }
            }
            if (count > 1) {
                Stepper("ONLY THE BEST … COUNT (0 = ALL)", best, { best = it.coerceIn(0, count - 1) }, Modifier.fillMaxWidth())
                if (best > 0) Text("${count - best} buffer${if (count - best == 1) "" else "s"}: your ${count - best} lowest won't count.",
                    style = MaterialTheme.typography.labelSmall, color = Muted)
            }
            val m = parseMarks(max)
            SystemButton(
                (if (count > 1) "Add $count × ${name.ifBlank { kind.label }}" else "Add ${name.ifBlank { kind.label }}") +
                    (m?.let { " · /${fmt(it)}" } ?: "") + (if (best in 1 until count) " · best $best" else ""),
                {
                    if (m != null && m > 0f) {
                        val n = name.ifBlank { kind.label }; val k = kind; val c = count; val b = best
                        onEdit { EvalLogic.addComponents(it, courseId, n, k, c, m, b) }
                        SoundFx.play(Sfx.GATE_OPEN); name = ""; count = 1; best = 0; max = ""; onDone()
                    }
                },
                Modifier.fillMaxWidth(), enabled = m != null && m > 0f, accent = color,
            )
        }
    }
}

@Composable
private fun Stepper(label: String, value: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = Muted)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(" − ", style = MaterialTheme.typography.titleMedium, color = Ice, modifier = Modifier.clickable { SoundFx.play(Sfx.CLICK, gain = .5f); onChange(value - 1) }.padding(8.dp))
            Text("$value", style = MaterialTheme.typography.titleMedium, color = Ice)
            Text(" + ", style = MaterialTheme.typography.titleMedium, color = Ice, modifier = Modifier.clickable { SoundFx.play(Sfx.CLICK, gain = .5f); onChange(value + 1) }.padding(8.dp))
        }
    }
}

@Composable
private fun Topics(c: Course, topics: List<Topic>, evals: List<Evaluative>, color: Color, onEdit: ((EvalBook) -> EvalBook) -> Unit) {
    SystemPanel(Modifier.fillMaxWidth(), title = "Add a topic", accent = color, animate = false) {
        var newTopic by remember { mutableStateOf("") }
        var diff by remember { mutableIntStateOf(2) }
        var link by remember { mutableStateOf(true) }
        SystemTextField(newTopic, { newTopic = it.take(40) }, "Topic (e.g. Heaps)")
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(1 to "EASY · 1 SESSION", 2 to "MEDIUM · 2", 3 to "HARD · 3").forEach { (d, l) -> Choice(l, diff == d, color) { diff = d } }
        }
        val nextExam = evals.filter { it.kind == EvalKind.MIDSEM || it.kind == EvalKind.COMPRE || it.kind == EvalKind.QUIZ }
            .filter { !it.graded }.minByOrNull { it.day ?: Long.MAX_VALUE }
        if (nextExam != null) Row(Modifier.padding(top = 6.dp)) { Choice(if (link) "✓ ADD TO ${nextExam.name.uppercase()}" else "ADD TO ${nextExam.name.uppercase()}", link, color) { link = !link } }
        SystemButton("+ Add topic", {
            if (newTopic.isNotBlank()) {
                val n = newTopic; val d = diff; val exam = nextExam?.takeIf { link }
                onEdit { b ->
                    val withTopic = EvalLogic.addTopic(b, c.id, n, d)
                    val id = withTopic.nextId - 1
                    if (exam == null) withTopic else EvalLogic.upsertEval(withTopic, exam.copy(topicIds = exam.topicIds + id))
                }
                newTopic = ""
            }
        }, Modifier.fillMaxWidth().padding(top = 6.dp), enabled = newTopic.isNotBlank(), accent = color)
    }
    if (topics.isEmpty()) Text("Topics drive the study plan: each gets sessions by difficulty, and shaky ones get an extra one.",
        style = MaterialTheme.typography.labelSmall, color = Muted)
    else SystemPanel(Modifier.fillMaxWidth(), title = "Syllabus", accent = color, animate = false) {
        Text("Tap a topic's name to rename it. Rate how you feel after studying: SHAKY topics get another session.", style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(bottom = 4.dp))
        topics.forEach { t -> TopicRow(t, evals.filter { t.id in it.topicIds }, color, onEdit) }
    }
}

@Composable
private fun TopicRow(t: Topic, usedIn: List<Evaluative>, color: Color, onEdit: ((EvalBook) -> EvalBook) -> Unit) {
    fun set(nt: Topic) = onEdit { EvalLogic.upsertTopic(it, nt) }
    var editing by remember(t.id) { mutableStateOf(false) }
    var draft by remember(t.id) { mutableStateOf(t.name) }
    Column(Modifier.fillMaxWidth().padding(vertical = 3.dp).border(1.dp, color.copy(alpha = .2f)).padding(8.dp)) {
        if (editing) Row(Modifier.padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { SystemTextField(draft, { draft = it.take(60) }, "Topic name") }
            Text("  SAVE", style = MaterialTheme.typography.labelLarge, color = if (draft.isNotBlank()) color else Muted,
                modifier = Modifier.clickable(enabled = draft.isNotBlank()) { SoundFx.play(Sfx.CLICK); set(t.copy(name = draft.trim())); editing = false }.padding(6.dp))
            Text("✕", color = Muted, modifier = Modifier.clickable { draft = t.name; editing = false }.padding(6.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).clickable { draft = t.name; editing = true }) {
                Text(t.name + "  ✎", style = MaterialTheme.typography.labelLarge, color = Ice, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(if (usedIn.isEmpty()) "Not in any component yet" else "In " + usedIn.joinToString { it.name },
                    style = MaterialTheme.typography.labelSmall, color = if (usedIn.isEmpty()) Gold.copy(alpha = .8f) else Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text("${t.done}/${t.needed}", style = MaterialTheme.typography.labelLarge, color = if (t.remaining == 0) Success else Muted)
            Text("  ✕", color = Muted, modifier = Modifier.clickable { onEdit { EvalLogic.deleteTopic(it, t.id) } }.padding(4.dp))
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(1 to "EASY", 2 to "MED", 3 to "HARD").forEach { (d, l) -> Choice(l, t.difficulty == d, color) { set(t.copy(difficulty = d)) } }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(1 to "SHAKY", 2 to "OKAY", 3 to "SOLID").forEach { (cf, l) ->
                Choice(l, t.confidence == cf, when (cf) { 1 -> Danger; 2 -> Gold; else -> Success }) { set(t.copy(confidence = if (t.confidence == cf) 0 else cf)) }
            }
        }
    }
}
