package com.example.producitivityapp.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Pure habit rules, kept free of Android so they can be unit-tested. */
object HabitLogic {
    const val GOLD = 3
    const val XP = 10
    /** Weekly habits pay more per completion, since they happen less often. */
    const val GOLD_WEEKLY = 6
    const val XP_WEEKLY = 25
    /** Streak lengths that trigger a milestone cinematic. */
    val MILESTONES = setOf(7, 14, 21, 30, 50, 66, 100, 200, 365)

    /** Never miss twice: from the second miss in a row, each missed day costs this much gold… */
    const val SLIP_GOLD = 5
    /** …and one point of the habit's stat (at most this many per habit per check). */
    const val SLIP_POINTS_CAP = 2
    /** Raising a habit's intensity pays a one-time bonus. */
    const val RAISE_GOLD = 10
    const val RAISE_XP = 30
    /** Each intensity level adds this much to every full check-in (capped). */
    const val MAX_LEVEL_BONUS = 5

    /** Gold for one check-in: more at higher intensity, half for a lite one. */
    fun gold(h: Habit, lite: Boolean = false): Int {
        val full = (if (h.freq == HabitFreq.WEEKLY) GOLD_WEEKLY else GOLD) + minOf(h.level, MAX_LEVEL_BONUS)
        return if (lite) (full + 1) / 2 else full
    }

    fun xp(h: Habit, lite: Boolean = false): Int {
        val full = (if (h.freq == HabitFreq.WEEKLY) XP_WEEKLY else XP) + 2 * minOf(h.level, MAX_LEVEL_BONUS)
        return if (lite) (full + 1) / 2 else full
    }

    private fun dow(day: Long) = LocalDate.ofEpochDay(day).dayOfWeek.value

    /** First day of the week containing [day], for a week starting on ISO weekday [weekStart]. */
    fun weekStartOf(day: Long, weekStart: Int): Long = day - ((dow(day) - weekStart + 7) % 7)

    /** Whether the habit is expected on [day] (weekly habits can be done on any day). Vacation days never are. */
    fun isScheduled(h: Habit, day: Long): Boolean = day >= h.createdDay && day !in h.paused && when (h.freq) {
        HabitFreq.DAILY, HabitFreq.WEEKLY -> true
        HabitFreq.DAYS -> dow(day) in h.days
    }

    /** A week mostly spent on vacation doesn't count for or against a weekly habit. */
    fun weekExcused(h: Habit, ws: Long) = (ws..ws + 6).count { it in h.paused } >= 3

    // ---------------------------------------------------------------- intensity

    fun amountText(h: Habit, target: Int = h.target): String = when (h.measure) {
        Measure.NONE -> ""
        Measure.TIMES -> "$target×"
        Measure.MINUTES -> "$target min"
        Measure.REPS -> if (h.sets > 1) "${h.sets} × $target reps" else "$target reps"
    }

    /** About 10% harder, and always at least one more unit. */
    fun nextTarget(h: Habit): Int = h.target + maxOf(1, Math.round(h.target * 0.1f))

    /**
     * Ready to raise the bar? Needs a measured habit, a week since the last raise, and most of
     * the last week's check-ins done at full intensity.
     */
    fun canRaise(h: Habit, today: Long): Boolean {
        if (h.measure == Measure.NONE || h.target <= 0) return false
        if (h.raisedOn > 0 && today - h.raisedOn < 7) return false
        if (today - h.createdDay < 6) return false
        val full = (today - 6..today).count { it in h.done && it !in h.lite }
        val expected = if (h.freq == HabitFreq.WEEKLY) h.perWeek else (today - 6..today).count { isScheduled(h, it) }
        return expected > 0 && full >= maxOf(1, Math.round(expected * 0.7f))
    }

    // ---------------------------------------------------------------- blueprint

    private fun clock(min: Int) = com.example.producitivityapp.prefs.UserPrefs.clock(min)

    /** The habit as an Atomic Habits sentence, or null for a simple habit. */
    fun blueprint(h: Habit): String? = when (h.form) {
        HabitForm.PLAIN -> null
        HabitForm.STACK -> "After I ${h.anchor.ifBlank { "…" }}, I will ${h.name}."
        HabitForm.BUNDLE -> "After I ${h.name}, I will ${h.want.ifBlank { "…" }}."
        HabitForm.PLAN -> "I will ${h.name}" + (if (h.time >= 0) " at ${clock(h.time)}" else "") +
            (if (h.location.isNotBlank()) " in ${h.location}" else "") + "."
    }

    // ---------------------------------------------------------------- never miss twice

    /** Scheduled days missed in a row, ending at [day] (0 if [day] wasn't a missed scheduled day). */
    fun missRun(h: Habit, day: Long): Int {
        if (h.freq == HabitFreq.WEEKLY || !isScheduled(h, day) || day in h.done) return 0
        var n = 0
        var d = day
        while (d >= h.createdDay && d > day - 60) {
            if (isScheduled(h, d)) { if (d in h.done) break; n++ }
            d--
        }
        return n
    }

    /** Weeks missed in a row for a weekly habit, ending with the week starting [ws]. */
    fun weekMissRun(h: Habit, ws: Long, weekStart: Int): Int {
        var n = 0
        var w = ws
        while (w >= h.createdDay && w > ws - 70) {
            if (!weekExcused(h, w)) { if (doneInWeek(h, w, weekStart) >= h.perWeek) break; n++ }
            w -= 7
        }
        return n
    }

    fun doneInWeek(h: Habit, day: Long, weekStart: Int): Int {
        val ws = weekStartOf(day, weekStart)
        return h.done.count { it in ws..ws + 6 }
    }

    /** Should it show in today's checklist? Weekly habits drop off once the week's target is met. */
    fun isDueOn(h: Habit, day: Long, weekStart: Int): Boolean = when (h.freq) {
        HabitFreq.DAILY, HabitFreq.DAYS -> isScheduled(h, day)
        HabitFreq.WEEKLY -> isScheduled(h, day) && (doneInWeek(h, day, weekStart) < h.perWeek || day in h.done)
    }

    /**
     * Current streak: days for daily habits, scheduled days for set-day habits, weeks for weekly habits.
     * Today (or this week) not being done yet doesn't break it.
     */
    fun streak(h: Habit, today: Long, weekStart: Int): Int = when (h.freq) {
        HabitFreq.DAILY -> {
            var d = if (today in h.done) today else today - 1
            var n = 0
            // Vacation days are skipped: they neither add to nor break the streak.
            while (d >= h.createdDay && d > today - 1000) {
                if (d in h.done) n++ else if (d !in h.paused) break
                d--
            }
            n
        }
        HabitFreq.DAYS -> {
            var d = today
            var n = 0
            var first = true
            while (d >= h.createdDay && d > today - 400) {
                if (isScheduled(h, d)) {
                    if (d in h.done) n++
                    else if (!(first && d == today)) break
                }
                if (d == today) first = false
                d--
            }
            n
        }
        HabitFreq.WEEKLY -> {
            var ws = weekStartOf(today, weekStart)
            var n = 0
            if (doneInWeek(h, ws, weekStart) >= h.perWeek) n++
            ws -= 7
            while (ws + 6 >= h.createdDay) {
                if (doneInWeek(h, ws, weekStart) >= h.perWeek) n++ else if (!weekExcused(h, ws)) break
                ws -= 7
            }
            n
        }
    }

    fun streakUnit(h: Habit) = if (h.freq == HabitFreq.WEEKLY) "week" else "day"

    /** Share of the last [days] days (since creation) on which the habit was kept, 0..1. */
    fun completionRate(h: Habit, today: Long, weekStart: Int, days: Int = 28): Float {
        val from = maxOf(h.createdDay, today - days + 1)
        if (from > today) return 0f
        return if (h.freq == HabitFreq.WEEKLY) {
            var ws = weekStartOf(from, weekStart)
            var weeks = 0
            var met = 0
            while (ws <= today) {
                weeks++
                if (doneInWeek(h, ws, weekStart) >= h.perWeek) met++
                ws += 7
            }
            if (weeks == 0) 0f else met / weeks.toFloat()
        } else {
            val scheduled = (from..today).filter { isScheduled(h, it) }
            if (scheduled.isEmpty()) 0f else scheduled.count { it in h.done } / scheduled.size.toFloat()
        }
    }

    /** How fully all habits were kept on [day], 0..1, or null if none were expected. */
    fun dayIntensity(habits: List<Habit>, day: Long): Float? {
        val expected = habits.filter { it.freq != HabitFreq.WEEKLY && isScheduled(it, day) }
        val weeklyDone = habits.count { it.freq == HabitFreq.WEEKLY && day in it.done }
        val total = expected.size + weeklyDone
        if (total == 0) return null
        return (expected.count { day in it.done } + weeklyDone) / total.toFloat()
    }

    /** Intensity for one habit on [day]: 1 done, 0 missed, null not expected / not started. */
    fun cell(h: Habit, day: Long, today: Long): Float? = when {
        day in h.lite -> .55f
        day in h.done -> 1f
        day > today || day < h.createdDay -> null
        h.freq == HabitFreq.WEEKLY -> null
        isScheduled(h, day) -> 0f
        else -> null
    }
}

/**
 * Atomic Habits' "1% better every day". Each day you show up and match your recent effort, the
 * growth index climbs 1%; showing up with less holds it; a day with nothing done drops it 1%;
 * vacation days hold it steady. It starts on the first day the app has a record of, so the days
 * before you began don't count against you.
 */
object Growth {
    data class Point(val day: Long, val actual: Float, val ideal: Float)

    /**
     * This week against last week. [pct] is null when last week was too small to compare with
     * (under [MIN_PREV_XP] EXP on fewer than [MIN_PREV_DAYS] days): a percentage of almost nothing
     * means nothing, so [change] (the EXP difference) is shown instead.
     */
    data class Score(val pct: Int?, val change: Int, val last: Int, val prev: Int)

    const val MIN_PREV_XP = 100
    const val MIN_PREV_DAYS = 3

    /** Showing up: EXP, a quest, a habit or a focus session. Gold from clean hours alone doesn't count. */
    fun active(l: DayLog?) = l != null && (l.xp > 0 || l.quests > 0 || l.habits > 0 || l.focus > 0)

    /** The first day the chart covers: [days] back, or the first day on record if that's later. */
    fun start(log: Map<Long, DayLog>, today: Long, days: Int = 30): Long = maxOf(today - days + 1, log.keys.minOrNull() ?: today)

    /**
     * The index from [start] to today, next to the ideal 1.01ⁿ curve. The first point is the
     * starting line (100), the day before the first day.
     */
    fun curve(log: Map<Long, DayLog>, today: Long, rest: Set<Long> = emptySet(), days: Int = 30): List<Point> {
        val from = start(log, today, days)
        var v = 100f
        return listOf(Point(from - 1, 100f, 100f)) + (0..(today - from).toInt()).map { i ->
            val d = from + i
            val l = log[d]
            val xp = l?.xp ?: 0
            // Your recent effort: the days before this one since the chart began, up to a week.
            val before = (maxOf(d - 7, from) until d).map { log[it]?.xp ?: 0 }
            val trailing = if (before.isEmpty()) 0f else before.average().toFloat()
            v *= when {
                d in rest -> 1f
                active(l) && xp >= trailing -> 1.01f
                active(l) -> 1f
                d < today -> 0.99f // today isn't over yet
                else -> 1f
            }
            Point(d, v, 100f * Math.pow(1.01, (i + 1).toDouble()).toFloat())
        }
    }

    /** The last 7 days' EXP against the 7 before. */
    fun score(log: Map<Long, DayLog>, today: Long): Score {
        val last = (today - 6..today).sumOf { log[it]?.xp ?: 0 }
        val prev = (today - 13..today - 7).sumOf { log[it]?.xp ?: 0 }
        val prevDays = (today - 13..today - 7).count { active(log[it]) }
        val pct = when {
            prev < MIN_PREV_XP && prevDays < MIN_PREV_DAYS -> null
            prev == 0 -> null
            else -> ((last - prev) * 100f / prev).toInt().coerceIn(-999, 999)
        }
        return Score(pct, last - prev, last, prev)
    }
}

/** Gold for hours spent away from social apps. */
object CleanHours {
    const val WAKE_START = 7
    const val WAKE_END = 23
    const val GOLD_PER_HOUR = 1
    const val MAX_LOOKBACK_MS = 48 * 3_600_000L

    /** Start of the clock hour containing [millis]. */
    fun hourStart(millis: Long, zone: ZoneId): Long =
        Instant.ofEpochMilli(millis).atZone(zone).withMinute(0).withSecond(0).withNano(0).toInstant().toEpochMilli()

    /**
     * Whole waking hours between [from] and [to] (both hour-aligned) in which no social app was on
     * screen. [intervals] are the times social apps were in the foreground.
     */
    fun count(intervals: List<LongRange>, from: Long, to: Long, zone: ZoneId): Int {
        var n = 0
        var h = maxOf(from, to - MAX_LOOKBACK_MS)
        while (h + 3_600_000L <= to) {
            val end = h + 3_600_000L
            val hour = Instant.ofEpochMilli(h).atZone(zone).hour
            if (hour in WAKE_START until WAKE_END && intervals.none { it.first < end && it.last > h }) n++
            h = end
        }
        return n
    }
}

/** Time-range helpers. */
object Intervals {
    /** The parts of [a] not covered by any range in [b]. */
    fun subtract(a: List<LongRange>, b: List<LongRange>): List<LongRange> {
        if (b.isEmpty()) return a
        val cuts = b.sortedBy { it.first }
        return a.flatMap { r ->
            var pieces = listOf(r)
            cuts.forEach { c ->
                pieces = pieces.flatMap { p ->
                    if (c.last <= p.first || c.first >= p.last) listOf(p)
                    else listOfNotNull(
                        if (c.first > p.first) p.first..c.first else null,
                        if (c.last < p.last) c.last..p.last else null,
                    )
                }
            }
            pieces
        }
    }
}

/** 23:00–05:00. With dark hours on, social passes burn twice as fast at night. */
object DarkHours {
    const val START = 23
    const val END = 5

    fun isDark(hour: Int) = hour >= START || hour < END

    /** Pass time used by [intervals], with the night-time part counted twice. */
    fun weighted(intervals: List<LongRange>, zone: ZoneId): Long = intervals.sumOf { r ->
        var t = r.first
        var total = 0L
        while (t < r.last) {
            val z = Instant.ofEpochMilli(t).atZone(zone)
            val next = minOf(r.last, z.withMinute(0).withSecond(0).withNano(0).plusHours(1).toInstant().toEpochMilli())
            total += (next - t) * if (isDark(z.hour)) 2 else 1
            t = next
        }
        total
    }
}
