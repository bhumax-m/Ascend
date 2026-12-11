package com.example.producitivityapp

import com.example.producitivityapp.evals.EvalBook
import com.example.producitivityapp.evals.EvalKind
import com.example.producitivityapp.evals.EvalLogic
import com.example.producitivityapp.importer.ClassListParser
import com.example.producitivityapp.importer.HandoutParser
import com.example.producitivityapp.importer.TextExtract
import com.example.producitivityapp.schedule.ClassKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ImportTest {
    private val today = LocalDate.of(2027, 1, 10).toEpochDay()

    private val handout = """
        BIRLA INSTITUTE OF TECHNOLOGY AND SCIENCE, Pilani
        Course No. : CS F211
        Course Title : Data Structures and Algorithms
        Course Plan:
        Lecture No.	Learning Objectives	Topics to be covered	Chapter in the Text Book
        1-2	To understand complexity	Asymptotic analysis	T1: 3.1-3.3
        3-5	To learn sorting	Sorting: merge sort and quicksort	T1: 2.3, 7
        6-8	Study	Heaps and priority queues	T1: 6
        9-10	To understand hashing	Hash tables	T1: 11
        Evaluation Scheme:
        Component	Duration	Weightage (%)	Date & Time	Nature of Component
        Quizzes (best 2 of 3)	20 min	20	To be announced	Closed Book
        Mid-Semester Test	90 Min.	30	12/03 - 9.30 - 11.00AM	Closed Book
        Lab Test	2 hours	10	During lab	Open Book
        Comprehensive Examination	3 Hours	40	07/05 FN	Partly Open
        Chamber Consultation Hour: To be announced in the class.
    """.trimIndent()

    @Test fun readsTheEvaluationSchemeAndThePlan() {
        val h = HandoutParser.parse(handout, today)
        assertEquals("CS F211", h.code)
        assertEquals("Data Structures and Algorithms", h.title)
        val byKind = h.evals.associateBy { it.kind }
        assertEquals(setOf(EvalKind.QUIZ, EvalKind.MIDSEM, EvalKind.LAB, EvalKind.COMPRE), byKind.keys)
        byKind.getValue(EvalKind.QUIZ).let { assertEquals(3, it.count); assertEquals(2, it.best); assertEquals(10f, it.maxEach); assertNull(it.day) }
        byKind.getValue(EvalKind.MIDSEM).let { assertEquals(30f, it.maxEach); assertEquals(LocalDate.of(2027, 3, 12).toEpochDay(), it.day) }
        byKind.getValue(EvalKind.LAB).let { assertEquals(10f, it.maxEach); assertNull(it.day) }
        byKind.getValue(EvalKind.COMPRE).let { assertEquals(40f, it.maxEach); assertEquals(LocalDate.of(2027, 5, 7).toEpochDay(), it.day) }
        assertEquals(listOf("Asymptotic analysis", "Sorting: merge sort and quicksort", "Heaps and priority queues", "Hash tables"), h.topics)
    }

    @Test fun datesInWordsAndTheNearestYear() {
        assertEquals(LocalDate.of(2027, 3, 4).toEpochDay(), HandoutParser.dateIn("Mid-sem on 4th March", today))
        assertEquals(LocalDate.of(2027, 4, 28).toEpochDay(), HandoutParser.dateIn("Compre: Apr 28, FN", today))
        assertEquals(LocalDate.of(2026, 12, 2).toEpochDay(), HandoutParser.dateIn("Quiz 02/12/2026", today))
        assertNull(HandoutParser.dateIn("To be announced", today))
    }

    @Test fun savingFillsTheCourseAndLinksTopics() {
        val h = HandoutParser.parse(handout, today)
        val b = HandoutParser.apply(EvalBook(), 7, h.evals, h.topics)
        val evals = EvalLogic.evalsOf(b, 7)
        assertEquals(6, evals.size) // 3 quizzes, mid-sem, lab, compre
        assertEquals(2, b.groups.single().keep)
        val mid = evals.single { it.kind == EvalKind.MIDSEM }
        val compre = evals.single { it.kind == EvalKind.COMPRE }
        assertEquals(LocalDate.of(2027, 3, 12).toEpochDay(), mid.day)
        assertEquals(4, compre.topicIds.size)
        assertEquals(2, mid.topicIds.size)
        assertEquals(100f, EvalLogic.standing(b, 7).total)
        // A second import only fills in dates; nothing is doubled.
        val again = HandoutParser.apply(b, 7, h.evals, h.topics)
        assertEquals(6, EvalLogic.evalsOf(again, 7).size)
        assertEquals(4, EvalLogic.topicsOf(again, 7).size)
    }

    /** The evaluation table of a real handout as the PDF reader gives it: marks and dates in separate columns. */
    @Test fun readsAMarksOutOf300Scheme() {
        val text = """
            Semester 2026-27
            Course Handout Part II
            Date 04-08-2026
            Course No. 	 : CS U111
            5. Laboratory Plan: All labs starting from Lab 4 to Lab 13 will be evaluative. Two lab sessions
            are included as buffer in the schedule to accommodate up to two absences; therefore, the 8 of 10
            evaluative labs will be considered for grading.
            7. Evaluation Scheme
            Components	Duration	Marks Data and Time	Nature of component
            (Closed Book/ Open
            Book)
            Theory Quiz	40-45 mins	30	27 Sept	Closed book
            Mid-Semester Test 90 min	70	Oct 08 AN2	Closed Book
            Comprehensive	3 hrs	100	Dec 02 AN	* Open/Closed Book
            Examination
            Programming Quiz 1-2 hrs	73	Nov 15	Open-book (Limited to material
            uploaded on the exam portal).
            Lab participation	2 hrs every week 27 (best -	Continuous assessment
            08)
            * Textbooks, Printout of Lecture slides
            NC Criteria: NC will be awarded if the total score out of 300 is 30 or less.
            8. Consultation Hours: We encourage students to meet during consultation hours.
        """.trimIndent()
        // Imported late in the term: the dates still belong to the handout's term.
        val h = HandoutParser.parse(text, LocalDate.of(2026, 11, 30).toEpochDay())
        fun d(m: Int, day: Int) = LocalDate.of(2026, m, day).toEpochDay()
        val e = h.evals.associateBy { it.name }
        assertEquals(listOf("Theory Quiz", "Mid-sem", "Compre", "Programming Quiz", "Lab participation"), h.evals.map { it.name })
        assertEquals(30f, e.getValue("Theory Quiz").maxEach); assertEquals(d(9, 27), e.getValue("Theory Quiz").day)
        assertEquals(70f, e.getValue("Mid-sem").maxEach); assertEquals(d(10, 8), e.getValue("Mid-sem").day)
        assertEquals(100f, e.getValue("Compre").maxEach); assertEquals(d(12, 2), e.getValue("Compre").day)
        assertEquals(73f, e.getValue("Programming Quiz").maxEach); assertEquals(d(11, 15), e.getValue("Programming Quiz").day)
        e.getValue("Lab participation").let { assertEquals(10, it.count); assertEquals(8, it.best); assertEquals(27f, it.maxEach * it.best, .001f) }
        // Both quizzes are saved, and the course adds up to 300.
        val b = HandoutParser.apply(EvalBook(), 3, h.evals, emptyList())
        assertEquals(2, EvalLogic.evalsOf(b, 3).count { it.kind == EvalKind.QUIZ })
        assertEquals(300f, EvalLogic.standing(b, 3).total, .01f)
    }

    /** A course plan table where cells wrap over several lines, centred on the week number. */
    @Test fun readsTheCoursePlanByColumn() {
        fun r(x: Float, y: Float, text: String) = TextExtract.Run(x, y, x + text.length * 4.6f, 9f, text)
        val page = listOf(
            r(59f, 532f, "Week"), r(96f, 532f, "Lec."), r(149f, 532f, "Module"), r(278f, 532f, "Lecture"), r(318f, 532f, "Topics"), r(424f, 532f, "Ref."),
            r(219f, 500f, "Basic"), r(249f, 500f, "model"),
            r(125f, 486f, "Computational"), r(219f, 486f, "processing,"),
            r(70f, 478f, "1"), r(105f, 478f, "3"), r(135f, 478f, "Thinking"), r(219f, 478f, "decomposition,"), r(424f, 478f, "T1:"),
            r(128f, 471f, "Foundations"), r(219f, 471f, "recognition."),
            r(125f, 420f, "Algorithm"), r(170f, 420f, "Design"), r(219f, 420f, "refinement,"),
            r(70f, 413f, "2"), r(105f, 413f, "3"), r(150f, 413f, "and"), r(219f, 413f, "verification;"),
            r(125f, 405f, "Representation"), r(219f, 405f, "Pseudocode,"),
            r(219f, 398f, "Mermaid"),
            r(66f, 360f, "5."), r(78f, 360f, "Laboratory"), r(130f, 360f, "Plan:"),
            r(84f, 340f, "1."), r(96f, 340f, "Introduction"),
        )
        val h = HandoutParser.parse("4. Course Plan:", today, listOf(page))
        assertEquals(listOf("Computational Thinking Foundations", "Algorithm Design and Representation"), h.topics)
    }

    @Test fun readsATypedPdf() {
        val content = """
            BT /F1 12 Tf 72 700 Td (Evaluation Scheme:) Tj ET
            BT /F1 10 Tf 72 680 Td (Mid-Semester Test) Tj 200 0 Td (90 Min) Tj 100 0 Td (30%) Tj 60 0 Td (12/03 FN) Tj ET
            BT /F1 10 Tf 72 664 Td [(Compre)-250(hensive)] TJ ET
        """.trimIndent()
        val text = TextExtract.fromBytes(pdf(content, font = "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>"))
        val lines = text.lines().filter { it.isNotBlank() }
        assertEquals("Evaluation Scheme:", lines[0])
        assertEquals(listOf("Mid-Semester Test", "90 Min", "30%", "12/03 FN"), lines[1].split('\t'))
        assertEquals("Compre hensive", lines[2])
    }

    @Test fun readsAPdfWithUnicodeMappedFonts() {
        val cmap = "/CIDInit /ProcSet findresource begin 12 dict begin begincmap 1 begincodespacerange <0000> <FFFF> endcodespacerange " +
            "2 beginbfchar <0001> <0048> <0002> <0069> endbfchar 1 beginbfrange <0003> <0005> <0041> endbfrange endcmap end end"
        val text = TextExtract.fromBytes(pdf("BT /F1 11 Tf 50 500 Td <000100020003> Tj ET", font = "<< /Type /Font /Subtype /Type0 /BaseFont /X /ToUnicode 6 0 R >>", extra = cmap))
        assertEquals("HiA", text.trim())
    }

    @Test fun readsAWordFile() {
        val xml = """<w:document><w:body><w:p><w:r><w:t>Evaluation Scheme</w:t></w:r></w:p>
            <w:tbl><w:tr><w:tc><w:p><w:r><w:t>Mid-sem</w:t></w:r></w:p></w:tc><w:tc><w:p><w:r><w:t>30</w:t></w:r></w:p></w:tc></w:tr></w:tbl></w:body></w:document>"""
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z -> z.putNextEntry(ZipEntry("word/document.xml")); z.write(xml.toByteArray()); z.closeEntry() }
        val lines = TextExtract.fromBytes(out.toByteArray()).lines().map { it.trim() }.filter { it.isNotBlank() }
        assertEquals("Evaluation Scheme", lines[0])
        assertEquals(listOf("Mid-sem", "30"), lines[1].split('\t').filter { it.isNotBlank() })
    }

    @Test fun readsPastedClasses() {
        val list = ClassListParser.parse(
            """
            CS F211 L1 MWF 9:00-9:50 F102
            MATH F111 T2 Th 1
            Physics lab, Tuesday 2pm-4pm, room 2201
            BIO F110 P3 W 7 8
            hello world
            CS F211 T4 S 10:00-10:50
            """.trimIndent(),
        )
        assertEquals(listOf("hello world"), list.unread)
        val (a, b, c, d) = list.classes
        assertEquals("CS F211", a.code); assertEquals(ClassKind.LECTURE, a.kind); assertEquals(setOf(1, 3, 5), a.days)
        assertEquals(9 * 60, a.startMin); assertEquals(9 * 60 + 50, a.endMin); assertEquals("F102", a.room)
        assertEquals(ClassKind.TUTORIAL, b.kind); assertEquals(setOf(4), b.days); assertEquals(8 * 60, b.startMin); assertEquals(8 * 60 + 50, b.endMin)
        assertEquals("Physics", c.name); assertEquals(ClassKind.LAB, c.kind); assertEquals(setOf(2), c.days)
        assertEquals(14 * 60, c.startMin); assertEquals(16 * 60, c.endMin); assertEquals("2201", c.room)
        assertEquals(ClassKind.LAB, d.kind); assertEquals(14 * 60, d.startMin); assertEquals(15 * 60 + 50, d.endMin)
        var id = 10L
        val courses = ClassListParser.merge(emptyList(), list.classes, today) { id++ }
        assertEquals(4, courses.size)
        assertEquals(2, courses.single { it.code == "CS F211" }.sessions.size)
        // Pasting the same list again adds nothing new.
        val again = ClassListParser.merge(courses, list.classes, today) { id++ }
        assertTrue(again.all { c2 -> c2.sessions.size == courses.single { it.id == c2.id }.sessions.size })
    }

    /** A minimal PDF: one page, font F1, the given content stream (compressed). */
    private fun pdf(content: String, font: String, extra: String? = null): ByteArray {
        val raw = content.toByteArray(Charsets.ISO_8859_1)
        val def = Deflater().apply { setInput(raw); finish() }
        val buf = ByteArray(raw.size + 200)
        val n = def.deflate(buf)
        val z = buf.copyOf(n)
        val out = ByteArrayOutputStream()
        fun w(s: String) = out.write(s.toByteArray(Charsets.ISO_8859_1))
        w("%PDF-1.4\n")
        w("1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj\n")
        w("2 0 obj << /Type /Pages /Kids [3 0 R] /Count 1 >> endobj\n")
        w("3 0 obj << /Type /Page /Parent 2 0 R /Resources << /Font << /F1 5 0 R >> >> /Contents 4 0 R >> endobj\n")
        w("4 0 obj << /Length ${z.size} /Filter /FlateDecode >>\nstream\n"); out.write(z); w("\nendstream\nendobj\n")
        w("5 0 obj $font endobj\n")
        if (extra != null) w("6 0 obj << /Length ${extra.length} >>\nstream\n$extra\nendstream\nendobj\n")
        w("trailer << /Root 1 0 R >>\n%%EOF")
        return out.toByteArray()
    }
}
