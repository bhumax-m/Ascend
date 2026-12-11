package com.example.producitivityapp.schedule

import com.example.producitivityapp.data.Stat
import java.time.LocalDate
import java.time.ZoneId

/** An event type: built-in or made by the player, each with its own colour. */
data class EventKind(val id: String, val label: String, val argb: Long, val stat: Stat = Stat.SEN)

object EventKinds {
    /** Always available; events whose type was deleted show as this. */
    val OTHER = EventKind("OTHER", "Other", 0xFF9AA7BD, Stat.SEN)

    val defaults = listOf(
        EventKind("CLASS", "Class", 0xFF3FA9FF, Stat.INT),
        EventKind("STUDY", "Study", 0xFF52D6FF, Stat.INT),
        EventKind("EXAM", "Exam/Due", 0xFFFF4D6A, Stat.INT),
        EventKind("WORK", "Work", 0xFF7D93B5, Stat.INT),
        EventKind("MEETING", "Meeting", 0xFFCFE8FF, Stat.SEN),
        EventKind("WORKOUT", "Workout", 0xFFFF8A3D, Stat.STR),
        EventKind("HEALTH", "Health", 0xFF52F0B4, Stat.VIT),
        EventKind("FAMILY", "Family", 0xFFFFC94D, Stat.SEN),
        EventKind("SOCIAL", "Social", 0xFFFF8AD8, Stat.SEN),
        EventKind("PERSONAL", "Personal", 0xFFA77BFF, Stat.AGI),
        OTHER,
    )

    /** The type to show for an event. Course classes carry their course's colour. */
    fun resolve(e: ScheduleEvent, kinds: List<EventKind>): EventKind =
        if (e.colorArgb != null) EventKind(e.type, e.typeLabel ?: "Class", e.colorArgb, Stat.INT)
        else kinds.firstOrNull { it.id == e.type } ?: OTHER
}

/** Kinds of class a course can have. */
enum class ClassKind(val label: String, val short: String) {
    LECTURE("Lecture", "LEC"),
    TUTORIAL("Tutorial", "TUT"),
    LAB("Lab", "LAB"),
    PRACTICAL("Practical", "PRAC"),
    SEMINAR("Seminar", "SEM"),
    OTHER("Other", "OTH"),
}

/** One recurring class of a course, e.g. "Lab, Thursday 14:00–16:00, room 2201". */
data class CourseSession(
    val kind: ClassKind,
    /** ISO weekdays. */
    val days: Set<Int>,
    val startMin: Int,
    val endMin: Int,
    val room: String = "",
    /** Days this class doesn't happen. */
    val skips: Set<Long> = emptySet(),
    /** Days that run at a different time from the default, e.g. Fri 14:00–14:50. ISO weekday -> (start, end). */
    val dayTimes: Map<Int, Pair<Int, Int>> = emptyMap(),
    /** This class's own reminders and alarms, e.g. an early alarm for an 8 AM lab. Null = the course's. */
    val reminders: List<Reminder>? = null,
) {
    val defaultTime get() = startMin to endMin

    fun timeFor(day: Int): Pair<Int, Int> = dayTimes[day] ?: defaultTime

    fun hasOwnTime(day: Int) = day in days && timeFor(day) != defaultTime

    /** The chosen days grouped by their time, default time first. */
    fun timeGroups(): List<Pair<Pair<Int, Int>, Set<Int>>> =
        days.groupBy { timeFor(it) }.map { (time, ds) -> time to ds.toSet() }
            .sortedWith(compareBy({ it.first != defaultTime }, { it.first.first }))

    /** Drops overrides for days no longer chosen or that match the default again. */
    fun cleaned() = copy(dayTimes = dayTimes.filter { (d, time) -> d in days && time != defaultTime })

    val valid get() = days.isNotEmpty() && days.all { timeFor(it).let { (s, e) -> e > s } }
}

/** A course in the study timetable, with all its lectures, tutorials and labs. */
data class Course(
    val id: Long,
    val code: String,
    val name: String,
    val argb: Long,
    val sessions: List<CourseSession> = emptyList(),
    val instructor: String = "",
    /** First and last day of the term (inclusive). */
    val startDay: Long,
    val endDay: Long? = null,
    val reminders: List<Reminder> = listOf(Reminder(10)),
) {
    val displayName get() = code.ifBlank { name }

    /** Calendar events for each class of the course. Ids are negative so they never clash with normal events. */
    fun toEvents(): List<ScheduleEvent> = sessions.flatMapIndexed { i, s ->
        s.timeGroups().mapIndexed { g, (time, groupDays) -> ScheduleEvent(
            id = sessionEventId(id, i, g),
            title = "$displayName · ${s.kind.label}",
            type = "course",
            date = startDay,
            startMin = time.first,
            endMin = time.second,
            repeat = Repeat.WEEKLY,
            days = groupDays,
            until = endDay,
            reminders = s.reminders ?: reminders,
            location = s.room,
            notes = name,
            skips = s.skips,
            colorArgb = argb,
            typeLabel = s.kind.label,
            courseId = id,
        ) }
    }

    companion object {
        /** One event per (class, time group). Up to 100 classes per course and 10 time groups per class. */
        fun sessionEventId(courseId: Long, index: Int, group: Int = 0) = -(courseId * 1000 + index * 10 + group + 1)
        /** The session index encoded in a course event id. */
        fun sessionIndex(eventId: Long) = ((-eventId - 1) % 1000 / 10).toInt()
        fun courseIdOf(eventId: Long) = (-eventId - 1) / 1000
    }
}

enum class Repeat(val label: String) {
    ONCE("Once"),
    DAILY("Daily"),
    WEEKDAYS("Weekdays"),
    WEEKLY("Weekly"),
    MONTHLY("Monthly"),
}

/** Reminder lead times, in minutes before the start. */
val REMINDER_OPTIONS = listOf(0, 5, 10, 15, 30, 45, 60, 120, 180, 1440, 2880)

fun reminderLabel(min: Int) = when {
    min == 0 -> "At start"
    min % 1440 == 0 -> if (min == 1440) "1 day before" else "${min / 1440} days before"
    min % 60 == 0 -> if (min == 60) "1 hour before" else "${min / 60} hours before"
    else -> "$min min before"
}

fun reminderShort(min: Int) = when {
    min == 0 -> "At start"
    min % 1440 == 0 -> "${min / 1440}d"
    min % 60 == 0 -> "${min / 60}h"
    else -> "${min}m"
}

/** One reminder for an event: how long before the start, and whether it rings as a loud alarm. */
data class Reminder(val minutes: Int, val alarm: Boolean = false)

data class ScheduleEvent(
    val id: Long,
    val title: String,
    /** Id of an [EventKind]. */
    val type: String = "CLASS",
    /** Epoch day of the first (or only) occurrence. */
    val date: Long,
    /** Minutes after midnight. */
    val startMin: Int,
    val endMin: Int,
    val repeat: Repeat = Repeat.ONCE,
    /** ISO day-of-week values (1 = Monday … 7 = Sunday), used by [Repeat.WEEKLY]. */
    val days: Set<Int> = emptySet(),
    /** Last epoch day the series runs (inclusive), or null for forever. */
    val until: Long? = null,
    /** Any number of reminders, each a notification or an alarm. */
    val reminders: List<Reminder> = listOf(Reminder(10)),
    val location: String = "",
    val notes: String = "",
    /** Single occurrences removed from a repeating series. */
    val skips: Set<Long> = emptySet(),
    /** Set on classes generated from a [Course]: their colour, class kind and course. */
    val colorArgb: Long? = null,
    val typeLabel: String? = null,
    val courseId: Long? = null,
    /** The quest this belongs to (0 = none): once it is done, its reminders and alarms stay quiet. */
    val questId: Long = 0,
) {
    val duration get() = endMin - startMin

    fun occursOn(day: Long): Boolean {
        if (day < date) return false
        if (until != null && day > until) return false
        if (day in skips) return false
        val d = LocalDate.ofEpochDay(day)
        return when (repeat) {
            Repeat.ONCE -> day == date
            Repeat.DAILY -> true
            Repeat.WEEKDAYS -> d.dayOfWeek.value <= 5
            Repeat.WEEKLY -> d.dayOfWeek.value in days.ifEmpty { setOf(LocalDate.ofEpochDay(date).dayOfWeek.value) }
            Repeat.MONTHLY -> d.dayOfMonth == LocalDate.ofEpochDay(date).dayOfMonth
        }
    }
}

/** One concrete instance of an event on a particular day. */
data class Occurrence(val event: ScheduleEvent, val day: Long) {
    fun startMillis(zone: ZoneId = ZoneId.systemDefault()) =
        LocalDate.ofEpochDay(day).atStartOfDay(zone).toInstant().toEpochMilli() + event.startMin * 60_000L

    fun endMillis(zone: ZoneId = ZoneId.systemDefault()) = startMillis(zone) + event.duration * 60_000L

    fun reminderMillis(r: Reminder, zone: ZoneId = ZoneId.systemDefault()) = startMillis(zone) - r.minutes * 60_000L
}

/** A reminder that is due at [at] for one occurrence. */
data class DueReminder(val at: Long, val occurrence: Occurrence, val reminder: Reminder)

/** Pure calendar maths, kept free of Android so it can be unit-tested. */
object ScheduleLogic {
    fun occurrencesOn(events: List<ScheduleEvent>, day: Long): List<Occurrence> =
        events.filter { it.occursOn(day) }.map { Occurrence(it, day) }.sortedBy { it.event.startMin }

    /** The next occurrence that hasn't ended yet, looking ahead [horizonDays]. */
    fun next(events: List<ScheduleEvent>, nowMillis: Long, zone: ZoneId = ZoneId.systemDefault(), horizonDays: Int = 30): Occurrence? {
        val today = java.time.Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate().toEpochDay()
        for (d in today..today + horizonDays) {
            occurrencesOn(events, d).firstOrNull { it.endMillis(zone) > nowMillis }?.let { return it }
        }
        return null
    }

    /** Reminders that fire in (after, until], soonest first. */
    fun remindersBetween(
        events: List<ScheduleEvent>, after: Long, until: Long, zone: ZoneId = ZoneId.systemDefault(),
    ): List<DueReminder> {
        val withReminders = events.filter { it.reminders.isNotEmpty() }
        val lead = withReminders.maxOfOrNull { e -> e.reminders.maxOf { it.minutes } } ?: return emptyList()
        val first = java.time.Instant.ofEpochMilli(after).atZone(zone).toLocalDate().toEpochDay() - 1
        val last = java.time.Instant.ofEpochMilli(until).atZone(zone).toLocalDate().toEpochDay() + 2 + lead / 1440
        val out = mutableListOf<DueReminder>()
        for (d in first..last) {
            for (o in occurrencesOn(withReminders, d)) {
                for (r in o.event.reminders.distinct()) {
                    val at = o.reminderMillis(r, zone)
                    if (at in (after + 1)..until) out += DueReminder(at, o, r)
                }
            }
        }
        return out.sortedBy { it.at }
    }

    /** The next reminder due after [after], looking up to [horizonDays] ahead. */
    fun nextReminder(events: List<ScheduleEvent>, after: Long, zone: ZoneId = ZoneId.systemDefault(), horizonDays: Int = 62): DueReminder? =
        remindersBetween(events, after, after + horizonDays * 86_400_000L, zone).firstOrNull()

    fun nextReminderAt(events: List<ScheduleEvent>, after: Long, zone: ZoneId = ZoneId.systemDefault(), horizonDays: Int = 62): Long? =
        nextReminder(events, after, zone, horizonDays)?.at

    /**
     * Other events that overlap [candidate] in time, checked over the next [horizonDays] from
     * [fromDay]. Returns the first clashing occurrence of each event, soonest first.
     */
    fun clashes(candidate: ScheduleEvent, others: List<ScheduleEvent>, fromDay: Long, horizonDays: Int = 56): List<Occurrence> {
        if (candidate.endMin <= candidate.startMin) return emptyList()
        val rest = others.filter { it.id != candidate.id }
        val seen = mutableSetOf<Long>()
        val out = mutableListOf<Occurrence>()
        val start = maxOf(fromDay, candidate.date)
        val end = if (candidate.repeat == Repeat.ONCE) candidate.date else start + horizonDays
        for (d in start..end) {
            if (!candidate.occursOn(d)) continue
            for (o in occurrencesOn(rest, d)) {
                if (o.event.id in seen) continue
                if (o.event.startMin < candidate.endMin && candidate.startMin < o.event.endMin) {
                    seen += o.event.id
                    out += o
                }
            }
        }
        return out
    }

    /** First day of the week containing [day], for a week starting on ISO weekday [weekStart]. */
    fun weekStartOf(day: Long, weekStart: Int): Long =
        day - ((LocalDate.ofEpochDay(day).dayOfWeek.value - weekStart + 7) % 7)

    /** ISO weekdays in display order for a week starting on [weekStart]. */
    fun weekOrder(weekStart: Int): List<Int> = (0 until 7).map { (weekStart - 1 + it) % 7 + 1 }

    /** Splits overlapping events into side-by-side lanes for the week grid: occurrence → (lane, laneCount). */
    fun lanes(occ: List<Occurrence>): Map<Occurrence, Pair<Int, Int>> {
        val sorted = occ.sortedWith(compareBy({ it.event.startMin }, { -it.event.duration }))
        val result = HashMap<Occurrence, Pair<Int, Int>>()
        var group = mutableListOf<Occurrence>()
        var laneEnds = mutableListOf<Int>()
        var groupEnd = -1
        fun flush() {
            val count = laneEnds.size
            group.forEach { o -> result[o] = result[o]!!.first to count }
            group = mutableListOf(); laneEnds = mutableListOf()
        }
        for (o in sorted) {
            if (o.event.startMin >= groupEnd && group.isNotEmpty()) flush()
            var lane = laneEnds.indexOfFirst { it <= o.event.startMin }
            if (lane == -1) { lane = laneEnds.size; laneEnds += o.event.endMin } else laneEnds[lane] = o.event.endMin
            result[o] = lane to 0
            group += o
            groupEnd = maxOf(groupEnd, o.event.endMin)
        }
        if (group.isNotEmpty()) flush()
        return result
    }
}
