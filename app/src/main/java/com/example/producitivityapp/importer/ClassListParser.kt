package com.example.producitivityapp.importer

import com.example.producitivityapp.data.PALETTE
import com.example.producitivityapp.schedule.ClassKind
import com.example.producitivityapp.schedule.Course
import com.example.producitivityapp.schedule.CourseSession

/** One class read from a pasted line. */
data class ParsedClass(
    val code: String,
    val name: String,
    val kind: ClassKind,
    val days: Set<Int>,
    val startMin: Int,
    val endMin: Int,
    val room: String,
    val line: String,
) {
    val key get() = code.ifBlank { name }.uppercase().replace(" ", "")
}

data class ClassList(val classes: List<ParsedClass>, val unread: List<String>)

/**
 * Turns a pasted list of classes into timetable entries, one class per line, in whatever order:
 *   CS F211 L1 MWF 9:00-9:50 F102
 *   MATH F111  T2  Th 1            (BITS hour numbers: hour 1 starts at [firstHour])
 *   Physics lab, Tuesday 2pm-4pm, room 2201
 */
object ClassListParser {
    private val dayWords = linkedMapOf(
        "monday" to 1, "tuesday" to 2, "wednesday" to 3, "thursday" to 4, "friday" to 5, "saturday" to 6, "sunday" to 7,
        "mon" to 1, "tues" to 2, "tue" to 2, "wed" to 3, "thurs" to 4, "thur" to 4, "thu" to 4, "fri" to 5, "sat" to 6, "sun" to 7,
    )

    /** "MWF", "TTh", "TuTh", "M", "Th S": days written as letters. */
    private fun letterDays(tok: String): Set<Int>? {
        val t = tok.trim(',', '.', '/', ';')
        if (t.isEmpty() || t.length > 9 || !t.all { it.isLetter() }) return null
        val out = HashSet<Int>()
        var i = 0
        while (i < t.length) {
            val rest = t.substring(i)
            val hit = listOf("Th" to 4, "TH" to 4, "Tu" to 2, "TU" to 2, "Sa" to 6, "SA" to 6, "Su" to 7, "SU" to 7, "M" to 1, "T" to 2, "W" to 3, "R" to 4, "F" to 5, "S" to 6)
                .firstOrNull { rest.startsWith(it.first) } ?: return null
            out += hit.second
            i += hit.first.length
        }
        return out
    }

    private fun clock(h: Int, m: Int, ap: String?): Int {
        var hh = h
        when (ap?.lowercase()?.replace(".", "")) { "pm" -> if (hh < 12) hh += 12; "am" -> if (hh == 12) hh = 0 }
        return hh * 60 + m
    }

    fun parse(text: String, firstHour: Int = 8 * 60): ClassList {
        val classes = ArrayList<ParsedClass>()
        val unread = ArrayList<String>()
        for (raw in text.lines()) {
            val line = raw.replace('\t', ' ').replace(Regex("\\s+"), " ").trim()
            if (line.isBlank()) continue
            parseLine(line, firstHour)?.let { classes += it } ?: unread.add(line)
        }
        return ClassList(classes, unread)
    }

    fun parseLine(line: String, firstHour: Int = 8 * 60): ParsedClass? {
        var rest = " $line "
        // Course code: "CS F211", "BITS F112", "MATH 2410", "CS101".
        val codeM = Regex("\\b([A-Z]{2,5})\\s?([FGC])\\s?(\\d{3})\\b").find(rest)
            ?: Regex("\\b([A-Z]{2,5})\\s?-?(\\d{3,4}[A-Z]?)\\b").find(rest)
        val code = codeM?.let { m -> if (m.groupValues.size > 3 && m.groupValues[3].isNotEmpty()) "${m.groupValues[1]} ${m.groupValues[2]}${m.groupValues[3]}" else "${m.groupValues[1]} ${m.groupValues[2]}" } ?: ""
        if (codeM != null) rest = rest.replaceRange(codeM.range, " ")

        // Times: "9:00-9:50", "2pm-4pm", "14.00 to 16.00", "10-11am".
        var start: Int? = null
        var end: Int? = null
        Regex("(?i)\\b(\\d{1,2})(?:[:.](\\d{2}))?\\s*(am|pm|a\\.m\\.|p\\.m\\.)?\\s*(?:-|–|—|to)\\s*(\\d{1,2})(?:[:.](\\d{2}))?\\s*(am|pm|a\\.m\\.|p\\.m\\.)?").find(rest)?.let { m ->
            val hasClock = m.groupValues[2].isNotEmpty() || m.groupValues[5].isNotEmpty() || m.groupValues[3].isNotEmpty() || m.groupValues[6].isNotEmpty()
            if (hasClock) {
                val ap2 = m.groupValues[6].ifBlank { null }
                val ap1 = m.groupValues[3].ifBlank { null } ?: ap2?.takeIf { m.groupValues[1].toInt() <= m.groupValues[4].toInt() || m.groupValues[4].toInt() == 12 }
                var s = clock(m.groupValues[1].toInt(), m.groupValues[2].toIntOrNull() ?: 0, ap1)
                var e = clock(m.groupValues[4].toInt(), m.groupValues[5].toIntOrNull() ?: 0, ap2)
                // "1:00-2:50" with no am/pm: afternoon classes written in 12-hour time.
                if (ap1 == null && ap2 == null && s < 7 * 60) { s += 12 * 60; if (e < s) e += 12 * 60 }
                if (e <= s && ap2 == null) e += 12 * 60
                if (e > s && e <= 24 * 60) { start = s; end = e; rest = rest.replaceRange(m.range, " ") }
            }
        }
        if (start == null) Regex("(?i)\\b(\\d{1,2})(?:[:.](\\d{2}))\\s*(am|pm)?\\b|\\b(\\d{1,2})\\s*(am|pm)\\b").find(rest)?.let { m ->
            start = if (m.groupValues[1].isNotEmpty()) clock(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].ifBlank { null })
            else clock(m.groupValues[4].toInt(), 0, m.groupValues[5])
            rest = rest.replaceRange(m.range, " ")
        }

        // Kind: "L1" / "T2" / "P3" sections, or words.
        var kind = ClassKind.LECTURE
        var kindFound = false
        Regex("(?i)\\b(lecture|lec|tutorial|tut|lab|laboratory|practical|prac|seminar)s?\\b").find(rest)?.let { m ->
            kind = when (m.groupValues[1].lowercase()) {
                "tutorial", "tut" -> ClassKind.TUTORIAL; "lab", "laboratory" -> ClassKind.LAB; "practical", "prac" -> ClassKind.PRACTICAL
                "seminar" -> ClassKind.SEMINAR; else -> ClassKind.LECTURE
            }
            kindFound = true
            rest = rest.replaceRange(m.range, " ")
        }
        Regex("\\b([LTP])\\s?(\\d{1,2})\\b").find(rest)?.let { m ->
            if (!kindFound) kind = when (m.groupValues[1]) { "T" -> ClassKind.TUTORIAL; "P" -> ClassKind.LAB; else -> ClassKind.LECTURE }
            kindFound = true
            rest = rest.replaceRange(m.range, " ")
        }

        // Days: words first, then letter groups.
        val days = HashSet<Int>()
        for ((w, d) in dayWords) {
            val rx = Regex("(?i)\\b$w\\b\\.?")
            if (rx.containsMatchIn(rest)) { days += d; rest = rx.replace(rest, " ") }
        }
        if (Regex("(?i)\\bweekdays\\b").containsMatchIn(rest)) { days += (1..5); rest = rest.replace(Regex("(?i)\\bweekdays\\b"), " ") }
        val toks = rest.split(' ').filter { it.isNotBlank() }
        val used = HashSet<Int>()
        if (days.isEmpty()) toks.forEachIndexed { i, t -> letterDays(t)?.let { days += it; used += i } }

        // Room: "room 2201", "F102", "NAB 6106", "LT-1".
        var room = ""
        val remaining = toks.filterIndexed { i, _ -> i !in used }
        var restTxt = remaining.joinToString(" ")
        Regex("(?i)\\b(room|rm|venue)\\.?\\s*[:#]?\\s*([A-Z]{0,4}\\s?-?\\d{1,4}[A-Z]?)").find(restTxt)?.let { room = it.groupValues[2].trim(); restTxt = restTxt.replaceRange(it.range, " ") }
        if (room.isEmpty()) Regex("\\b([A-Z]{1,4}\\s?-?\\d{3,4}[A-Z]?|LT\\s?-?\\d{1,2})\\b").find(restTxt)?.let { room = it.groupValues[1]; restTxt = restTxt.replaceRange(it.range, " ") }

        // BITS hour numbers when there was no clock time: "2", "7 8 9".
        if (start == null) {
            val hours = Regex("\\b(\\d{1,2})\\b").findAll(restTxt).map { it.groupValues[1].toInt() }.filter { it in 1..12 }.toList()
            if (hours.isNotEmpty()) {
                val lo = hours.min(); val hi = hours.max().coerceAtMost(lo + 4)
                start = firstHour + (lo - 1) * 60
                end = firstHour + (hi - 1) * 60 + 50
                if (hours.size > 1 && kind == ClassKind.LECTURE && !kindFound) kind = ClassKind.LAB
                restTxt = restTxt.replace(Regex("\\b\\d{1,2}\\b"), " ")
            }
        }
        val s = start ?: return null
        if (days.isEmpty()) return null
        val e = end ?: (s + if (kind == ClassKind.LAB || kind == ClassKind.PRACTICAL) 120 else 50)
        val name = restTxt.replace(Regex("[,;|()\\-–]+"), " ").replace(Regex("(?i)\\b(sec(tion)?|class|at|on|from|in|and|&)\\b"), " ")
            .replace(Regex("\\s+"), " ").trim().take(48)
        if (code.isBlank() && name.count { it.isLetter() } < 2) return null
        return ParsedClass(code, if (code.isBlank()) name.replaceFirstChar { it.uppercase() } else name, kind, days, s, e.coerceAtMost(24 * 60), room, line)
    }

    /**
     * Courses with the new classes added: classes join a course with the same code (or name), or a
     * new course is made. A class already there (same kind, days and time) isn't added twice.
     */
    fun merge(existing: List<Course>, list: List<ParsedClass>, today: Long, newId: () -> Long): List<Course> {
        val byKey = LinkedHashMap<String, Course>()
        existing.forEach { byKey[it.code.ifBlank { it.name }.uppercase().replace(" ", "")] = it }
        val changed = LinkedHashMap<String, Course>()
        var colour = existing.size
        for (p in list) {
            val c = changed[p.key] ?: byKey[p.key]
                ?: Course(newId(), p.code, if (p.code.isBlank()) p.name else p.name, PALETTE[(colour++ * 5) % PALETTE.size], startDay = today)
            val session = CourseSession(p.kind, p.days, p.startMin, p.endMin, p.room)
            val dup = c.sessions.any { it.kind == session.kind && it.days == session.days && it.startMin == session.startMin && it.endMin == session.endMin }
            changed[p.key] = if (dup) c else c.copy(sessions = c.sessions + session, name = c.name.ifBlank { p.name })
        }
        return changed.values.toList()
    }
}
