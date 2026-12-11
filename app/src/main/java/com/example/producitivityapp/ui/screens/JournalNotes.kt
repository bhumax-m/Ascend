package com.example.producitivityapp.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.producitivityapp.data.CheckInPrompt
import com.example.producitivityapp.data.DayEntry
import com.example.producitivityapp.data.JournalRepo
import com.example.producitivityapp.data.MOODS
import com.example.producitivityapp.data.MOOD_FACES
import com.example.producitivityapp.data.Note
import com.example.producitivityapp.data.NotesRepo
import com.example.producitivityapp.fx.Haptics
import com.example.producitivityapp.fx.Sfx
import com.example.producitivityapp.fx.SoundFx
import com.example.producitivityapp.ui.components.SystemButton
import com.example.producitivityapp.ui.components.SystemPanel
import com.example.producitivityapp.ui.theme.Abyss
import com.example.producitivityapp.ui.theme.Danger
import com.example.producitivityapp.ui.theme.Glow
import com.example.producitivityapp.ui.theme.Gold
import com.example.producitivityapp.ui.theme.Ice
import com.example.producitivityapp.ui.theme.Muted
import com.example.producitivityapp.ui.theme.Success
import com.example.producitivityapp.ui.theme.Violet
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

fun moodColor(m: Int): Color = when (m) { 1 -> Danger; 2 -> Color(0xFFFF8A3D); 3 -> Gold; 4 -> Success; else -> Violet }

// ==================================================================== the check-in

/** "How did today feel?" (or yesterday, the next morning). */
@Composable
fun CheckInDialog(prompt: CheckInPrompt, onSave: (mood: Int, note: String) -> Unit, onSkip: () -> Unit) {
    var mood by remember(prompt) { mutableIntStateOf(0) }
    var note by remember(prompt) { mutableStateOf("") }
    LaunchedEffect(prompt) { SoundFx.play(Sfx.SYSTEM_OPEN) }
    Dialog(onDismissRequest = onSkip, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.padding(20.dp).fillMaxWidth().background(Color(0xF2060B18)).border(1.dp, Glow.copy(alpha = .7f)).padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(if (prompt.late) "[ SYSTEM · MORNING LOG ]" else "[ SYSTEM · DAY COMPLETE ]", style = MaterialTheme.typography.labelSmall, color = Glow)
            Spacer(Modifier.height(10.dp))
            Text(
                if (prompt.late) "How did yesterday feel?" else "How did today feel?",
                style = MaterialTheme.typography.titleMedium.copy(shadow = Shadow(Glow, blurRadius = 14f)), color = Ice, textAlign = TextAlign.Center,
            )
            if (prompt.late) Text(
                "${LocalDate.ofEpochDay(prompt.day).format(DateTimeFormatter.ofPattern("EEEE d MMM"))} wasn't logged. It'll be marked as written this morning.",
                style = MaterialTheme.typography.labelSmall, color = Muted, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp),
            )
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (1..5).forEach { m ->
                    val on = mood == m
                    Column(
                        Modifier.weight(1f).border(if (on) 2.dp else 1.dp, moodColor(m).copy(alpha = if (on) 1f else .35f))
                            .background(moodColor(m).copy(alpha = if (on) .18f else 0f))
                            .clickable { SoundFx.play(Sfx.SELECT, gain = .6f); Haptics.tick(); mood = m }.padding(vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(MOOD_FACES[m - 1], fontSize = 22.sp)
                        Text(MOODS[m - 1].uppercase(), style = MaterialTheme.typography.labelSmall, color = if (on) Ice else Muted, maxLines = 1)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            SystemTextField(note, { note = it.take(200) }, "One line about it (optional)")
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SystemButton("Skip", { SoundFx.play(Sfx.PANEL_CLOSE); onSkip() }, Modifier.weight(1f), accent = Muted, playSound = false)
                SystemButton("Save", { SoundFx.play(Sfx.STAT_UP); onSave(mood, note) }, Modifier.weight(1.4f), enabled = mood > 0, playSound = false)
            }
        }
    }
}

// ==================================================================== notes & journal

private enum class NotesTab { NOTES, JOURNAL }

/** Notes and the journal of daily check-ins, opened from the ✎ in the top bar. */
@Composable
fun NotesPage(onClose: () -> Unit) {
    BackHandler { onClose() }
    var tab by rememberSaveable { mutableStateOf(NotesTab.NOTES) }
    var editing by remember { mutableStateOf<Note?>(null) }
    Box(Modifier.fillMaxSize().background(Abyss.copy(alpha = .98f))) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("◂ BACK", style = MaterialTheme.typography.labelLarge, color = Glow,
                    modifier = Modifier.clickable { SoundFx.play(Sfx.PANEL_CLOSE); onClose() }.padding(8.dp))
                Spacer(Modifier.weight(1f))
                Text(if (tab == NotesTab.NOTES) "NOTES" else "JOURNAL", style = MaterialTheme.typography.headlineMedium.copy(shadow = Shadow(Glow, blurRadius = 20f)), color = Glow)
                Spacer(Modifier.weight(1f))
                Spacer(Modifier.width(72.dp))
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NotesTab.entries.forEach { t -> Choice(t.name, tab == t, Glow) { tab = t } }
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (tab) {
                    NotesTab.NOTES -> NotesList { editing = it }
                    NotesTab.JOURNAL -> JournalList()
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
    editing?.let { n -> NoteEditor(n, onDismiss = { editing = null }) }
}

@Composable
private fun NotesList(onOpen: (Note) -> Unit) {
    val notes by NotesRepo.notes.collectAsState()
    var query by remember { mutableStateOf("") }
    SystemButton("+ New note", { onOpen(Note(NotesRepo.newId(), "", "")) }, Modifier.fillMaxWidth())
    if (notes.size > 3) SystemTextField(query, { query = it }, "Search notes")
    val shown = NotesRepo.sorted(notes, query)
    if (notes.isEmpty()) Text("No notes yet. Jot down ideas, formulas, plans, anything.", style = MaterialTheme.typography.labelSmall, color = Muted)
    else if (shown.isEmpty()) Text("Nothing matches \"$query\".", style = MaterialTheme.typography.labelSmall, color = Muted)
    val fmt = DateTimeFormatter.ofPattern("d MMM")
    shown.forEach { n ->
        Column(
            Modifier.fillMaxWidth().background(Glow.copy(alpha = .05f)).border(1.dp, (if (n.pinned) Gold else Glow).copy(alpha = .35f))
                .clickable { SoundFx.play(Sfx.CLICK); onOpen(n) }.padding(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text((if (n.pinned) "📌 " else "") + n.title.ifBlank { n.body.lineSequence().firstOrNull()?.take(40) ?: "Untitled" }.ifBlank { "Untitled" },
                    style = MaterialTheme.typography.labelLarge, color = Ice, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(Instant.ofEpochMilli(n.updated).atZone(ZoneId.systemDefault()).toLocalDate().format(fmt), style = MaterialTheme.typography.labelSmall, color = Muted)
            }
            if (n.body.isNotBlank() && n.title.isNotBlank()) Text(n.body, style = MaterialTheme.typography.labelSmall, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun NoteEditor(n: Note, onDismiss: () -> Unit) {
    var title by remember(n.id) { mutableStateOf(n.title) }
    var body by remember(n.id) { mutableStateOf(n.body) }
    var pinned by remember(n.id) { mutableStateOf(n.pinned) }
    var confirm by remember(n.id) { mutableStateOf(false) }
    val all by NotesRepo.notes.collectAsState()
    val exists = all.any { it.id == n.id }
    fun save() {
        if (title.isNotBlank() || body.isNotBlank()) NotesRepo.upsert(n.copy(title = title.trim(), body = body, pinned = pinned))
        SoundFx.play(Sfx.STAT_UP)
        onDismiss()
    }
    EditorPage(if (exists) "EDIT NOTE" else "NEW NOTE", Glow, valid = title.isNotBlank() || body.isNotBlank(), onDismiss = onDismiss, onSave = ::save) {
        SystemTextField(title, { title = it.take(60) }, "Title")
        OutlinedTextField(
            value = body, onValueChange = { body = it.take(20_000) },
            label = { Text("NOTE", style = MaterialTheme.typography.labelSmall) },
            minLines = 8, shape = RectangleShape,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            textStyle = MaterialTheme.typography.bodyLarge,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Glow, unfocusedBorderColor = Glow.copy(alpha = .4f), focusedLabelColor = Glow, unfocusedLabelColor = Muted,
                cursorColor = Glow, focusedTextColor = Ice, unfocusedTextColor = Ice,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Choice(if (pinned) "📌 PINNED" else "PIN TO TOP", pinned, Gold) { pinned = !pinned }
        }
        if (exists) SystemButton(if (confirm) "Tap again to delete" else "Delete note",
            { if (confirm) { SoundFx.play(Sfx.SEAL); NotesRepo.delete(n.id); onDismiss() } else confirm = true }, Modifier.fillMaxWidth(), accent = Danger)
        SystemButton("Save", ::save, Modifier.fillMaxWidth(), enabled = title.isNotBlank() || body.isNotBlank())
    }
}

@Composable
private fun JournalList() {
    val entries by JournalRepo.entries.collectAsState()
    val today = LocalDate.now().toEpochDay()
    // Log (or change) today any time, without waiting for the evening prompt.
    var logging by remember { mutableStateOf(false) }
    val todays = entries.find { it.day == today }
    SystemButton(if (todays == null) "+ Log today now" else "Change today's entry (${MOODS[todays.mood - 1]})", { logging = true }, Modifier.fillMaxWidth(), accent = Violet)
    if (logging) CheckInDialog(
        CheckInPrompt(today, late = false),
        onSave = { m, note -> JournalRepo.save(today, m, note, today); logging = false },
        onSkip = { logging = false },
    )
    SystemPanel(Modifier.fillMaxWidth(), title = "Last 4 weeks", accent = Violet, animate = false) {
        val byDay = entries.associateBy { it.day }
        // A strip of the last 28 days, oldest first, one square per day.
        (0 until 4).forEach { w ->
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                (0 until 7).forEach { d ->
                    val day = today - 27 + w * 7 + d
                    val e = byDay[day]
                    Box(Modifier.weight(1f).aspectRatio(1f).background(e?.let { moodColor(it.mood).copy(alpha = .75f) } ?: Muted.copy(alpha = .12f))
                        .border(if (day == today) 1.dp else 0.dp, if (day == today) Ice else Color.Transparent))
                }
            }
        }
        val recent = entries.filter { it.day > today - 28 }
        Text(
            if (recent.isEmpty()) "No check-ins yet. The System asks every evening."
            else "Average ${"%.1f".format(recent.map { it.mood }.average())} · ${recent.size} days logged · most common: ${MOODS[recent.groupBy { it.mood }.maxBy { it.value.size }.key - 1]}",
            style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 6.dp),
        )
    }
    entries.forEach { e -> JournalRow(e) }
}

@Composable
private fun JournalRow(e: DayEntry) {
    var confirm by remember(e.day) { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().background(moodColor(e.mood).copy(alpha = .06f)).border(1.dp, moodColor(e.mood).copy(alpha = .3f)).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(MOOD_FACES[e.mood - 1], fontSize = 24.sp, modifier = Modifier.padding(end = 10.dp))
        Column(Modifier.weight(1f)) {
            Text(LocalDate.ofEpochDay(e.day).format(DateTimeFormatter.ofPattern("EEE d MMM")).uppercase() + " · " + MOODS[e.mood - 1].uppercase(),
                style = MaterialTheme.typography.labelLarge, color = moodColor(e.mood))
            if (e.note.isNotBlank()) Text(e.note, style = MaterialTheme.typography.labelSmall, color = Ice)
            if (e.late) Text("Written the next morning", style = MaterialTheme.typography.labelSmall, color = Muted)
        }
        Text(if (confirm) "DELETE?" else "✕", style = MaterialTheme.typography.labelSmall, color = if (confirm) Danger else Muted,
            modifier = Modifier.clickable { if (confirm) JournalRepo.delete(e.day) else confirm = true }.padding(6.dp))
    }
}
