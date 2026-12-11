package com.example.producitivityapp.importer

import com.example.producitivityapp.evals.EvalBook
import com.example.producitivityapp.evals.EvalKind
import com.example.producitivityapp.evals.EvalLogic
import java.time.LocalDate
import java.time.Month
import kotlin.math.abs

/** One graded component read from a handout: "Quizzes (best 2 of 3), 20%, dates to be announced". */
data class FoundEval(
    val kind: EvalKind,
    val name: String,
    val count: Int,
    /** Marks of each one. */
    val maxEach: Float,
    val day: Long?,
    /** How many of them count (0 = all). */
    val best: Int = 0,
    /** The handout line it came from, to show next to it. */
    val source: String = "",
)

data class Handout(val code: String?, val title: String?, val evals: List<FoundEval>, val topics: List<String>) {
    val empty get() = evals.isEmpty() && topics.isEmpty()
}

/**
 * Reads a course handout's text: the evaluation scheme (components, weights, dates) and the course
 * plan (topics, in lecture order). Made for BITS-style handouts but tries to cope with any. It guesses;
 * the player checks the result before anything is saved.
 */
object HandoutParser {
    private val months = Month.entries.associateBy { it.name.take(3).lowercase() }
    private val monthRx = "(jan|feb|mar|apr|may|jun|jul|aug|sep|sept|oct|nov|dec)[a-z]*\\.?"

    fun parse(text: String, today: Long, pages: List<List<TextExtract.Run>> = emptyList()): Handout {
        val lines = text.replace('\u00a0', ' ').replace('\r', '\n').lines()
            .map { it.replace(Regex("[ ]{2,}"), " ").trim() }.filter { it.isNotBlank() }
        val code = Regex("\\b([A-Z]{2,4})\\s*([FGC])\\s*(\\d{3})\\b").find(text)?.let { "${it.groupValues[1]} ${it.groupValues[2]}${it.groupValues[3]}" }
            ?: Regex("\\b([A-Z]{2,5})\\s?-?(\\d{3,4}[A-Z]?)\\b").find(text)?.let { "${it.groupValues[1]} ${it.groupValues[2]}" }
        val title = lines.firstNotNullOfOrNull { l ->
            Regex("(?i)course\\s*(title|name)\\s*[:\\-\\t]+\\s*(.+)").find(l)?.groupValues?.get(2)?.trim()?.takeIf { it.length in 3..80 }
        }
        val evalStart = lines.indexOfFirst { Regex("(?i)evaluation\\s*(scheme|components?|plan|pattern|criteria)|components?\\s+of\\s+evaluation|assessment\\s*(scheme|plan)|grading\\s*scheme").containsMatchIn(it) }
        // Dates without a year belong to the term the handout was written for.
        val issued = issuedOn(lines)
        val evals = evals(lines, evalStart, issued ?: today, if (issued != null) 20 else 150, text)
        val topics = tableTopics(pages).ifEmpty { topics(lines, evalStart) }
        return Handout(code, title, evals, topics)
    }

    /** "Date 04-08-2026" near the top of the handout. */
    private fun issuedOn(lines: List<String>): Long? {
        val top = lines.take(25)
        val rx = Regex("(?<!\\d)(\\d{1,2})[./-](\\d{1,2})[./-](\\d{4})(?!\\d)")
        val line = top.firstOrNull { Regex("(?i)\\bdated?\\b").containsMatchIn(it) && rx.containsMatchIn(it) } ?: top.firstOrNull { rx.containsMatchIn(it) } ?: return null
        val m = rx.find(line) ?: return null
        return runCatching { LocalDate.of(m.groupValues[3].toInt(), m.groupValues[2].toInt(), m.groupValues[1].toInt()).toEpochDay() }.getOrNull()
    }

    // ---------------------------------------------------------------- evaluation scheme

    private val stop = Regex("(?i)^(\\d+\\.?\\s*)?(chamber|consultation|notices?|make.?up|academic\\s+honesty|instructor.?in.?charge|course\\s+plan|lecture\\s+plan|note\\b|grading\\s+(procedure|policy))")

    fun kindOf(s: String): EvalKind? {
        val l = s.lowercase()
        return when {
            Regex("mid[\\s-]?(sem|semester|term)|midsem|\\bmst\\b|\\bmse\\b|mid[\\s-]?exam").containsMatchIn(l) -> EvalKind.MIDSEM
            Regex("compre|comprehensive|end[\\s-]?(sem|semester|term)|final\\s+exam|\\bese\\b").containsMatchIn(l) -> EvalKind.COMPRE
            Regex("quiz").containsMatchIn(l) -> EvalKind.QUIZ
            Regex("\\blab|practical|experiment").containsMatchIn(l) -> EvalKind.LAB
            Regex("assignment|homework|\\bhw\\b|problem\\s+set").containsMatchIn(l) -> EvalKind.ASSIGNMENT
            Regex("project|term\\s+paper|mini[\\s-]?project").containsMatchIn(l) -> EvalKind.PROJECT
            Regex("seminar|viva|presentation|tutorial\\s+test|class\\s+test|surprise\\s+test|\\btest\\b").containsMatchIn(l) -> EvalKind.OTHER
            else -> null
        }
    }

    private val endOfTable = Regex("(?i)^\\s*\\*|^nc\\s+criteria|^note\\b")

    private fun evals(lines: List<String>, start: Int, base: Long, back: Int, all: String): List<FoundEval> {
        val from = if (start >= 0) start else 0
        var to = if (start >= 0) (start + 60).coerceAtMost(lines.size) else lines.size
        if (start >= 0) for (k in start + 1 until to) if (stop.containsMatchIn(lines[k])) { to = k; break }
        // Rows: a line naming a component, plus the lines after it that name none (wrapped table cells).
        val rows = ArrayList<String>()
        var k = from
        while (k < to) {
            val l = lines[k]
            val kind = kindOf(l)
            if (kind != null && !Regex("(?i)^\\s*(components?|evaluation\\s+component)\\b").containsMatchIn(l)) {
                val sb = StringBuilder(l)
                var j = k + 1
                while (j < to && j <= k + 4 && kindOf(lines[j]) == null && !Regex("(?i)^total\\b").containsMatchIn(lines[j]) && !stop.containsMatchIn(lines[j]) &&
                    !endOfTable.containsMatchIn(lines[j])) { sb.append('\t').append(lines[j]); j++ }
                rows += sb.toString()
                k = j
            } else k++
        }
        val out = ArrayList<FoundEval>()
        for (row in rows) {
            val kind = kindOf(row) ?: continue
            val day = dateIn(row, base, back)
            // Dates, times and durations out of the way, so the first number left is the marks.
            // Only spaces may sit inside a date: a tab is a column ("70 ⇥ Oct 08" is 70 marks, then a date).
            val clean = row
                .replace(Regex("(?i)\\b\\d{1,2}[./-]\\d{1,2}([./-]\\d{2,4})?\\b"), " ")
                .replace(Regex("(?i)(?<!\\d)(0?[1-9]|[12]\\d|3[01])(st|nd|rd|th)?[ ]?$monthRx([ ]*,?[ ]*\\d{4})?"), " ")
                .replace(Regex("(?i)\\b$monthRx[ ]?(0?[1-9]|[12]\\d|3[01])(st|nd|rd|th)?(?!\\d)([ ]*,?[ ]*\\d{4})?"), " ")
                .replace(Regex("\\b(FN|AN)\\d?\\b"), " ")
                .replace(Regex("(?i)\\b\\d{1,2}([:.]\\d{2})\\s*(am|pm|a\\.m\\.|p\\.m\\.)?"), " ")
                .replace(Regex("(?i)\\b\\d{1,2}\\s*(am|pm)\\b"), " ")
                .replace(Regex("(?i)\\b\\d+(\\.\\d+)?\\s*(min|mins|minutes|hrs?|hours?)\\b"), " ")
                .replace(Regex("(?i)\\b(19|20)\\d{2}\\b"), " ")
            var count = 1
            var best = 0
            bestRx.find(clean)?.let { m ->
                best = m.groupValues[1].toInt()
                count = m.groupValues[2].toIntOrNull()
                    // "best 8" with the "8 of 10 labs" written elsewhere in the handout.
                    ?: Regex("(?i)\\b0?$best\\s+(?:out\\s+)?of\\s+(?:the\\s+)?(\\d{1,2})\\s+(?:\\w+\\s+){0,2}(labs?|quizz?es|assignments|tests|experiments|components)").find(all)?.groupValues?.get(1)?.toInt()
                    ?: best
            }
            if (best == 0) {
                Regex("\\((\\d{1,2})\\)").find(clean)?.let { count = it.groupValues[1].toInt() }
                    ?: Regex("(?i)\\b(\\d{1,2})\\s*(quizzes|quizes|labs|assignments|tests|experiments)").find(clean)?.let { count = it.groupValues[1].toInt() }
                    ?: Regex("(?i)(two|three|four|five|six|eight|ten)\\s*(quizzes|quizes|labs|assignments|tests|experiments)").find(clean)?.let {
                        count = mapOf("two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "eight" to 8, "ten" to 10)[it.groupValues[1].lowercase()] ?: 1
                    }
            }
            val noCounts = clean.replace(Regex("\\(\\d{1,2}\\)"), " ").replace(bestRx, " ")
                .replace(Regex("(?i)\\b(quiz|lab|assignment|test|experiment|ec|component)[ ]?[-#]?[ ]?\\d{1,2}\\b(?![ ]*%)"), " ")
                .replace(Regex("(?i)\\b\\d{1,2}\\s*(quizzes|quizes|labs|assignments|tests|experiments)"), " ")
            val weight = Regex("(\\d{1,3}(?:\\.\\d+)?)\\s*%").find(noCounts)?.groupValues?.get(1)?.toFloatOrNull()
                ?: Regex("(?<![\\d.])(\\d{1,3}(?:\\.\\d+)?)(?![\\d.])").findAll(noCounts).mapNotNull { it.groupValues[1].toFloatOrNull() }.firstOrNull { it in 1f..300f }
            if (weight == null && day == null) continue
            count = count.coerceIn(1, 20)
            if (best >= count) best = 0
            val counted = if (best > 0) best else count
            val each = (weight ?: 0f) / counted
            // The handout's own name for it ("Theory Quiz", "Lab participation"), from the first cell.
            val own = row.substringBefore('\t').replace(Regex("\\s*\\(.*$"), "").replace(Regex("\\s*\\d.*$"), "").trim()
                .replace(Regex("(?i)quizz?es$"), "Quiz").replace(Regex("(?i)(lab|assignment|test|experiment)s$"), "$1")
            val name = when (kind) {
                EvalKind.MIDSEM -> "Mid-sem"; EvalKind.COMPRE -> "Compre"
                else -> own.takeIf { it.length in 3..30 && it.count(Char::isLetter) >= 3 }?.replaceFirstChar { it.uppercase() }
                    ?: if (kind == EvalKind.OTHER) Regex("(?i)(seminar|viva|presentation|tutorial test|class test|surprise test|test)").find(row)?.value?.replaceFirstChar { it.uppercase() } ?: "Test" else kind.label
            }
            val single = kind == EvalKind.MIDSEM || kind == EvalKind.COMPRE
            if (single && out.any { it.kind == kind }) continue
            out += FoundEval(kind, name, if (single) 1 else count, each, if (count == 1) day else null, best, row.replace('\t', ' ').take(120))
        }
        return out
    }

    /** "best 2 of 3", "(best - 08)", "best 8 out of 10". */
    private val bestRx = Regex("(?i)\\bbest\\b[^\\d\\n]{0,40}?(\\d{1,2})(?:\\s*(?:out\\s+)?of\\s+(\\d{1,2}))?")

    /**
     * The first date in [s]. With no year written, the year that puts it in the twelve months
     * starting [back] days before [base] (the handout's date, or today).
     */
    fun dateIn(s: String, base: Long, back: Int = 150): Long? {
        if (Regex("(?i)\\b(tba|to be announced|will be announced|announced (later|in class)|during (lab|class|tutorial))\\b").containsMatchIn(s) &&
            !Regex("\\d{1,2}[./-]\\d{1,2}").containsMatchIn(s)) return null
        // (where in the text, day, month, year)
        val cands = ArrayList<IntArray>()
        val notTime = "(?![ ]*(hrs?|hours?|mins?|minutes|marks|%))"
        Regex("(?i)(?<![\\d.:])(\\d{1,2})[./-](\\d{1,2})(?:[./-](\\d{2,4}))?(?![\\d:])$notTime").findAll(s).forEach { m ->
            val d = m.groupValues[1].toInt(); val mo = m.groupValues[2].toInt()
            val y = m.groupValues[3].toIntOrNull()?.let { if (it < 100) 2000 + it else it } ?: 0
            if (d in 1..31 && mo in 1..12) cands += intArrayOf(m.range.first, d, mo, y)
        }
        Regex("(?i)(?<!\\d)(\\d{1,2})(?:st|nd|rd|th)?[ ]?(?:of[ ]+)?$monthRx(?:[ ]*,?[ ]*(\\d{4}))?").findAll(s).forEach { m ->
            val d = m.groupValues[1].toInt()
            if (d in 1..31) months[m.groupValues[2].lowercase().take(3)]?.let { cands += intArrayOf(m.range.first, d, it.value, m.groupValues[3].toIntOrNull() ?: 0) }
        }
        Regex("(?i)\\b$monthRx[ ]?(\\d{1,2})(?:st|nd|rd|th)?(?!\\d)(?:[ ]*,?[ ]*(\\d{4}))?").findAll(s).forEach { m ->
            val d = m.groupValues[2].toInt()
            if (d in 1..31) months[m.groupValues[1].lowercase().take(3)]?.let { cands += intArrayOf(m.range.first, d, it.value, m.groupValues[3].toIntOrNull() ?: 0) }
        }
        val c = cands.minByOrNull { it[0] } ?: return null
        val (d, mo, y) = Triple(c[1], c[2], c[3])
        val from = base - back
        val start = LocalDate.ofEpochDay(from).year
        val years = if (y > 0) listOf(y) else listOf(start, start + 1, start + 2)
        val days = years.mapNotNull { yy -> runCatching { LocalDate.of(yy, mo, d).toEpochDay() }.getOrNull() }
        return days.firstOrNull { it >= from } ?: days.lastOrNull()
    }

    // ---------------------------------------------------------------- course plan

    private val planStart = Regex("(?i)course\\s+plan|lecture\\s+plan|lecture[\\s-]?wise|plan\\s+of\\s+study|topics\\s+to\\s+be\\s+covered|course\\s+(content|outline|schedule)|^\\s*syllabus\\b")
    private val header = Regex("(?i)lecture\\s*no|lec\\.?\\s*no|topics?\\s+to\\s+be|learning\\s+objectives?|chapter\\s+in|reference|text\\s*book|^\\s*topics?\\s*$|^\\s*(no|sl|s\\.?\\s*no)\\.?\\s*$|^\\s*module\\s*$")

    private fun topics(lines: List<String>, evalStart: Int): List<String> {
        val start = lines.indexOfFirst { planStart.containsMatchIn(it) }
        if (start < 0) return emptyList()
        var end = lines.size
        for (k in start + 1 until lines.size) {
            if (k == evalStart || Regex("(?i)evaluation\\s*(scheme|components?)|^(\\d+\\.?\\s*)?(chamber|notices?|make.?up|academic\\s+honesty)").containsMatchIn(lines[k])) { end = k; break }
        }
        val out = LinkedHashMap<String, String>()
        for (l in lines.subList(start + 1, end)) {
            if (header.containsMatchIn(l) && l.length < 80) continue
            val cells = l.split('\t').map { it.trim() }.filter { it.isNotBlank() }
            val pick = if (cells.size > 1) {
                val useful = cells.filterNot { c ->
                    Regex("^(L\\s*)?\\d{1,2}(\\s*[-–,&to]+\\s*\\d{1,2})*\\.?$").matches(c) || chapterRef(c) ||
                        Regex("(?i)^(to\\s|understand|learn|students|the student|able to)").containsMatchIn(c)
                }
                // Lecture | objectives | topics | chapter: with two text cells, the topic is the second.
                (if (useful.size >= 2) useful[1] else useful.firstOrNull()) ?: continue
            } else cells.firstOrNull() ?: continue
            var t = pick
                .replace(Regex("^(L(ec(ture)?)?\\.?\\s*)?\\d{1,2}(\\s*[-–,&]\\s*\\d{1,2}|\\s+to\\s+\\d{1,2})*[.):\\s]+"), "")
                .replace(Regex("(?i)\\s+(ch(ap(ter)?)?\\.?|t\\d|r\\d|tb\\d?|rb\\d?|sec(tion)?\\.?)\\s*[\\d., \\-–&]+.*$"), "")
                .trim().trim('-', '–', ':', ';', '.', ',').trim()
            if (t.length < 3 || t.count { it.isLetter() } < 3 || t.length > 90) continue
            if (Regex("(?i)^(mid|compre|quiz|lab|total|evaluation)").containsMatchIn(t)) continue
            if (t.length > 60) t = t.take(57).substringBeforeLast(' ') + "…"
            out.putIfAbsent(t.lowercase(), t)
            if (out.size >= 40) break
        }
        return out.values.toList()
    }

    /** Words merged into phrases: runs closer than a letter join without a space, closer than a word gap with one. */
    private class Phrase(val x: Float, val end: Float, val y: Float, val size: Float, val text: String) { val mid get() = (x + end) / 2 }

    private fun phrases(page: List<TextExtract.Run>, wordGap: Float = 1.2f): List<Phrase> {
        val out = ArrayList<Phrase>()
        val lines = ArrayList<MutableList<TextExtract.Run>>()
        for (r in page.sortedWith(compareBy({ -it.y }, { it.x }))) {
            val l = lines.lastOrNull()
            if (l != null && abs(l[0].y - r.y) <= maxOf(1.5f, minOf(l[0].size, r.size) * .4f)) l += r else lines += mutableListOf(r)
        }
        for (l in lines) {
            var cur: Phrase? = null
            for (r in l.sortedBy { it.x }) {
                val c = cur
                val gap = if (c == null) Float.MAX_VALUE else r.x - c.end
                cur = when {
                    c == null -> Phrase(r.x, r.end, r.y, r.size, r.text)
                    gap < r.size * .12f -> Phrase(c.x, r.end, c.y, c.size, c.text + r.text)
                    gap < r.size * wordGap -> Phrase(c.x, r.end, c.y, c.size, c.text + " " + r.text)
                    else -> { out += c; Phrase(r.x, r.end, r.y, r.size, r.text) }
                }
            }
            cur?.let { out += it }
        }
        return out.map { Phrase(it.x, it.end, it.y, it.size, it.text.replace(Regex("\\s+"), " ").trim()) }.filter { it.text.isNotBlank() }
    }

    /**
     * The course plan read as a table, from where each piece of text sits on the PDF page: a
     * header row with "Module" or "Topics", one row per week or lecture number in the first column.
     * Cells wrap over several lines and are centred, so each line goes to the row whose number it
     * is nearest. The Module column is used when there is one (short names), otherwise the topics.
     */
    private fun tableTopics(pages: List<List<TextExtract.Run>>): List<String> {
        val out = LinkedHashMap<String, String>()
        val moduleRx = Regex("(?i)^(module|unit|topic|title|chapter name)s?$")
        val topicsRx = Regex("(?i)^(lecture\\s+)?topics?(\\s+(to\\s+be\\s+)?covered)?$")
        for (page in pages) {
            val ps = phrases(page)
            val head = ps.firstOrNull { moduleRx.matches(it.text) } ?: ps.firstOrNull { topicsRx.matches(it.text) } ?: continue
            val tol = head.size * 1.6f
            val header = ps.filter { abs(it.y - head.y) <= tol }.sortedBy { it.mid }
            if (header.size < 2) continue
            val top = header.minOf { it.y } - 1f
            // The table ends at the next numbered heading ("5. Laboratory Plan").
            val bottom = ps.filter { it.y < top && Regex("^\\d{1,2}\\.\\s+\\p{L}").containsMatchIn(it.text) && it.x < header[1].x }.maxOfOrNull { it.y } ?: -1f
            // Single words, so a line where two cells sit close together still splits between them.
            val body = phrases(page, wordGap = 0f).filter { it.y < top && it.y > bottom }
            // Column edges: the widest strip between two header labels that no word crosses.
            val edges = header.zipWithNext { a, b ->
                val spans = body.filter { it.end > a.mid && it.x < b.mid }.map { it.x to it.end }.sortedBy { it.first }
                // Only strips with words on both sides: a short last line leaves space that isn't a column gap.
                var best = (a.mid + b.mid) / 2; var widest = 0f; var at = Float.NaN
                for ((s, e) in spans) {
                    if (!at.isNaN() && s - at > widest) { widest = s - at; best = (s + at) / 2 }
                    at = if (at.isNaN()) e else maxOf(at, e)
                }
                best
            }
            fun col(x: Float) = edges.count { x > it }
            val target = header.indexOf(head)
            val anchors = body.filter { col(it.mid) == 0 && Regex("^\\d{1,2}$").matches(it.text) }.map { it.y }
                .sortedDescending().fold(ArrayList<Float>()) { acc, y -> if (acc.isEmpty() || acc.last() - y > head.size) acc += y; acc }
            if (anchors.isEmpty()) continue
            val cells = body.filter { col(it.mid) == target }.groupBy { p -> anchors.minBy { abs(it - p.y) } }
            for (a in anchors) {
                val parts = cells[a]?.sortedWith(compareBy({ -it.y }, { it.x }))?.map { it.text } ?: continue
                var t = parts.joinToString(" ").replace(Regex("\\s+"), " ").replace(Regex("(\\w)- (\\w)"), "$1-$2").trim().trim(',', ';', '.')
                if (t.length < 3 || t.count(Char::isLetter) < 3) continue
                if (t.length > 60) t = t.take(57).substringBeforeLast(' ').trimEnd(',', ';') + "…"
                out.putIfAbsent(t.lowercase(), t)
            }
        }
        return out.values.take(40)
    }

    private fun chapterRef(c: String) = Regex("(?i)^(ch(ap(ter)?)?\\.?|t\\d|r\\d|tb\\d?|rb\\d?|sec(tion)?\\.?|pp?\\.)\\s*[\\d., \\-–&:]*$").matches(c) ||
        Regex("^[\\d., \\-–&:]+$").matches(c)

    // ---------------------------------------------------------------- saving

    /**
     * Adds what was chosen to a course. Mid-sem, compre and project are matched to ones the course
     * already has (their date and marks are filled in); quizzes, labs and the rest are only added
     * when the course has none of that kind yet. New topics go into the compre, and the first half
     * also into the mid-sem.
     */
    fun apply(b: EvalBook, courseId: Long, evals: List<FoundEval>, topics: List<String>): EvalBook {
        var book = b
        // What the course had before this import: two quizzes in one handout are both added.
        val had = EvalLogic.evalsOf(b, courseId)
        for (f in evals) {
            val single = f.kind == EvalKind.MIDSEM || f.kind == EvalKind.COMPRE || f.kind == EvalKind.PROJECT
            val same = EvalLogic.evalsOf(book, courseId).filter { it.name.equals(f.name, true) || (single && it.kind == f.kind) }
            if (f.count == 1 && same.size == 1) {
                val e = same[0]
                book = EvalLogic.upsertEval(book, e.copy(day = f.day ?: e.day, max = if (f.maxEach > 0f) f.maxEach else e.max))
            } else if (had.none { it.kind == f.kind } && EvalLogic.evalsOf(book, courseId).none { it.name.startsWith(f.name, true) && it.kind == f.kind }) {
                val before = book.nextId
                book = EvalLogic.addComponents(book, courseId, f.name, f.kind, f.count, if (f.maxEach > 0f) f.maxEach else 10f, f.best)
                if (f.day != null && f.count == 1) book.evals.find { it.id == before }?.let { book = EvalLogic.upsertEval(book, it.copy(day = f.day)) }
            }
        }
        val have = EvalLogic.topicsOf(book, courseId).map { it.name.lowercase() }.toSet()
        val added = ArrayList<Long>()
        topics.filter { it.isNotBlank() && it.lowercase() !in have }.forEach { t ->
            book = EvalLogic.addTopic(book, courseId, t)
            added += book.nextId - 1
        }
        if (added.isNotEmpty()) {
            val evs = EvalLogic.evalsOf(book, courseId)
            evs.firstOrNull { it.kind == EvalKind.COMPRE }?.let { c -> book = EvalLogic.upsertEval(book, c.copy(topicIds = (c.topicIds + added).distinct())) }
            evs.firstOrNull { it.kind == EvalKind.MIDSEM }?.let { m ->
                val half = added.take((added.size + 1) / 2)
                book = EvalLogic.upsertEval(book, m.copy(topicIds = (m.topicIds + half).distinct()))
            }
        }
        return book
    }
}
