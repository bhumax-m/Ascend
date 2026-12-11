package com.example.producitivityapp.ui.screens

import android.Manifest
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.example.producitivityapp.data.PALETTE
import com.example.producitivityapp.data.Stat
import com.example.producitivityapp.fx.Sfx
import com.example.producitivityapp.fx.SoundFx
import com.example.producitivityapp.prefs.UserPrefs
import com.example.producitivityapp.schedule.Course
import com.example.producitivityapp.schedule.EventKind
import com.example.producitivityapp.schedule.EventKinds
import com.example.producitivityapp.schedule.Occurrence
import com.example.producitivityapp.schedule.REMINDER_OPTIONS
import com.example.producitivityapp.schedule.Reminder
import com.example.producitivityapp.schedule.Repeat
import com.example.producitivityapp.schedule.ScheduleEvent
import com.example.producitivityapp.schedule.ScheduleLogic
import com.example.producitivityapp.schedule.ScheduleRepo
import com.example.producitivityapp.schedule.reminderLabel
import com.example.producitivityapp.schedule.reminderShort
import com.example.producitivityapp.ui.components.PalettePicker
import com.example.producitivityapp.ui.components.SystemButton
import com.example.producitivityapp.ui.components.SystemDialog
import com.example.producitivityapp.ui.components.SystemPanel
import com.example.producitivityapp.ui.theme.Abyss
import com.example.producitivityapp.ui.theme.Danger
import com.example.producitivityapp.ui.theme.Glow
import com.example.producitivityapp.ui.theme.Gold
import com.example.producitivityapp.ui.theme.Ice
import com.example.producitivityapp.ui.theme.Muted
import com.example.producitivityapp.ui.theme.Success
import com.example.producitivityapp.ui.theme.Violet
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private enum class Section { CALENDAR, COURSES, EXAMS }
private enum class CalView { MONTH, WEEK }

private data class EditTarget(val event: ScheduleEvent, val isNew: Boolean, val day: Long)

/** Opening a course: from the list (no day) or from one of its classes on the calendar. */
internal data class CourseTarget(val course: Course, val isNew: Boolean, val session: Int = -1, val day: Long? = null)

internal fun EventKind.color() = Color(argb)

private val dayFmt = DateTimeFormatter.ofPattern("EEE, d MMM yyyy")
internal fun dayName(day: Long): String = LocalDate.ofEpochDay(day).format(dayFmt)
internal fun t(min: Int) = ScheduleRepo.timeText(min)
internal fun dayShort(iso: Int): String = java.time.DayOfWeek.of(iso).getDisplayName(TextStyle.SHORT, Locale.getDefault())

private fun repeatText(e: ScheduleEvent): String = when (e.repeat) {
    Repeat.ONCE -> ""
    Repeat.WEEKLY -> "Weekly · " + e.days.ifEmpty { setOf(LocalDate.ofEpochDay(e.date).dayOfWeek.value) }.sorted().joinToString(" ") { dayShort(it) }
    else -> e.repeat.label
}

internal fun untilText(min: Long) = when {
    min < 1 -> "now"
    min < 60 -> "${min}m"
    min < 1440 -> "${min / 60}h ${min % 60}m"
    else -> "${min / 1440}d ${(min % 1440) / 60}h"
}

internal fun pickDate(context: Context, initial: Long, onPicked: (Long) -> Unit) {
    val d = LocalDate.ofEpochDay(initial)
    DatePickerDialog(context, { _, y, m, dd -> onPicked(LocalDate.of(y, m + 1, dd).toEpochDay()) }, d.year, d.monthValue - 1, d.dayOfMonth).show()
}

internal fun pickTime(context: Context, initial: Int, onPicked: (Int) -> Unit) {
    TimePickerDialog(context, { _, h, m -> onPicked(h * 60 + m) }, initial / 60 % 24, initial % 60, !com.example.producitivityapp.prefs.UserPrefs.clock12h.value).show()
}

@Composable
fun ScheduleScreen(
    onMakeDungeon: (String, Stat) -> Unit,
    modifier: Modifier = Modifier,
    studyPlan: (com.example.producitivityapp.evals.EvalBook) -> com.example.producitivityapp.evals.StudyPlan = { com.example.producitivityapp.evals.StudyPlan(emptyList(), 0, emptyList()) },
    onEditEvals: ((com.example.producitivityapp.evals.EvalBook) -> com.example.producitivityapp.evals.EvalBook) -> Unit = { com.example.producitivityapp.evals.EvalRepo.update(it) },
) {
    val evalBook by com.example.producitivityapp.evals.EvalRepo.book.collectAsState()
    val events by ScheduleRepo.all.collectAsState()
    val kinds by ScheduleRepo.kinds.collectAsState()
    val courses by ScheduleRepo.courses.collectAsState()
    val weekStart by UserPrefs.weekStart.collectAsState()
    val now by produceState(System.currentTimeMillis()) {
        while (true) { value = System.currentTimeMillis(); delay(20_000) }
    }
    val today = remember(now / 60_000) { LocalDate.now().toEpochDay() }
    var section by rememberSaveable { mutableStateOf(Section.CALENDAR) }
    var view by rememberSaveable { mutableStateOf(CalView.MONTH) }
    var selected by rememberSaveable { mutableLongStateOf(today) }
    var editing by remember { mutableStateOf<EditTarget?>(null) }
    var editingCourse by remember { mutableStateOf<CourseTarget?>(null) }
    var pasting by remember { mutableStateOf(false) }
    val kindOf: (ScheduleEvent) -> EventKind = { EventKinds.resolve(it, kinds) }

    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    fun ensureNotif() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    fun newEvent(day: Long, startMin: Int? = null) {
        val start = startMin ?: if (day == today) ((LocalTime.now().hour + 1) * 60).coerceAtMost(23 * 60) else 9 * 60
        editing = EditTarget(
            ScheduleEvent(id = ScheduleRepo.newId(), title = "", date = day, startMin = start, endMin = (start + 60).coerceAtMost(24 * 60)),
            isNew = true, day = day,
        )
    }
    fun open(o: Occurrence) {
        SoundFx.play(Sfx.CLICK)
        val cid = o.event.courseId
        if (cid != null) {
            courses.find { it.id == cid }?.let { editingCourse = CourseTarget(it, false, Course.sessionIndex(o.event.id), o.day) }
        } else {
            editing = EditTarget(events.find { it.id == o.event.id } ?: o.event, false, o.day)
        }
    }
    fun newCourse() {
        editingCourse = CourseTarget(
            Course(id = ScheduleRepo.newCourseId(), code = "", name = "", argb = PALETTE[courses.size % PALETTE.size], startDay = today),
            isNew = true,
        )
    }

    Column(
        modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Calendar | Courses
        com.example.producitivityapp.ui.components.Segmented(
            listOf("Calendar", "Courses" + if (courses.isNotEmpty()) " ${courses.size}" else "", "Exams"),
            section.ordinal, { section = Section.entries[it] },
        )

        if (section == Section.EXAMS) {
            val plan = remember(evalBook, courses, events, today) { studyPlan(evalBook) }
            ExamsPane(courses, evalBook, plan, today, onEditEvals)
        } else if (section == Section.COURSES) {
            CoursesPane(courses, events, now, today, weekStart, onOpenCourse = { editingCourse = CourseTarget(it, false) }, onOpen = ::open, onAdd = ::newCourse, onPaste = { SoundFx.play(Sfx.CLICK); pasting = true })
        } else {
            UpNext(events, now, kindOf, ::open)

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CalView.entries.forEach { v ->
                    Chip(v.name, v == view, Glow) { if (v != view) { SoundFx.play(Sfx.WHOOSH); view = v } }
                }
                Spacer(Modifier.weight(1f))
                Chip("TODAY", selected == today, Violet) { SoundFx.play(Sfx.CLICK); selected = today }
            }
            val sel = LocalDate.ofEpochDay(selected)
            val title = when (view) {
                CalView.MONTH -> sel.format(DateTimeFormatter.ofPattern("MMMM yyyy")).uppercase()
                CalView.WEEK -> {
                    val start = LocalDate.ofEpochDay(ScheduleLogic.weekStartOf(selected, weekStart))
                    val end = start.plusDays(6)
                    "${start.format(DateTimeFormatter.ofPattern("d MMM"))} – ${end.format(DateTimeFormatter.ofPattern("d MMM yyyy"))}".uppercase()
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                NavArrow("◂") { selected = if (view == CalView.MONTH) sel.minusMonths(1).toEpochDay() else selected - 7 }
                Text(title, style = MaterialTheme.typography.titleMedium, color = Ice, modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
                NavArrow("▸") { selected = if (view == CalView.MONTH) sel.plusMonths(1).toEpochDay() else selected + 7 }
            }

            when (view) {
                CalView.MONTH -> SystemPanel(Modifier.fillMaxWidth(), animate = false) {
                    MonthGrid(selected, today, events, weekStart, kindOf) { SoundFx.play(Sfx.CLICK); selected = it }
                }
                CalView.WEEK -> SystemPanel(Modifier.fillMaxWidth(), animate = false) {
                    WeekGrid(
                        selected, today, events, weekStart, kindOf,
                        onSelectDay = { SoundFx.play(Sfx.CLICK); selected = it },
                        onEvent = ::open,
                        onEmpty = { day, min -> selected = day; newEvent(day, min) },
                    )
                    Text("Tap an empty slot to add an event there.", style = MaterialTheme.typography.labelSmall, color = Muted,
                        modifier = Modifier.padding(top = 8.dp))
                }
            }

            val dayOcc = ScheduleLogic.occurrencesOn(events, selected)
            SystemPanel(
                Modifier.fillMaxWidth(),
                title = if (selected == today) "Today" else LocalDate.ofEpochDay(selected).format(DateTimeFormatter.ofPattern("EEE d MMM")),
                accent = Violet,
                animate = false,
            ) {
                if (dayOcc.isEmpty()) Text("Nothing scheduled. A good day to raid.", color = Muted)
                dayOcc.forEach { o -> EventCard(o, now, kindOf(o.event)) { open(o) } }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SystemButton("+ Event", { newEvent(selected) }, Modifier.weight(1f), accent = Violet)
                    SystemButton("+ Course", ::newCourse, Modifier.weight(1f), accent = Glow)
                }
            }
        }
    }

    editing?.let { target ->
        EventEditor(
            target, kinds,
            onDismiss = { editing = null },
            onSave = { e ->
                ScheduleRepo.upsert(e)
                SoundFx.play(if (target.isNew) Sfx.GATE_OPEN else Sfx.STAT_UP)
                if (e.reminders.isNotEmpty()) ensureNotif()
                selected = if (e.occursOn(selected)) selected else e.date
                editing = null
            },
            onDeleteAll = { SoundFx.play(Sfx.SEAL); ScheduleRepo.delete(target.event.id); editing = null },
            onSkipDay = { SoundFx.play(Sfx.SEAL); ScheduleRepo.skip(target.event.id, target.day); editing = null },
            onMakeDungeon = { onMakeDungeon(target.event.title, kindOf(target.event).stat); editing = null },
        )
    }
    if (pasting) PasteClassesPage(courses, today, ScheduleRepo::newCourseId, onSave = { cs ->
        cs.forEach(ScheduleRepo::upsertCourse)
        if (cs.isNotEmpty()) ensureNotif()
    }, onDismiss = { pasting = false })
    editingCourse?.let { target ->
        CourseEditor(
            target,
            onDismiss = { editingCourse = null },
            onSave = { c ->
                ScheduleRepo.upsertCourse(c)
                SoundFx.play(if (target.isNew) Sfx.GATE_OPEN else Sfx.STAT_UP)
                if (c.reminders.isNotEmpty() || c.sessions.any { !it.reminders.isNullOrEmpty() }) ensureNotif()
                editingCourse = null
            },
            onDelete = {
                SoundFx.play(Sfx.SEAL); ScheduleRepo.deleteCourse(target.course.id)
                onEditEvals { com.example.producitivityapp.evals.EvalLogic.removeCourse(it, target.course.id) }
                editingCourse = null
            },
            onSkipClass = { id, day -> SoundFx.play(Sfx.SEAL); ScheduleRepo.skip(id, day); editingCourse = null },
            onMakeDungeon = { onMakeDungeon("Study ${target.course.displayName}", Stat.INT); editingCourse = null },
        )
    }
}

// ------------------------------------------------------------------ small parts

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Chip(text: String, on: Boolean, accent: Color, modifier: Modifier = Modifier, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
    Box(
        modifier
            .border(1.dp, if (on) accent else accent.copy(alpha = .25f))
            .background(if (on) accent.copy(alpha = .15f) else Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelSmall, color = if (on) Ice else Muted, maxLines = 1)
    }
}

@Composable
private fun NavArrow(glyph: String, onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp).border(1.dp, Glow.copy(alpha = .4f)).clickable { SoundFx.play(Sfx.WHOOSH); onClick() },
        contentAlignment = Alignment.Center,
    ) { Text(glyph, style = MaterialTheme.typography.titleMedium, color = Glow) }
}

@Composable
private fun UpNext(events: List<ScheduleEvent>, now: Long, kindOf: (ScheduleEvent) -> EventKind, onOpen: (Occurrence) -> Unit) {
    val next = ScheduleLogic.next(events, now)
    SystemPanel(Modifier.fillMaxWidth(), title = "Up Next", accent = next?.let { kindOf(it.event).color() } ?: Glow) {
        if (next == null) {
            Text("No upcoming events. Add your timetable below.", color = Muted)
            return@SystemPanel
        }
        val e = next.event
        val start = next.startMillis()
        val ongoing = start <= now
        Row(Modifier.fillMaxWidth().clickable { onOpen(next) }, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(e.title, style = MaterialTheme.typography.titleMedium, color = Ice)
                Text(
                    (if (next.day == LocalDate.now().toEpochDay()) "Today" else dayName(next.day)) + " · ${t(e.startMin)}–${t(e.endMin)}" +
                        if (e.location.isNotBlank()) " · ${e.location}" else "",
                    style = MaterialTheme.typography.labelSmall, color = Muted,
                )
                TypeTag(kindOf(e))
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(if (ongoing) "NOW" else "IN", style = MaterialTheme.typography.labelSmall, color = if (ongoing) Success else Muted)
                Text(
                    if (ongoing) "ends ${untilText((next.endMillis() - now) / 60_000)}" else untilText((start - now) / 60_000),
                    style = MaterialTheme.typography.titleMedium, color = if (ongoing) Success else Glow,
                )
            }
        }
    }
}

@Composable
internal fun TypeTag(kind: EventKind) {
    val c = kind.color()
    Text(
        kind.label.uppercase(),
        style = MaterialTheme.typography.labelSmall, color = c,
        modifier = Modifier.padding(top = 4.dp).border(1.dp, c.copy(alpha = .5f)).padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

@Composable
internal fun EventCard(o: Occurrence, now: Long, kind: EventKind, onClick: () -> Unit) {
    val e = o.event
    val c = kind.color()
    val past = o.endMillis() < now
    val ongoing = o.startMillis() <= now && !past
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp)
            .background(c.copy(alpha = if (ongoing) .16f else .07f))
            .clickable(onClick = onClick),
    ) {
        Box(Modifier.width(4.dp).height(64.dp).background(c))
        Column(Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${t(e.startMin)} – ${t(e.endMin)}", style = MaterialTheme.typography.labelLarge, color = if (past) Muted else c)
                if (ongoing) {
                    Spacer(Modifier.width(8.dp))
                    Text("NOW", style = MaterialTheme.typography.labelSmall, color = Success,
                        modifier = Modifier.border(1.dp, Success).padding(horizontal = 4.dp))
                }
                Spacer(Modifier.weight(1f))
                if (e.reminders.isNotEmpty()) {
                    val alarms = e.reminders.count { it.alarm }
                    val notes = e.reminders.size - alarms
                    Text(
                        listOfNotNull(if (alarms > 0) "⏰$alarms" else null, if (notes > 0) "🔔$notes" else null).joinToString(" "),
                        style = MaterialTheme.typography.labelSmall, color = if (alarms > 0) Danger else Muted,
                    )
                }
            }
            Text(e.title, style = MaterialTheme.typography.bodyLarge, color = if (past) Muted else Ice, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(
                    if (e.courseId != null) e.notes.ifBlank { null } else kind.label,
                    e.location.ifBlank { null },
                    repeatText(e).ifBlank { null }?.takeIf { e.courseId == null }?.let { "↻ $it" },
                ).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// ------------------------------------------------------------------ month

@Composable
private fun MonthGrid(selected: Long, today: Long, events: List<ScheduleEvent>, weekStart: Int, kindOf: (ScheduleEvent) -> EventKind, onSelect: (Long) -> Unit) {
    val sel = LocalDate.ofEpochDay(selected)
    val first = sel.withDayOfMonth(1)
    val gridStart = ScheduleLogic.weekStartOf(first.toEpochDay(), weekStart)
    Row(Modifier.fillMaxWidth()) {
        ScheduleLogic.weekOrder(weekStart).forEach { d ->
            Text(
                java.time.DayOfWeek.of(d).getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                style = MaterialTheme.typography.labelSmall, color = if (d >= 6) Violet else Muted,
                modifier = Modifier.weight(1f), textAlign = TextAlign.Center,
            )
        }
    }
    Spacer(Modifier.height(6.dp))
    for (week in 0 until 6) {
        Row(Modifier.fillMaxWidth()) {
            for (d in 0 until 7) {
                val day = gridStart + week * 7 + d
                val date = LocalDate.ofEpochDay(day)
                val inMonth = date.month == sel.month
                val occ = ScheduleLogic.occurrencesOn(events, day)
                val isSel = day == selected
                val isToday = day == today
                Column(
                    Modifier
                        .weight(1f)
                        .height(50.dp)
                        .padding(2.dp)
                        .border(1.dp, if (isToday) Glow else if (isSel) Glow.copy(alpha = .5f) else Color.Transparent)
                        .background(if (isSel) Glow.copy(alpha = .2f) else Color.Transparent)
                        .clickable { onSelect(day) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        "${date.dayOfMonth}",
                        style = MaterialTheme.typography.labelLarge,
                        color = when {
                            isToday -> Glow
                            !inMonth -> Muted.copy(alpha = .35f)
                            else -> Ice
                        },
                    )
                    Spacer(Modifier.height(3.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                        occ.map { kindOf(it.event).argb }.distinct().take(3).forEach {
                            Box(Modifier.size(5.dp).background(Color(it).copy(alpha = if (inMonth) 1f else .4f), CircleShape))
                        }
                        if (occ.size > 3) Text("+", style = MaterialTheme.typography.labelSmall, color = Muted)
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ week (timetable)

@Composable
internal fun WeekGrid(
    selected: Long,
    today: Long,
    events: List<ScheduleEvent>,
    weekStart: Int,
    kindOf: (ScheduleEvent) -> EventKind,
    onSelectDay: (Long) -> Unit,
    onEvent: (Occurrence) -> Unit,
    onEmpty: ((Long, Int) -> Unit)?,
) {
    val first = ScheduleLogic.weekStartOf(selected, weekStart)
    val days = (0 until 7).map { first + it }
    val occByDay = days.associateWith { ScheduleLogic.occurrencesOn(events, it) }
    val all = occByDay.values.flatten()
    val startHour = minOf(7, all.minOfOrNull { it.event.startMin / 60 } ?: 7)
    val endHour = maxOf(22, all.maxOfOrNull { (it.event.endMin + 59) / 60 } ?: 22).coerceAtMost(24)
    val hourH = 44.dp
    val gutter = 38.dp

    Row(Modifier.fillMaxWidth()) {
        Spacer(Modifier.width(gutter))
        days.forEach { day ->
            val d = LocalDate.ofEpochDay(day)
            val isSel = day == selected
            Column(
                Modifier
                    .weight(1f)
                    .border(1.dp, if (day == today) Glow else Color.Transparent)
                    .background(if (isSel) Glow.copy(alpha = .2f) else Color.Transparent)
                    .clickable { onSelectDay(day) }
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(d.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()), style = MaterialTheme.typography.labelSmall, color = Muted)
                Text("${d.dayOfMonth}", style = MaterialTheme.typography.labelLarge, color = if (day == today) Glow else Ice)
            }
        }
    }
    Spacer(Modifier.height(4.dp))

    Box(Modifier.fillMaxWidth().height(hourH * (endHour - startHour))) {
        Canvas(Modifier.fillMaxSize()) {
            val hp = hourH.toPx()
            val g = gutter.toPx()
            for (h in 0..(endHour - startHour)) drawLine(Glow.copy(alpha = .12f), Offset(g, h * hp), Offset(size.width, h * hp))
            val colW = (size.width - g) / 7
            for (i in 0..7) drawLine(Glow.copy(alpha = .08f), Offset(g + i * colW, 0f), Offset(g + i * colW, size.height))
        }
        Column(Modifier.width(gutter)) {
            for (h in startHour until endHour) {
                Box(Modifier.height(hourH)) {
                    Text(com.example.producitivityapp.prefs.UserPrefs.clock(h * 60).let { c -> if (" " in c) c.substringBefore(":") + c.takeLast(2).lowercase() else c.substringBefore(":") }, style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 2.dp))
                }
            }
        }
        Row(Modifier.fillMaxSize().padding(start = gutter)) {
            days.forEach { day ->
                BoxWithConstraints(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .then(
                            if (onEmpty == null) Modifier else Modifier.pointerInput(day, startHour) {
                                detectTapGestures { pos ->
                                    val minute = startHour * 60 + (pos.y / hourH.toPx() * 60).toInt()
                                    SoundFx.play(Sfx.CLICK)
                                    onEmpty(day, (minute / 30) * 30)
                                }
                            }
                        ),
                ) {
                    val colW = maxWidth
                    val occ = occByDay[day].orEmpty()
                    val lanes = ScheduleLogic.lanes(occ)
                    occ.forEach { o ->
                        val (lane, count) = lanes[o] ?: (0 to 1)
                        val laneW = colW / count.coerceAtLeast(1)
                        val top = hourH * ((o.event.startMin - startHour * 60) / 60f)
                        val h = (hourH * (o.event.duration / 60f)).coerceAtLeast(18.dp)
                        val c = kindOf(o.event).color()
                        Box(
                            Modifier
                                .offset(x = laneW * lane, y = top)
                                .width(laneW)
                                .height(h)
                                .padding(1.dp)
                                .background(c.copy(alpha = .3f))
                                .border(1.dp, c.copy(alpha = .8f))
                                .clickable { onEvent(o) }
                                .padding(2.dp),
                        ) {
                            Text(
                                o.event.title,
                                style = MaterialTheme.typography.labelSmall, color = Ice,
                                maxLines = if (h > 40.dp) 3 else 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (day == today) {
                        val mins = LocalTime.now().let { it.hour * 60 + it.minute }
                        if (mins in startHour * 60..endHour * 60) {
                            val y = hourH * ((mins - startHour * 60) / 60f)
                            Box(Modifier.offset(y = y).fillMaxWidth().height(2.dp).background(Danger))
                            Box(Modifier.offset(x = (-3).dp, y = y - 3.dp).size(8.dp).background(Danger, CircleShape))
                        }
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ editor parts

@Composable
internal fun PickerField(label: String, value: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = Muted)
        Box(
            Modifier.fillMaxWidth().padding(top = 4.dp).border(1.dp, Glow.copy(alpha = .5f))
                .clickable { SoundFx.play(Sfx.CLICK); onClick() }.padding(horizontal = 10.dp, vertical = 10.dp),
        ) { Text(value, style = MaterialTheme.typography.bodyLarge, color = Ice) }
    }
}

@Composable
internal fun RowScope.Choice(text: String, on: Boolean, accent: Color, onClick: () -> Unit) {
    Chip(text, on, accent, Modifier.weight(1f)) { SoundFx.play(Sfx.SELECT, gain = .5f); onClick() }
}

@Composable
internal fun SectionLabel(text: String, accent: Color = Muted) {
    Text(text.uppercase(), style = MaterialTheme.typography.labelSmall, color = accent, modifier = Modifier.padding(bottom = 6.dp))
}

/** Full-screen page with a cancel · title · save bar, used by the event and course editors. */
@Composable
internal fun EditorPage(
    title: String,
    accent: Color,
    valid: Boolean,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    content: @Composable () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        LaunchedEffect(Unit) { SoundFx.play(Sfx.SYSTEM_OPEN) }
        Column(Modifier.fillMaxSize().background(Abyss).statusBarsPadding().navigationBarsPadding().imePadding()) {
            Row(
                Modifier.fillMaxWidth().background(accent.copy(alpha = .1f)).padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("✕", style = MaterialTheme.typography.titleMedium, color = Muted,
                    modifier = Modifier.clickable { SoundFx.play(Sfx.PANEL_CLOSE); onDismiss() }.padding(12.dp))
                Text(title, style = MaterialTheme.typography.titleMedium, color = accent, modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
                Text(
                    "SAVE", style = MaterialTheme.typography.labelLarge, color = if (valid) accent else Muted.copy(alpha = .4f),
                    modifier = Modifier.border(1.dp, if (valid) accent else Muted.copy(alpha = .3f))
                        .clickable(enabled = valid) { onSave() }.padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
            Box(Modifier.fillMaxWidth().height(2.dp).background(accent))
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                content()
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

/** A soft warning listing events that overlap; never blocks saving. */
@Composable
internal fun ClashWarning(clashes: List<Occurrence>) {
    if (clashes.isEmpty()) return
    Column(Modifier.fillMaxWidth().background(Gold.copy(alpha = .08f)).border(1.dp, Gold.copy(alpha = .5f)).padding(10.dp)) {
        Text("⚠ CLASHES WITH", style = MaterialTheme.typography.labelSmall, color = Gold)
        clashes.take(4).forEach { o ->
            Text(
                "${o.event.title} · ${LocalDate.ofEpochDay(o.day).format(DateTimeFormatter.ofPattern("EEE d MMM"))} ${t(o.event.startMin)}–${t(o.event.endMin)}",
                style = MaterialTheme.typography.labelSmall, color = Ice, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (clashes.size > 4) Text("+${clashes.size - 4} more", style = MaterialTheme.typography.labelSmall, color = Muted)
        Text("You can still save. This is only a heads-up.", style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 2.dp))
    }
}

/** Reminder list with + Notification / + Alarm buttons, shared by events and courses. */
@Composable
internal fun RemindersEditor(reminders: List<Reminder>, onChange: (List<Reminder>) -> Unit) {
    var editingReminder by remember { mutableIntStateOf(-1) }
    if (reminders.isEmpty()) Text("No reminders.", style = MaterialTheme.typography.labelSmall, color = Muted)
    reminders.forEachIndexed { i, r ->
        ReminderRow(
            r,
            expanded = editingReminder == i,
            onToggleExpand = { editingReminder = if (editingReminder == i) -1 else i },
            onChange = { nr -> onChange(reminders.toMutableList().also { it[i] = nr }) },
            onRemove = { SoundFx.play(Sfx.PANEL_CLOSE); onChange(reminders.filterIndexed { j, _ -> j != i }); editingReminder = -1 },
        )
    }
    if (reminders.size < 8) {
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SystemButton("+ Notification", {
                val m = REMINDER_OPTIONS.firstOrNull { o -> reminders.none { it.minutes == o && !it.alarm } } ?: 10
                onChange(reminders + Reminder(m, alarm = false)); editingReminder = reminders.size
            }, Modifier.weight(1f), accent = Success)
            SystemButton("+ Alarm", {
                val m = listOf(0, 5, 10, 15, 30, 60).firstOrNull { o -> reminders.none { it.minutes == o && it.alarm } } ?: 0
                onChange(reminders + Reminder(m, alarm = true)); editingReminder = reminders.size
            }, Modifier.weight(1f), accent = Danger)
        }
    }
    Text(
        "Notifications pop up quietly. Alarms ring loudly at full alarm volume, over the lock screen, until you dismiss or snooze them.",
        style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 8.dp),
    )
}

// ------------------------------------------------------------------ event editor

@Composable
private fun EventEditor(
    target: EditTarget,
    kinds: List<EventKind>,
    onDismiss: () -> Unit,
    onSave: (ScheduleEvent) -> Unit,
    onDeleteAll: () -> Unit,
    onSkipDay: () -> Unit,
    onMakeDungeon: () -> Unit,
) {
    val context = LocalContext.current
    val e0 = target.event
    var title by remember { mutableStateOf(e0.title) }
    var type by remember { mutableStateOf(e0.type) }
    var date by remember { mutableLongStateOf(e0.date) }
    var start by remember { mutableIntStateOf(e0.startMin) }
    var end by remember { mutableIntStateOf(e0.endMin) }
    var repeat by remember { mutableStateOf(e0.repeat) }
    var days by remember { mutableStateOf(e0.days.ifEmpty { setOf(LocalDate.ofEpochDay(e0.date).dayOfWeek.value) }) }
    var until by remember { mutableStateOf(e0.until) }
    var reminders by remember { mutableStateOf(e0.reminders) }
    var location by remember { mutableStateOf(e0.location) }
    var notes by remember { mutableStateOf(e0.notes) }
    var confirmDelete by remember { mutableStateOf(false) }
    var addingKind by remember { mutableStateOf(false) }
    var deletingKind by remember { mutableStateOf<EventKind?>(null) }
    val kind = kinds.firstOrNull { it.id == type } ?: EventKinds.OTHER
    val accent = kind.color()
    val weekStart by UserPrefs.weekStart.collectAsState()

    fun build() = e0.copy(
        title = title.trim(), type = type, date = date, startMin = start, endMin = end, repeat = repeat,
        days = if (repeat == Repeat.WEEKLY) days else emptySet(),
        until = if (repeat == Repeat.ONCE) null else until?.takeIf { it >= date },
        reminders = reminders.distinct().sortedByDescending { it.minutes },
        location = location.trim(), notes = notes.trim(),
    )
    val valid = title.isNotBlank() && end > start && (repeat != Repeat.WEEKLY || days.isNotEmpty())
    val clashes = remember(date, start, end, repeat, days, until) {
        ScheduleLogic.clashes(build(), ScheduleRepo.all.value, maxOf(date, LocalDate.now().toEpochDay()))
    }

    EditorPage(if (target.isNew) "NEW EVENT" else "EDIT EVENT", accent, valid, onDismiss, onSave = { onSave(build()) }) {
        SystemPanel(Modifier.fillMaxWidth(), accent = accent, animate = false) {
            SystemTextField(title, { title = it.take(50) }, "Event name")
            Spacer(Modifier.height(14.dp))
            SectionLabel("Type · long-press a type to delete it")
            (kinds.map<EventKind, EventKind?> { it } + null).chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { k ->
                        if (k == null) {
                            Chip("+ NEW TYPE", false, Glow, Modifier.weight(1f)) { SoundFx.play(Sfx.CLICK); addingKind = true }
                        } else {
                            KindChip(k, k.id == type, Modifier.weight(1f),
                                onLongClick = { if (k.id != EventKinds.OTHER.id) { SoundFx.play(Sfx.DENY); deletingKind = k } },
                            ) { SoundFx.play(Sfx.SELECT, gain = .5f); type = k.id }
                        }
                    }
                    kotlin.repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }

        SystemPanel(Modifier.fillMaxWidth(), title = "When", accent = accent, animate = false) {
            PickerField(if (repeat == Repeat.ONCE) "DATE" else "STARTS ON", dayName(date)) { pickDate(context, date) { date = it } }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PickerField("START", t(start), Modifier.weight(1f)) {
                    pickTime(context, start) { s -> val len = end - start; start = s; end = (s + len.coerceAtLeast(15)).coerceAtMost(24 * 60) }
                }
                PickerField("END", t(end), Modifier.weight(1f)) {
                    pickTime(context, end) { end = if (it == 0) 24 * 60 else it }
                }
            }
            if (end <= start) Text("End time must be after the start.", style = MaterialTheme.typography.labelSmall, color = Danger, modifier = Modifier.padding(top = 4.dp))
            Spacer(Modifier.height(10.dp))
            SectionLabel("Duration")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(30, 60, 90, 120, 180).forEach { len ->
                    val label = if (len < 60) "${len}m" else if (len % 60 == 0) "${len / 60}h" else "${len / 60}h${len % 60}"
                    Choice(label, end - start == len, accent) { end = (start + len).coerceAtMost(24 * 60) }
                }
            }
            if (clashes.isNotEmpty()) { Spacer(Modifier.height(10.dp)); ClashWarning(clashes) }
        }

        SystemPanel(Modifier.fillMaxWidth(), title = "Repeat", accent = accent, animate = false) {
            Repeat.entries.chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { r -> Choice(r.label.uppercase(), r == repeat, Glow) { repeat = r } }
                    kotlin.repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            if (repeat == Repeat.WEEKLY) {
                Spacer(Modifier.height(4.dp))
                SectionLabel("On these days")
                DayToggles(days, weekStart, Violet) { days = it }
                Spacer(Modifier.height(6.dp))
            }
            if (repeat != Repeat.ONCE) {
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    PickerField("ENDS", until?.let(::dayName) ?: "Never", Modifier.weight(1f)) { pickDate(context, until ?: date) { until = it } }
                    if (until != null) {
                        Spacer(Modifier.width(8.dp))
                        Text("✕", color = Muted, style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.clickable { SoundFx.play(Sfx.CLICK); until = null }.padding(10.dp))
                    }
                }
            }
        }

        SystemPanel(Modifier.fillMaxWidth(), title = "Reminders", accent = Success, animate = false) {
            RemindersEditor(reminders) { reminders = it }
        }

        SystemPanel(Modifier.fillMaxWidth(), title = "Details", accent = accent, animate = false) {
            SystemTextField(location, { location = it.take(40) }, "Location (optional)")
            Spacer(Modifier.height(8.dp))
            SystemTextField(notes, { notes = it.take(160) }, "Notes (optional)")
        }

        if (!target.isNew) {
            SystemButton("⚔ Turn into dungeon", onMakeDungeon, Modifier.fillMaxWidth(), accent = Violet)
            if (e0.repeat != Repeat.ONCE) {
                SystemButton("Skip ${LocalDate.ofEpochDay(target.day).format(DateTimeFormatter.ofPattern("EEE d MMM"))} only", onSkipDay, Modifier.fillMaxWidth(), accent = Muted)
            }
            SystemButton(
                when {
                    confirmDelete -> "Tap again to delete"
                    e0.repeat == Repeat.ONCE -> "Delete event"
                    else -> "Delete whole series"
                },
                { if (confirmDelete) onDeleteAll() else confirmDelete = true },
                Modifier.fillMaxWidth(), accent = Danger,
            )
        }
        SystemButton(if (target.isNew) "Create event" else "Save changes", { onSave(build()) }, Modifier.fillMaxWidth(), enabled = valid, accent = accent)
    }

    if (addingKind) NewKindDialog(
        onDismiss = { addingKind = false },
        onCreate = { label, argb, stat -> SoundFx.play(Sfx.STAT_UP); type = ScheduleRepo.addKind(label, argb, stat).id },
    )
    deletingKind?.let { k ->
        SystemDialog(
            title = "Delete Type",
            accent = Danger,
            onDismiss = { deletingKind = null },
            confirmText = "Delete",
            dismissText = "Cancel",
            onConfirm = {
                SoundFx.play(Sfx.SEAL)
                if (type == k.id) type = EventKinds.OTHER.id
                ScheduleRepo.deleteKind(k.id)
                deletingKind = null
            },
        ) {
            Text("Delete the \"${k.label}\" event type?", color = Ice)
            Text("Events of this type will become \"Other\".", style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun KindChip(k: EventKind, on: Boolean, modifier: Modifier, onLongClick: () -> Unit, onClick: () -> Unit) {
    val c = k.color()
    Row(
        modifier
            .border(1.dp, if (on) c else c.copy(alpha = .25f))
            .background(if (on) c.copy(alpha = .18f) else Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).background(c, CircleShape))
        Spacer(Modifier.width(6.dp))
        Text(k.label.uppercase(), style = MaterialTheme.typography.labelSmall, color = if (on) Ice else Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Weekday toggles in the player's week order. */
@Composable
internal fun DayToggles(days: Set<Int>, weekStart: Int, accent: Color, onChange: (Set<Int>) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        ScheduleLogic.weekOrder(weekStart).forEach { d ->
            val on = d in days
            Choice(dayShort(d).take(2), on, accent) { onChange(if (on) days - d else days + d) }
        }
    }
}

@Composable
private fun NewKindDialog(onDismiss: () -> Unit, onCreate: (String, Long, Stat) -> Unit) {
    var name by remember { mutableStateOf("") }
    var color by remember { mutableLongStateOf(PALETTE[8]) }
    var stat by remember { mutableStateOf(Stat.SEN) }
    SystemDialog(
        title = "New Event Type",
        accent = Color(color),
        onDismiss = onDismiss,
        confirmText = "Create",
        dismissText = "Cancel",
        confirmEnabled = name.isNotBlank(),
        onConfirm = { onCreate(name, color, stat); onDismiss() },
    ) {
        SystemTextField(name, { name = it.take(16) }, "Type name")
        Spacer(Modifier.height(12.dp))
        SectionLabel("Colour")
        PalettePicker(color, { color = it })
        Spacer(Modifier.height(12.dp))
        SectionLabel("Trains (when turned into a dungeon)")
        ChoiceRow(Stat.entries, stat, { it.label }, { Violet }) { stat = it }
    }
}

@Composable
private fun ReminderRow(r: Reminder, expanded: Boolean, onToggleExpand: () -> Unit, onChange: (Reminder) -> Unit, onRemove: () -> Unit) {
    val c = if (r.alarm) Danger else Success
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).border(1.dp, c.copy(alpha = .4f)).background(c.copy(alpha = .06f))) {
        Row(Modifier.fillMaxWidth().clickable { SoundFx.play(Sfx.CLICK); onToggleExpand() }.padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (r.alarm) "⏰" else "🔔", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                Text(reminderLabel(r.minutes).uppercase(), style = MaterialTheme.typography.labelLarge, color = Ice)
                Text(if (r.alarm) "ALARM · LOUD" else "NOTIFICATION", style = MaterialTheme.typography.labelSmall, color = c)
            }
            Text(if (expanded) "▴" else "▾", color = Muted, modifier = Modifier.padding(horizontal = 6.dp))
            Text("✕", color = Muted, style = MaterialTheme.typography.titleMedium, modifier = Modifier.clickable(onClick = onRemove).padding(12.dp))
        }
        if (expanded) {
            Column(Modifier.padding(start = 10.dp, end = 10.dp, bottom = 10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Choice("🔔 NOTIFY", !r.alarm, Success) { onChange(r.copy(alarm = false)) }
                    Choice("⏰ ALARM", r.alarm, Danger) { onChange(r.copy(alarm = true)) }
                }
                Spacer(Modifier.height(8.dp))
                REMINDER_OPTIONS.chunked(4).forEach { row ->
                    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { m -> Choice(reminderShort(m).uppercase(), m == r.minutes, c) { onChange(r.copy(minutes = m)) } }
                        kotlin.repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}
