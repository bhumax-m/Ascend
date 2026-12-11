package com.example.producitivityapp.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.producitivityapp.fx.Sfx
import com.example.producitivityapp.fx.SoundFx
import com.example.producitivityapp.prefs.UserPrefs
import com.example.producitivityapp.schedule.ClassKind
import com.example.producitivityapp.schedule.Course
import com.example.producitivityapp.schedule.CourseSession
import com.example.producitivityapp.schedule.EventKinds
import com.example.producitivityapp.schedule.Occurrence
import com.example.producitivityapp.schedule.ScheduleEvent
import com.example.producitivityapp.schedule.ScheduleLogic
import com.example.producitivityapp.schedule.ScheduleRepo
import com.example.producitivityapp.ui.components.PalettePicker
import com.example.producitivityapp.ui.components.SystemButton
import com.example.producitivityapp.ui.components.SystemPanel
import com.example.producitivityapp.ui.theme.Danger
import com.example.producitivityapp.ui.theme.Glow
import com.example.producitivityapp.ui.theme.Ice
import com.example.producitivityapp.ui.theme.Muted
import com.example.producitivityapp.ui.theme.Success
import com.example.producitivityapp.ui.theme.Violet
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private fun daysText(days: Set<Int>, weekStart: Int) =
    ScheduleLogic.weekOrder(weekStart).filter { it in days }.joinToString(" ") { dayShort(it) }

/** "Mon Wed 10:00–10:50 · Fri 14:00–14:50" */
private fun sessionTimes(s: CourseSession, weekStart: Int) =
    s.timeGroups().joinToString(" · ") { (time, ds) -> "${daysText(ds, weekStart)} ${t(time.first)}–${t(time.second)}" }

/** The study timetable: today's classes, a courses-only week grid, and every course with its timings. */
@Composable
internal fun CoursesPane(
    courses: List<Course>,
    events: List<ScheduleEvent>,
    now: Long,
    today: Long,
    weekStart: Int,
    onOpenCourse: (Course) -> Unit,
    onOpen: (Occurrence) -> Unit,
    onAdd: () -> Unit,
    onPaste: () -> Unit = {},
) {
    if (courses.isEmpty()) {
        SystemPanel(Modifier.fillMaxWidth(), title = "Study Timetable", accent = Glow) {
            Text("Add each course once with all its lectures, tutorials and labs. They appear on your calendar automatically, colour-coded by course, with reminders.",
                style = MaterialTheme.typography.labelSmall, color = Muted)
            Spacer(Modifier.height(12.dp))
            SystemButton("+ Add your first course", onAdd, Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            SystemButton("📋 Paste a list of classes", onPaste, Modifier.fillMaxWidth(), accent = Violet)
        }
        return
    }
    val classEvents = events.filter { it.courseId != null }
    val todays = ScheduleLogic.occurrencesOn(classEvents, today)
    SystemPanel(Modifier.fillMaxWidth(), title = "Today's Classes", accent = Violet, animate = false) {
        if (todays.isEmpty()) Text("No classes today.", color = Muted)
        todays.forEach { o -> EventCard(o, now, EventKinds.resolve(o.event, emptyList())) { onOpen(o) } }
    }

    SystemPanel(Modifier.fillMaxWidth(), title = "This Week", animate = false) {
        WeekGrid(today, today, classEvents, weekStart, { EventKinds.resolve(it, emptyList()) }, onSelectDay = {}, onEvent = onOpen, onEmpty = null)
    }

    SystemPanel(Modifier.fillMaxWidth(), title = "Courses", animate = false) {
        courses.forEach { c -> CourseCard(c, now, weekStart) { SoundFx.play(Sfx.CLICK); onOpenCourse(c) } }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SystemButton("+ Add course", onAdd, Modifier.weight(1f))
            SystemButton("📋 Paste classes", onPaste, Modifier.weight(1f), accent = Violet)
        }
        Text("Tap a course to see or edit all its classes.", style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun CourseCard(c: Course, now: Long, weekStart: Int, onClick: () -> Unit) {
    val color = Color(c.argb)
    val next = ScheduleLogic.next(c.toEvents(), now)
    Row(
        Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min).padding(vertical = 5.dp)
            .background(color.copy(alpha = .07f)).clickable(onClick = onClick),
    ) {
        Box(Modifier.width(5.dp).fillMaxHeight().background(color))
        Column(Modifier.weight(1f).padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(c.displayName, style = MaterialTheme.typography.titleMedium, color = color)
                if (c.code.isNotBlank() && c.name.isNotBlank()) {
                    Spacer(Modifier.width(8.dp))
                    Text(c.name, style = MaterialTheme.typography.labelLarge, color = Ice, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                }
            }
            if (c.instructor.isNotBlank()) Text(c.instructor, style = MaterialTheme.typography.labelSmall, color = Muted)
            Spacer(Modifier.height(6.dp))
            if (c.sessions.isEmpty()) Text("No classes added yet.", style = MaterialTheme.typography.labelSmall, color = Muted)
            c.sessions.sortedWith(compareBy({ it.kind.ordinal }, { it.startMin })).forEach { s ->
                Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        s.kind.short, style = MaterialTheme.typography.labelSmall, color = color,
                        modifier = Modifier.width(46.dp).border(1.dp, color.copy(alpha = .5f)).padding(horizontal = 4.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        sessionTimes(s, weekStart) + if (s.room.isNotBlank()) " · ${s.room}" else "",
                        style = MaterialTheme.typography.labelSmall, color = Ice, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            next?.let { o ->
                val start = o.startMillis()
                Text(
                    if (start <= now) "● ${o.event.typeLabel?.uppercase()} NOW" else "NEXT: ${o.event.typeLabel} in ${untilText((start - now) / 60_000)}",
                    style = MaterialTheme.typography.labelSmall, color = if (start <= now) Success else Glow, modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}


// ------------------------------------------------------------------ course editor

@Composable
internal fun CourseEditor(
    target: CourseTarget,
    onDismiss: () -> Unit,
    onSave: (Course) -> Unit,
    onDelete: () -> Unit,
    onSkipClass: (Long, Long) -> Unit,
    onMakeDungeon: () -> Unit,
) {
    val context = LocalContext.current
    val c0 = target.course
    val weekStart by UserPrefs.weekStart.collectAsState()
    var code by remember { mutableStateOf(c0.code) }
    var name by remember { mutableStateOf(c0.name) }
    var instructor by remember { mutableStateOf(c0.instructor) }
    var color by remember { mutableLongStateOf(c0.argb) }
    var sessions by remember { mutableStateOf(c0.sessions) }
    var startDay by remember { mutableLongStateOf(c0.startDay) }
    var endDay by remember { mutableStateOf(c0.endDay) }
    var reminders by remember { mutableStateOf(c0.reminders) }
    var confirmDelete by remember { mutableStateOf(false) }
    val accent = Color(color)

    fun build() = c0.copy(
        code = code.trim(), name = name.trim(), instructor = instructor.trim(), argb = color, sessions = sessions.map { it.cleaned() },
        startDay = startDay, endDay = endDay?.takeIf { it >= startDay }, reminders = reminders.distinct().sortedByDescending { it.minutes },
    )
    val valid = (code.isNotBlank() || name.isNotBlank()) && sessions.all { it.valid }
    // Clashes for every class, against other events and this course's other classes.
    val draftEvents = build().toEvents()
    val others = remember(sessions) { ScheduleRepo.all.value.filter { it.courseId != c0.id } }

    EditorPage(if (target.isNew) "NEW COURSE" else "EDIT COURSE", accent, valid, onDismiss, onSave = { onSave(build()) }) {
        val day = target.day
        if (day != null && target.session in sessions.indices) {
            val s = sessions[target.session]
            val (st, en) = s.timeFor(LocalDate.ofEpochDay(day).dayOfWeek.value)
            Column(Modifier.fillMaxWidth().border(1.dp, accent.copy(alpha = .5f)).background(accent.copy(alpha = .08f)).padding(12.dp)) {
                Text("${s.kind.label.uppercase()} · ${LocalDate.ofEpochDay(day).format(DateTimeFormatter.ofPattern("EEEE d MMM"))}",
                    style = MaterialTheme.typography.labelLarge, color = accent)
                Text("${t(st)}–${t(en)}" + if (s.room.isNotBlank()) " · ${s.room}" else "", style = MaterialTheme.typography.labelSmall, color = Ice)
                Spacer(Modifier.height(8.dp))
                SystemButton("Skip this class on ${LocalDate.ofEpochDay(day).format(DateTimeFormatter.ofPattern("EEE d MMM"))}",
                    { onSkipClass(Course.sessionEventId(c0.id, target.session), day) }, Modifier.fillMaxWidth(), accent = Muted)
            }
        }

        SystemPanel(Modifier.fillMaxWidth(), accent = accent, animate = false) {
            SystemTextField(code, { code = it.take(16) }, "Course code (e.g. CS F211)")
            Spacer(Modifier.height(8.dp))
            SystemTextField(name, { name = it.take(48) }, "Course name")
            Spacer(Modifier.height(8.dp))
            SystemTextField(instructor, { instructor = it.take(40) }, "Instructor (optional)")
            Spacer(Modifier.height(14.dp))
            SectionLabel("Colour")
            PalettePicker(color, { color = it })
        }

        SystemPanel(Modifier.fillMaxWidth(), title = "Classes", accent = accent, animate = false) {
            if (sessions.isEmpty()) Text("Add the lectures, tutorials and labs for this course.", style = MaterialTheme.typography.labelSmall, color = Muted)
            sessions.forEachIndexed { i, s ->
                SessionCard(
                    s, accent, weekStart,
                    highlight = i == target.session,
                    clashes = draftEvents.filter { it.id != 0L && Course.sessionIndex(it.id) == i }
                        .flatMap { ScheduleLogic.clashes(it, others + draftEvents, LocalDate.now().toEpochDay()) },
                    onChange = { ns -> sessions = sessions.toMutableList().also { it[i] = ns } },
                    onRemove = { SoundFx.play(Sfx.PANEL_CLOSE); sessions = sessions.filterIndexed { j, _ -> j != i } },
                    onPickTime = { initial, set -> pickTime(context, initial, set) },
                    courseReminders = reminders,
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(ClassKind.LECTURE, ClassKind.TUTORIAL, ClassKind.LAB, ClassKind.OTHER).forEach { k ->
                    SystemButton("+ ${k.short}", {
                        val todayDow = LocalDate.now().dayOfWeek.value
                        val len = if (k == ClassKind.LAB) 120 else 50
                        sessions = sessions + CourseSession(k, setOf(todayDow), 9 * 60, 9 * 60 + len)
                    }, Modifier.weight(1f), accent = accent)
                }
            }
        }

        SystemPanel(Modifier.fillMaxWidth(), title = "Term", accent = accent, animate = false) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
                PickerField("STARTS", dayName(startDay), Modifier.weight(1f)) { pickDate(context, startDay) { startDay = it } }
                PickerField("ENDS", endDay?.let(::dayName) ?: "Never", Modifier.weight(1f)) { pickDate(context, endDay ?: startDay + 120) { endDay = it } }
            }
            if (endDay != null) {
                Text("✕ Clear end date", style = MaterialTheme.typography.labelSmall, color = Muted,
                    modifier = Modifier.clickable { SoundFx.play(Sfx.CLICK); endDay = null }.padding(top = 8.dp))
            }
        }

        SystemPanel(Modifier.fillMaxWidth(), title = "Reminders", accent = Success, animate = false) {
            Text("Applied to every class of this course, unless a class has its own (CUSTOMISE on the class).", style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(bottom = 6.dp))
            RemindersEditor(reminders) { reminders = it }
        }

        if (!target.isNew) {
            SystemButton("⚔ Turn into a study dungeon", onMakeDungeon, Modifier.fillMaxWidth(), accent = Violet)
            SystemButton(if (confirmDelete) "Tap again to delete course" else "Delete course",
                { if (confirmDelete) onDelete() else confirmDelete = true }, Modifier.fillMaxWidth(), accent = Danger)
        }
        SystemButton(if (target.isNew) "Create course" else "Save changes", { onSave(build()) }, Modifier.fillMaxWidth(), enabled = valid, accent = accent)
    }
}

@Composable
private fun SessionCard(
    s: CourseSession,
    accent: Color,
    weekStart: Int,
    highlight: Boolean,
    clashes: List<Occurrence>,
    onChange: (CourseSession) -> Unit,
    onRemove: () -> Unit,
    onPickTime: (Int, (Int) -> Unit) -> Unit,
    courseReminders: List<com.example.producitivityapp.schedule.Reminder>,
) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 5.dp)
            .border(if (highlight) 2.dp else 1.dp, accent.copy(alpha = if (highlight) .9f else .4f))
            .background(accent.copy(alpha = .05f)).padding(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(s.kind.label.uppercase(), style = MaterialTheme.typography.labelLarge, color = accent, modifier = Modifier.weight(1f))
            Text("✕", color = Muted, style = MaterialTheme.typography.titleMedium, modifier = Modifier.clickable(onClick = onRemove).padding(6.dp))
        }
        ClassKind.entries.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { k -> Choice(k.label.uppercase(), k == s.kind, accent) { onChange(s.copy(kind = k)) } }
            }
        }
        Spacer(Modifier.height(8.dp))
        // Tap a day to toggle it; long-press to give that day its own time.
        fun setDayTime(d: Int, time: Pair<Int, Int>?) =
            onChange(s.copy(days = s.days + d, dayTimes = if (time == null) s.dayTimes - d else s.dayTimes + (d to time)).cleaned())
        fun pickDayTime(d: Int) {
            val (st, en) = s.timeFor(d)
            onPickTime(st) { v ->
                val len = (en - st).coerceAtLeast(15)
                val time = v to (v + len).coerceAtMost(24 * 60)
                // Store even if it equals the default for now, so the row appears; cleaned() drops it on save.
                onChange(s.copy(days = s.days + d, dayTimes = s.dayTimes + (d to time)))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            ScheduleLogic.weekOrder(weekStart).forEach { d ->
                val on = d in s.days
                Chip(
                    dayShort(d).take(2) + if (s.hasOwnTime(d)) "•" else "", on, accent, Modifier.weight(1f),
                    onLongClick = { SoundFx.play(Sfx.SELECT, gain = .5f); pickDayTime(d) },
                ) {
                    SoundFx.play(Sfx.SELECT, gain = .5f)
                    onChange(if (on) s.copy(days = s.days - d).cleaned() else s.copy(days = s.days + d))
                }
            }
        }
        if (s.days.isEmpty()) Text("Pick at least one day.", style = MaterialTheme.typography.labelSmall, color = Danger)
        Spacer(Modifier.height(8.dp))
        val custom = s.days.filter { it in s.dayTimes }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PickerField(if (custom.isEmpty()) "START" else "START (OTHER DAYS)", t(s.startMin), Modifier.weight(1f)) {
                onPickTime(s.startMin) { v -> val len = s.endMin - s.startMin; onChange(s.copy(startMin = v, endMin = (v + len.coerceAtLeast(15)).coerceAtMost(24 * 60))) }
            }
            PickerField("END", t(s.endMin), Modifier.weight(1f)) {
                onPickTime(s.endMin) { v -> onChange(s.copy(endMin = if (v == 0) 24 * 60 else v)) }
            }
        }
        if (s.endMin <= s.startMin) Text("End time must be after the start.", style = MaterialTheme.typography.labelSmall, color = Danger)
        ScheduleLogic.weekOrder(weekStart).filter { it in custom }.forEach { d ->
            val (st, en) = s.timeFor(d)
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
                Text(dayShort(d).uppercase(), style = MaterialTheme.typography.labelLarge, color = accent, modifier = Modifier.width(40.dp).padding(bottom = 12.dp))
                PickerField("START", t(st), Modifier.weight(1f)) { pickDayTime(d) }
                PickerField("END", t(en), Modifier.weight(1f)) {
                    onPickTime(en) { v -> onChange(s.copy(dayTimes = s.dayTimes + (d to (st to if (v == 0) 24 * 60 else v)))) }
                }
                Text("✕", color = Muted, style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.clickable { SoundFx.play(Sfx.CLICK); setDayTime(d, null) }.padding(bottom = 10.dp, start = 2.dp, end = 2.dp))
            }
            if (en <= st) Text("${dayShort(d)}: end time must be after the start.", style = MaterialTheme.typography.labelSmall, color = Danger)
        }
        Text(
            if (custom.isEmpty()) "Long-press a day if it runs at a different time." else "• = own time. ✕ resets a day to the main time.",
            style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 6.dp),
        )
        Spacer(Modifier.height(8.dp))
        SystemTextField(s.room, { onChange(s.copy(room = it.take(24))) }, "Room (optional)")
        // Each class can have its own reminders / alarms (an earlier alarm for a morning lab, say).
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (s.reminders == null) "REMINDERS: SAME AS COURSE" else "REMINDERS: THIS ${s.kind.label.uppercase()} ONLY",
                style = MaterialTheme.typography.labelSmall, color = if (s.reminders == null) Muted else accent, modifier = Modifier.weight(1f),
            )
            Text(
                if (s.reminders == null) "CUSTOMISE" else "USE COURSE'S",
                style = MaterialTheme.typography.labelLarge, color = accent,
                modifier = Modifier.clickable {
                    SoundFx.play(Sfx.CLICK, gain = .6f)
                    onChange(s.copy(reminders = if (s.reminders == null) courseReminders else null))
                }.padding(horizontal = 6.dp, vertical = 6.dp),
            )
        }
        s.reminders?.let { own -> RemindersEditor(own) { onChange(s.copy(reminders = it)) } }
        if (clashes.isNotEmpty()) { Spacer(Modifier.height(8.dp)); ClashWarning(clashes) }
    }
}
