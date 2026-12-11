package com.example.producitivityapp.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.producitivityapp.evals.EvalBook
import com.example.producitivityapp.evals.EvalKind
import com.example.producitivityapp.evals.EvalLogic
import com.example.producitivityapp.fx.Sfx
import com.example.producitivityapp.fx.SoundFx
import com.example.producitivityapp.importer.ClassListParser
import com.example.producitivityapp.importer.FoundEval
import com.example.producitivityapp.importer.Handout
import com.example.producitivityapp.importer.HandoutParser
import com.example.producitivityapp.importer.TextExtract
import com.example.producitivityapp.schedule.Course
import com.example.producitivityapp.ui.components.SystemButton
import com.example.producitivityapp.ui.components.SystemPanel
import com.example.producitivityapp.ui.theme.Danger
import com.example.producitivityapp.ui.theme.Glow
import com.example.producitivityapp.ui.theme.Gold
import com.example.producitivityapp.ui.theme.Ice
import com.example.producitivityapp.ui.theme.Muted
import com.example.producitivityapp.ui.theme.Success
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val dateFmt = DateTimeFormatter.ofPattern("EEE d MMM")
private fun num(x: Float) = EvalLogic.fmt(x)

private val HANDOUT_TYPES = arrayOf("application/pdf", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "text/plain")

/** What was read from a handout file: its text, and for a PDF where each piece of it sits on the page. */
internal class HandoutFile(val text: String, val pages: List<List<TextExtract.Run>> = emptyList())

/** A button that opens the file picker for a handout. [onPicked] gets what was read from it (empty text if nothing). */
@Composable
internal fun HandoutPickButton(label: String, accent: Color, modifier: Modifier = Modifier, onPicked: (HandoutFile) -> Unit) {
    val context = LocalContext.current
    var uri by remember { mutableStateOf<Uri?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri = it }
    LaunchedEffect(uri) {
        val u = uri ?: return@LaunchedEffect
        val file = withContext(Dispatchers.IO) {
            runCatching { context.contentResolver.openInputStream(u)?.use { s -> s.readBytes() } }.getOrNull()?.let { b -> HandoutFile(TextExtract.fromBytes(b), TextExtract.pages(b)) }
        } ?: HandoutFile("")
        uri = null
        onPicked(file)
    }
    SystemButton(label, { SoundFx.play(Sfx.CLICK); runCatching { launcher.launch(HANDOUT_TYPES) } }, modifier, accent = accent)
}

/**
 * What was read from a handout, for the player to check: components with marks and dates, and the
 * syllabus topics. Nothing is saved until they tap Add.
 */
@Composable
internal fun HandoutReview(
    file: HandoutFile,
    courses: List<Course>,
    book: EvalBook,
    preselect: Long?,
    today: Long,
    onEdit: ((EvalBook) -> EvalBook) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var source by remember { mutableStateOf(file.text) }
    var pasted by remember { mutableStateOf("") }
    val h: Handout = remember(source) { HandoutParser.parse(source, today, if (source == file.text) file.pages else emptyList()) }
    val matched = remember(h) { courses.firstOrNull { c -> h.code != null && c.code.replace(" ", "").equals(h.code.replace(" ", ""), true) }?.id }
    var courseId by remember(h) { mutableStateOf(preselect ?: matched ?: courses.singleOrNull()?.id) }
    var evals by remember(h) { mutableStateOf(h.evals.map { it to true }) }
    var topics by remember(h) { mutableStateOf(h.topics.map { it to true }) }
    val course = courses.find { it.id == courseId }
    val accent = course?.let { Color(it.argb) } ?: Gold
    val chosen = evals.count { it.second } + topics.count { it.second }
    var replace by remember { mutableStateOf(false) }
    fun save() {
        val id = courseId ?: return
        val es = evals.filter { it.second }.map { it.first }
        val ts = topics.filter { it.second }.map { it.first }
        val clear = replace
        onEdit { b ->
            // Replacing: the course's old components go first (with any marks in them).
            val start = if (clear) EvalLogic.evalsOf(b, id).fold(b) { acc, e -> EvalLogic.deleteEval(acc, e.id) } else b
            HandoutParser.apply(start, id, es, ts)
        }
        SoundFx.play(Sfx.GATE_OPEN)
        onDismiss()
    }
    EditorPage("FROM HANDOUT", accent, valid = courseId != null && chosen > 0, onDismiss = onDismiss, onSave = ::save) {
        if (source.isBlank() || h.empty) {
            SystemPanel(Modifier.fillMaxWidth(), title = "Nothing found", accent = Danger, animate = false) {
                Text(
                    if (source.isBlank()) "No text could be read from that file. Scanned handouts and photos have no text in them; try the PDF from the course page, or paste the text below."
                    else "The handout's text was read, but no evaluation scheme or course plan was recognised. Paste the part with the evaluation table and the lecture plan below.",
                    style = MaterialTheme.typography.labelLarge, color = Ice,
                )
                Spacer(Modifier.height(10.dp))
                SystemTextField(pasted, { pasted = it }, "Paste handout text", minLines = 6)
                Spacer(Modifier.height(8.dp))
                SystemButton("Read this text", { source = pasted }, Modifier.fillMaxWidth(), enabled = pasted.isNotBlank(), accent = Gold)
            }
            return@EditorPage
        }
        SystemPanel(Modifier.fillMaxWidth(), title = "Course", accent = accent, animate = false) {
            if (h.code != null || h.title != null) Text("Handout for ${listOfNotNull(h.code, h.title).joinToString(" · ")}", style = MaterialTheme.typography.labelSmall, color = Muted)
            if (courses.isEmpty()) Text("Add the course in the COURSES tab first.", style = MaterialTheme.typography.labelLarge, color = Danger)
            courses.chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { c -> Choice(c.displayName.uppercase(), c.id == courseId, Color(c.argb)) { courseId = c.id } }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            if (courseId == null && courses.isNotEmpty()) Text("Pick which course this handout is for.", style = MaterialTheme.typography.labelSmall, color = Gold, modifier = Modifier.padding(top = 6.dp))
        }

        SystemPanel(Modifier.fillMaxWidth(), title = "Evaluation · ${evals.count { it.second }} of ${evals.size}", accent = accent, animate = false) {
            if (evals.isEmpty()) Text("No components found. You can add them in the course's COMPONENTS tab.", style = MaterialTheme.typography.labelSmall, color = Muted)
            else Text("Untick anything wrong. Tap a date to change it.", style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(bottom = 4.dp))
            evals.forEachIndexed { i, (f, on) ->
                FoundRow(f, on, accent,
                    onToggle = { evals = evals.toMutableList().also { it[i] = f to !on } },
                    onDate = { pickDate(context, f.day ?: today) { d -> evals = evals.toMutableList().also { it[i] = f.copy(day = d) to on } } },
                    onMarks = { m -> evals = evals.toMutableList().also { it[i] = f.copy(maxEach = m) to on } })
            }
            val total = evals.filter { it.second }.sumOf { (f, _) -> (f.maxEach * (if (f.best > 0) f.best else f.count)).toDouble() }
            if (evals.isNotEmpty()) Text("Total: ${num(total.toFloat())} marks. Check it matches the handout.",
                style = MaterialTheme.typography.labelSmall, color = Success, modifier = Modifier.padding(top = 6.dp))
            course?.let { c ->
                val has = EvalLogic.evalsOf(book, c.id)
                if (has.isNotEmpty()) {
                    Text(
                        if (replace) "${c.displayName}'s ${has.size} components will be deleted and replaced by these. Marks already entered in them are lost."
                        else "${c.displayName} already has ${has.size} components: ones with the same name get these dates and marks; kinds it already has (like quizzes) are kept as they are.",
                        style = MaterialTheme.typography.labelSmall, color = if (replace) Danger else Muted, modifier = Modifier.padding(top = 6.dp),
                    )
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Choice("KEEP THEM", !replace, accent) { replace = false }
                        Choice("REPLACE THEM", replace, Danger) { replace = true }
                    }
                }
            }
        }

        SystemPanel(Modifier.fillMaxWidth(), title = "Syllabus · ${topics.count { it.second }} of ${topics.size}", accent = accent, animate = false) {
            if (topics.isEmpty()) Text("No course plan found. Add topics in the course's TOPICS tab.", style = MaterialTheme.typography.labelSmall, color = Muted)
            else Text("In lecture order. The compre gets all of them, the mid-sem the first half. Rename them later in TOPICS.", style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(bottom = 4.dp))
            topics.forEachIndexed { i, (t, on) ->
                Row(Modifier.fillMaxWidth().clickable { topics = topics.toMutableList().also { it[i] = t to !on } }.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (on) "☑" else "☐", color = if (on) accent else Muted, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.width(8.dp))
                    Text(t, style = MaterialTheme.typography.labelLarge, color = if (on) Ice else Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        SystemButton(if (course != null) "Add $chosen to ${course.displayName}" else "Pick a course first", ::save, Modifier.fillMaxWidth(), enabled = courseId != null && chosen > 0, accent = accent)
    }
}

@Composable
private fun FoundRow(f: FoundEval, on: Boolean, accent: Color, onToggle: () -> Unit, onDate: () -> Unit, onMarks: (Float) -> Unit) {
    var marks by remember(f.kind, f.name) { mutableStateOf(num(f.maxEach)) }
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).border(1.dp, accent.copy(alpha = if (on) .55f else .15f)).padding(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable(onClick = onToggle)) {
            Text(if (on) "☑" else "☐", color = if (on) accent else Muted, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    (if (f.count > 1) "${f.count} × ${f.name}" else f.name) + if (f.best > 0) " · best ${f.best}" else "",
                    style = MaterialTheme.typography.labelLarge, color = if (on) Ice else Muted,
                )
                if (f.source.isNotBlank()) Text("“${f.source}”", style = MaterialTheme.typography.labelSmall, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (on) Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
            Box(Modifier.weight(1f)) {
                SystemTextField(marks, { v -> marks = v.take(6); v.replace(',', '.').toFloatOrNull()?.takeIf { it > 0f }?.let(onMarks) }, if (f.count > 1) "Marks each" else "Marks", KeyboardType.Decimal)
            }
            if (f.count == 1 || f.day != null) PickerField("DATE", f.day?.let { LocalDate.ofEpochDay(it).format(dateFmt) } ?: "Not given", Modifier.weight(1f), onDate)
            else Text("Dates later,\none by one", style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.weight(1f).padding(bottom = 8.dp))
        }
    }
}

// ==================================================================== pasted class list

/** Paste a class list; it is read as you type, and Add puts the classes in the timetable. */
@Composable
internal fun PasteClassesPage(courses: List<Course>, today: Long, newId: () -> Long, onSave: (List<Course>) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf("") }
    var hourIdx by remember { mutableIntStateOf(1) }
    val hourStarts = listOf(7 * 60 + 30, 8 * 60, 9 * 60)
    val list = remember(text, hourIdx) { ClassListParser.parse(text, hourStarts[hourIdx]) }
    fun save() {
        if (list.classes.isEmpty()) return
        var next = newId()
        onSave(ClassListParser.merge(courses, list.classes, today) { next++ })
        SoundFx.play(Sfx.GATE_OPEN)
        onDismiss()
    }
    EditorPage("PASTE CLASSES", Glow, valid = list.classes.isNotEmpty(), onDismiss = onDismiss, onSave = ::save) {
        SystemPanel(Modifier.fillMaxWidth(), title = "Your class list", accent = Glow, animate = false) {
            Text("One class per line, in any order. For example:", style = MaterialTheme.typography.labelSmall, color = Muted)
            listOf("CS F211 L1 MWF 9:00-9:50 F102", "MATH F111 T2 Th 1", "Physics lab, Tuesday 2pm-4pm, room 2201").forEach {
                Text("  $it", style = MaterialTheme.typography.labelSmall, color = Ice)
            }
            Spacer(Modifier.height(8.dp))
            SystemTextField(text, { text = it }, "Paste here", minLines = 6)
            Text("BARE HOUR NUMBERS (\"Th 1\") START AT", style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 10.dp))
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                hourStarts.forEachIndexed { i, m -> Choice("HOUR 1 = ${t(m)}", i == hourIdx, Glow) { hourIdx = i } }
            }
        }
        if (text.isNotBlank()) SystemPanel(Modifier.fillMaxWidth(), title = "Read · ${list.classes.size} class${if (list.classes.size == 1) "" else "es"}", accent = Success, animate = false) {
            list.classes.groupBy { it.key }.forEach { (_, cs) ->
                val first = cs.first()
                val existing = courses.any { it.code.ifBlank { it.name }.uppercase().replace(" ", "") == first.key }
                Text(first.code.ifBlank { first.name } + if (existing) "  · joins your course" else "  · new course", style = MaterialTheme.typography.labelLarge, color = Ice, modifier = Modifier.padding(top = 6.dp))
                cs.forEach { p ->
                    Text("   ${p.kind.short}  ${p.days.sorted().joinToString(" ") { dayShort(it) }}  ${t(p.startMin)}–${t(p.endMin)}" + if (p.room.isNotBlank()) "  · ${p.room}" else "",
                        style = MaterialTheme.typography.labelSmall, color = Muted)
                }
            }
            if (list.unread.isNotEmpty()) {
                Text("Couldn't read (needs a day and a time):", style = MaterialTheme.typography.labelSmall, color = Danger, modifier = Modifier.padding(top = 10.dp))
                list.unread.take(10).forEach { Text("   $it", style = MaterialTheme.typography.labelSmall, color = Danger.copy(alpha = .8f), maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
        SystemButton("Add ${list.classes.size} to timetable", ::save, Modifier.fillMaxWidth(), enabled = list.classes.isNotEmpty(), accent = Success)
        Text("Classes go into courses with the same code; each course can be edited after.", style = MaterialTheme.typography.labelSmall, color = Muted)
    }
}
