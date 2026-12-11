package com.example.producitivityapp.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusRequester
import com.example.producitivityapp.data.Category
import com.example.producitivityapp.data.Difficulty
import com.example.producitivityapp.data.Quest
import com.example.producitivityapp.data.RaidMode
import com.example.producitivityapp.data.Suggestion
import com.example.producitivityapp.fx.Sfx
import com.example.producitivityapp.fx.SoundFx
import com.example.producitivityapp.ui.components.SystemButton
import com.example.producitivityapp.ui.components.SystemDialog
import com.example.producitivityapp.ui.components.SystemPanel
import com.example.producitivityapp.ui.components.XpBar
import com.example.producitivityapp.ui.theme.Danger
import com.example.producitivityapp.ui.theme.Glow
import com.example.producitivityapp.ui.theme.Gold
import com.example.producitivityapp.ui.theme.Ice
import com.example.producitivityapp.ui.theme.Muted
import com.example.producitivityapp.ui.theme.Success
import com.example.producitivityapp.ui.theme.Violet
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

fun gradeColor(d: Difficulty) = when (d) {
    Difficulty.E -> Muted
    Difficulty.D -> Success
    Difficulty.C -> Glow
    Difficulty.B -> Violet
    Difficulty.A -> Gold
    Difficulty.S -> Danger
}

/** The dungeon board: daily quest dungeons plus one-off gates. Clearing one = raiding it. */
@Composable
fun QuestsScreen(
    quests: List<Quest>,
    suggestions: List<Suggestion>,
    onRaid: (Long) -> Unit,
    onFocusRaid: (Quest, RaidMode, Int) -> Unit,
    onDelete: (Long) -> Unit,
    onEdit: (Long, String, com.example.producitivityapp.data.Stat, Difficulty, Boolean) -> Unit,
    onRevert: (Long) -> Unit,
    onAdd: () -> Unit,
    onAcceptSuggestion: (Suggestion) -> Unit,
    onAcceptEdited: (Suggestion, String, com.example.producitivityapp.data.Stat, Difficulty, Boolean) -> Unit,
    onRerollSuggestions: () -> Unit,
    onDayChanged: () -> Unit,
    today: Long,
    onSnooze: (Long, Boolean) -> Unit,
    onQuickAdd: (com.example.producitivityapp.data.QuickAdd.Parsed) -> Unit,
    modifier: Modifier = Modifier,
) {
    var pendingDelete by remember { mutableStateOf<Quest?>(null) }
    var choosingFocus by remember { mutableStateOf<Quest?>(null) }
    var customising by remember { mutableStateOf<Suggestion?>(null) }
    val openFocus: (Quest) -> Unit = { choosingFocus = it }
    val raidNow: (Long) -> Unit = { id -> SoundFx.play(Sfx.SHING); onRaid(id) }
    val snoozeNow: (Long) -> Unit = { id -> SoundFx.play(Sfx.WHOOSH); onSnooze(id, true) }
    val dailies = quests.filter { it.daily }
    val side = quests.filter { !it.daily && !it.snoozed(today) }.sortedBy { it.done }
    val snoozed = quests.filter { it.snoozed(today) }

    Column(
        modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        val done = dailies.count { it.done }
        val allDone = dailies.isNotEmpty() && done == dailies.size
        SystemPanel(Modifier.fillMaxWidth(), title = "Daily Quest", accent = if (allDone) Success else Glow) {
            Text("Training Regimen", style = MaterialTheme.typography.titleMedium, color = Ice)
            Spacer(Modifier.height(4.dp))
            Countdown(onDayChanged)
            Spacer(Modifier.height(10.dp))
            XpBar(if (dailies.isEmpty()) 0f else done / dailies.size.toFloat(), accent = if (allDone) Success else Glow)
            Text(
                "$done / ${dailies.size} dungeons cleared",
                style = MaterialTheme.typography.labelSmall,
                color = Muted,
                modifier = Modifier.align(Alignment.End).padding(top = 4.dp),
            )
            Spacer(Modifier.height(8.dp))
            if (dailies.isEmpty()) Text("No daily dungeons. Open one to begin training.", color = Muted)
            dailies.forEach { q ->
                SwipeRow(q.done, canSnooze = false, onRight = { raidNow(q.id) }, onLeft = {}) {
                    DungeonRow(q, raidNow, openFocus, onEdit = { pendingDelete = q })
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                if (allDone) "All goals met. Reward granted."
                else "WARNING: Leaving a daily dungeon unraided at midnight will result in a penalty.",
                style = MaterialTheme.typography.labelSmall,
                color = if (allDone) Success else Danger,
            )
        }

        SystemPanel(Modifier.fillMaxWidth(), title = "Active Gates", appearDelayMs = 140) {
            if (side.isEmpty()) Text("No gates open. Turn a task into a dungeon, or accept a suggestion below.", color = Muted)
            side.forEach { q ->
                SwipeRow(q.done, canSnooze = !q.done, onRight = { raidNow(q.id) }, onLeft = { snoozeNow(q.id) }) {
                    DungeonRow(q, raidNow, openFocus, onEdit = { pendingDelete = q })
                }
            }
            if (snoozed.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text("SNOOZED", style = MaterialTheme.typography.labelSmall, color = Muted)
                snoozed.forEach { q ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("☾ ${q.title}", style = MaterialTheme.typography.labelLarge, color = Muted, modifier = Modifier.weight(1f))
                        Text(
                            if (q.snoozedUntil == today + 1) "tomorrow" else LocalDate.ofEpochDay(q.snoozedUntil).format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM")),
                            style = MaterialTheme.typography.labelSmall, color = Muted,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "WAKE", style = MaterialTheme.typography.labelSmall, color = Glow,
                            modifier = Modifier.combinedClickable(onClick = { SoundFx.play(Sfx.GATE_OPEN); onSnooze(q.id, false) }).padding(4.dp),
                        )
                    }
                }
            }
            Text("Swipe right to raid · swipe left to snooze a gate until tomorrow", style = MaterialTheme.typography.labelSmall, color = Muted,
                modifier = Modifier.padding(top = 8.dp))
        }

        var showSuggestions by remember { mutableStateOf(false) }
        if (!showSuggestions) SystemButton("Suggestions ▾", { showSuggestions = true }, Modifier.fillMaxWidth(), accent = Violet)
        else SystemPanel(Modifier.fillMaxWidth(), title = "System Suggestions", accent = Violet) {
            Text("Gates detected nearby. Tap a gate to adjust it, or Accept to add it as is.", style = MaterialTheme.typography.labelSmall, color = Muted)
            Spacer(Modifier.height(6.dp))
            if (suggestions.isEmpty()) Text("No more suggestions today.", color = Muted)
            suggestions.forEach { s ->
                SuggestionRow(
                    s,
                    onCustomise = { SoundFx.play(Sfx.CLICK); customising = s },
                ) { SoundFx.play(Sfx.QUEST_ACCEPT); onAcceptSuggestion(s) }
            }
            Spacer(Modifier.height(10.dp))
            SystemButton(
                "↻ Scan for new gates",
                { SoundFx.play(Sfx.GLITCH, gain = .6f); SoundFx.play(Sfx.WHOOSH); onRerollSuggestions() },
                Modifier.fillMaxWidth(), accent = Violet, playSound = false,
            )
        }

        SystemButton("+ New quest (all options)", onAdd, Modifier.fillMaxWidth())
        Text(
            "RAID or swipe right = clear it now · FOCUS = raid it with a clock · EDIT = change, revert or close",
            style = MaterialTheme.typography.labelSmall,
            color = Muted,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
    }

    pendingDelete?.let { q ->
        // Re-read the quest so the dialog reflects its latest state.
        val live = quests.find { it.id == q.id } ?: q
        EditRaidDialog(
            quest = live,
            onDismiss = { pendingDelete = null },
            onSave = { title, stat, diff, daily -> SoundFx.play(Sfx.STAT_UP); onEdit(live.id, title, stat, diff, daily) },
            onRevert = { SoundFx.play(Sfx.GLITCH); SoundFx.play(Sfx.TIMER_RESET); onRevert(live.id) },
            onDelete = { SoundFx.play(Sfx.SEAL); onDelete(live.id) },
        )
    }

    choosingFocus?.let { q ->
        FocusChoiceDialog(q, onDismiss = { choosingFocus = null }) { mode, minutes ->
            choosingFocus = null
            onFocusRaid(q, mode, minutes)
        }
    }

    customising?.let { s ->
        AddQuestDialog(
            onDismiss = { customising = null },
            onCreate = { title, stat, diff, daily -> SoundFx.play(Sfx.QUEST_ACCEPT); onAcceptEdited(s, title, stat, diff, daily) },
            dialogTitle = "Customise Gate",
            confirmText = "Accept Gate",
            initialTitle = s.title,
            initialStat = s.stat,
            initialDifficulty = s.difficulty,
        )
    }
}

/** Type a dungeon in plain words: "gym tomorrow 6pm B rank STR". */
@Composable
internal fun QuickAddBar(
    today: Long, onAdd: (com.example.producitivityapp.data.QuickAdd.Parsed) -> Unit, compact: Boolean = false,
    /** Puts the cursor in the box straight away (the widget's plus button). */
    focusNow: Boolean = false, onFocused: () -> Unit = {},
) {
    var text by remember { mutableStateOf("") }
    val focuser = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(focusNow) { if (focusNow) { delay(350); runCatching { focuser.requestFocus() }; onFocused() } }
    val typed = remember(text, today) { if (text.isBlank()) null else com.example.producitivityapp.data.QuickAdd.parse(text, today) }
    // Chosen with the buttons under the box, on top of what was typed.
    var pickedTime by remember { mutableStateOf<Int?>(null) }
    var pickedAlarm by remember { mutableStateOf<Boolean?>(null) }
    var pickedLead by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(text.isBlank()) { if (text.isBlank()) { pickedTime = null; pickedAlarm = null; pickedLead = null } }
    val parsed = typed?.let { p -> withAlarm(p, pickedTime, pickedAlarm, pickedLead, today, java.time.LocalTime.now().let { it.hour * 60 + it.minute }) }
    val isNote = com.example.producitivityapp.data.QuickAdd.noteText(text) != null
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val body: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).focusRequester(focuser).focusGroup()) { SystemTextField(text, { text = it.take(80) }, "Add: gym tomorrow 6pm") }
            Spacer(Modifier.width(8.dp))
            SystemButton("Add", {
                parsed?.takeIf { it.title.isNotBlank() }?.let { SoundFx.play(Sfx.GATE_OPEN); onAdd(it); text = "" }
            }, enabled = parsed?.title?.isNotBlank() == true, playSound = false)
        }
        if (isNote) Text("✎ Saves to your notes", style = MaterialTheme.typography.labelSmall, color = Glow, modifier = Modifier.padding(top = 6.dp))
        else parsed?.takeIf { it.title.isNotBlank() }?.let { p ->
            val bits = buildList {
                add("${p.difficulty.name}-rank")
                add(p.stat.label + if (p.statGuessed) "?" else "")
                if (p.daily) add("daily")
                p.day?.let { d -> add(if (d == today + 1) "opens tomorrow" else "opens " + LocalDate.ofEpochDay(d).format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM"))) }
                p.minute?.let { m ->
                    add("calendar " + com.example.producitivityapp.prefs.UserPrefs.clock(m))
                    if (p.alarm) add("⏰ rings " + com.example.producitivityapp.prefs.UserPrefs.clock((m - p.alarmBefore + 1440) % 1440))
                }
            }
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                GateBadge(p.difficulty, cleared = false)
                Spacer(Modifier.width(8.dp))
                Column {
                    Text(p.title, style = MaterialTheme.typography.bodyLarge, color = Ice)
                    Text(bits.joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = Muted)
                }
            }
            // ---- an alarm, without typing it
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (p.minute == null) AddChip("⏰ Set an alarm", false, Modifier.weight(1f)) {
                    val next = ((java.time.LocalTime.now().hour + 1) % 24) * 60
                    pickTime(ctx, next) { pickedTime = it; pickedAlarm = true }
                } else {
                    AddChip(if (p.alarm) "⏰ On" else "⏰ Alarm", p.alarm, Modifier.weight(1f)) { pickedAlarm = !p.alarm }
                    if (p.alarm) listOf(0 to "On time", 10 to "10 min", 30 to "30 min", 60 to "1 h").forEach { (lead, name) ->
                        AddChip(name, p.alarmBefore == lead, Modifier.weight(1f)) { pickedLead = lead }
                    } else AddChip("Change time", false, Modifier.weight(1f)) { pickTime(ctx, p.minute) { pickedTime = it } }
                }
            }
        }
    }
    if (compact) Column { body() } else SystemPanel(Modifier.fillMaxWidth(), title = "Quick Gate", accent = Glow, animate = false) { body() }
}

/** What was typed, plus the time and alarm chosen with the buttons. An alarm for a time already past today rings tomorrow. */
internal fun withAlarm(
    p: com.example.producitivityapp.data.QuickAdd.Parsed, time: Int?, alarm: Boolean?, lead: Int?, today: Long, nowMinute: Int,
): com.example.producitivityapp.data.QuickAdd.Parsed {
    val minute = time ?: p.minute ?: return p
    val rings = alarm ?: p.alarm
    val before = lead ?: p.alarmBefore
    val late = rings && !p.daily && p.day == null && minute - before <= nowMinute
    return p.copy(minute = minute, alarm = rings, alarmBefore = before, day = if (late) today + 1 else p.day)
}

@Composable
private fun AddChip(text: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.border(1.dp, Glow.copy(alpha = if (on) 1f else .35f)).background(Glow.copy(alpha = if (on) .2f else .03f))
            .clickable { SoundFx.play(Sfx.CLICK, gain = .5f); onClick() }.padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = MaterialTheme.typography.labelSmall, color = if (on) Ice else Muted, maxLines = 1, softWrap = false) }
}

/** Swipe right to raid; swipe left to snooze until tomorrow (one-off gates only). */
@Composable
private fun SwipeRow(done: Boolean, canSnooze: Boolean, onRight: () -> Unit, onLeft: () -> Unit, content: @Composable () -> Unit) {
    val offset = remember { androidx.compose.animation.core.Animatable(0f) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var width by remember { androidx.compose.runtime.mutableIntStateOf(1) }
    var armed by remember { mutableStateOf(0) }
    val threshold = width * .3f
    val canRaid = !done
    Box(Modifier.fillMaxWidth().onSizeChanged { width = it.width.coerceAtLeast(1) }) {
        val o = offset.value
        if (o > 1f) {
            Row(Modifier.matchParentSize().background(Success.copy(alpha = (o / width).coerceIn(0f, .3f))).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (o > threshold) "⚔ RELEASE TO RAID" else "⚔ RAID", style = MaterialTheme.typography.labelLarge, color = Success)
            }
        } else if (o < -1f) {
            Row(
                Modifier.matchParentSize().background((if (canSnooze) Violet else Danger).copy(alpha = (-o / width).coerceIn(0f, .3f))).padding(end = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.End,
            ) {
                Text(
                    if (!canSnooze) "DAILIES CAN'T BE SNOOZED" else if (-o > threshold) "RELEASE: TOMORROW ☾" else "TOMORROW ☾",
                    style = MaterialTheme.typography.labelLarge, color = if (canSnooze) Violet else Danger,
                )
            }
        }
        Box(
            Modifier
                .graphicsLayer { translationX = offset.value }
                .pointerInput(done, canSnooze, width) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            scope.launch {
                                val v = offset.value
                                when {
                                    v > threshold && canRaid -> { offset.animateTo(width.toFloat(), tween(160)); onRight(); offset.snapTo(0f) }
                                    v < -threshold && canSnooze -> { offset.animateTo(-width.toFloat(), tween(160)); onLeft(); offset.snapTo(0f) }
                                    else -> offset.animateTo(0f)
                                }
                                armed = 0
                            }
                        },
                        onDragCancel = { scope.launch { offset.animateTo(0f) } },
                    ) { change, drag ->
                        change.consume()
                        val max = if (canRaid) width.toFloat() else width * .12f
                        val min = if (canSnooze) -width.toFloat() else -width * .12f
                        val nv = (offset.value + drag).coerceIn(min, max)
                        val a = if (nv > threshold && canRaid) 1 else if (nv < -threshold && canSnooze) -1 else 0
                        if (a != armed) { armed = a; if (a != 0) com.example.producitivityapp.fx.Haptics.tick() }
                        scope.launch { offset.snapTo(nv) }
                    }
                },
        ) { content() }
    }
}

private fun categoryColor(c: Category) = when (c) {
    Category.WORKOUT -> Danger
    Category.STUDY -> Glow
    Category.FAMILY -> Gold
    Category.HEALTH -> Success
    Category.MIND -> Violet
    Category.LIFE -> Ice
    Category.SOCIAL -> Color(0xFFFF8AD8)
    Category.CREATIVE -> Color(0xFFFF8A3D)
}

@Composable
private fun SuggestionRow(s: Suggestion, onCustomise: () -> Unit, onAccept: () -> Unit) {
    val c = categoryColor(s.category)
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp)
            .border(1.dp, c.copy(alpha = .18f))
            .combinedClickable(onClick = onCustomise)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GateBadge(s.difficulty, cleared = false)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                s.category.label.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = c,
                modifier = Modifier.border(1.dp, c.copy(alpha = .5f)).padding(horizontal = 6.dp, vertical = 1.dp),
            )
            Spacer(Modifier.height(3.dp))
            Text(s.title, style = MaterialTheme.typography.bodyLarge, color = Ice)
            Text(
                "${s.stat.label} · +${s.difficulty.xp} EXP · +${s.difficulty.gold} G  ·  ✎ tap to adjust",
                style = MaterialTheme.typography.labelSmall, color = Muted,
            )
        }
        Spacer(Modifier.width(8.dp))
        SystemButton("Accept", onAccept, accent = Violet, playSound = false)
    }
}

/** FOCUS: pick how to raid the dungeon. */
@Composable
internal fun FocusChoiceDialog(quest: Quest, onDismiss: () -> Unit, onChoose: (RaidMode, Int) -> Unit) {
    var mode by remember { mutableStateOf(RaidMode.POMODORO) }
    var minutes by remember { mutableStateOf(25) }
    var typing by remember { mutableStateOf(false) }
    if (typing) com.example.producitivityapp.ui.components.KeypadDialog(
        title = "Raid time limit",
        mode = com.example.producitivityapp.ui.components.KeypadMode.MINUTES,
        current = minutes * 60_000L,
        accent = Violet,
        minMs = 60_000L, maxMs = 600 * 60_000L,
        onDismiss = { typing = false },
        onSet = { minutes = (it / 60_000).toInt() },
    )
    SystemDialog(
        title = "Choose Raid Method",
        accent = Violet,
        onDismiss = onDismiss,
        confirmText = "Enter Gate",
        dismissText = "Cancel",
        onConfirm = { onChoose(mode, minutes) },
    ) {
        Text(quest.title, style = MaterialTheme.typography.bodyLarge, color = Ice)
        Text("[ ${quest.difficulty.name}-RANK GATE ]", style = MaterialTheme.typography.labelSmall, color = gradeColor(quest.difficulty))
        Spacer(Modifier.height(14.dp))
        listOf(
            Triple(RaidMode.POMODORO, "Focus/break cycles", "+${com.example.producitivityapp.data.GameLogic.FOCUS_XP} EXP and +${com.example.producitivityapp.data.GameLogic.FOCUS_GOLD} G for every focus session completed."),
            Triple(RaidMode.TIMER, "Fixed time limit", "Count down a set time, then clear the dungeon."),
            Triple(RaidMode.STOPWATCH, "Open-ended", "Track how long the raid takes. Clear it when you're done."),
        ).forEach { (m, sub, info) ->
            val sel = m == mode
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .border(1.dp, if (sel) Violet else Violet.copy(alpha = .25f))
                    .background(if (sel) Violet.copy(alpha = .12f) else Color.Transparent)
                    .combinedClickable(onClick = { SoundFx.play(Sfx.SELECT, gain = .6f); mode = m })
                    .padding(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(m.label.uppercase(), style = MaterialTheme.typography.titleMedium, color = if (sel) Ice else Muted)
                    Spacer(Modifier.weight(1f))
                    Text(sub, style = MaterialTheme.typography.labelSmall, color = Violet)
                }
                if (sel) {
                    Spacer(Modifier.height(4.dp))
                    Text(info, style = MaterialTheme.typography.labelSmall, color = Muted)
                    if (m == RaidMode.TIMER) {
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(10, 15, 25, 45, 60, 90).forEach { mins ->
                                val on = mins == minutes
                                Box(
                                    Modifier
                                        .weight(1f)
                                        .border(1.dp, if (on) Glow else Glow.copy(alpha = .25f))
                                        .background(if (on) Glow.copy(alpha = .15f) else Color.Transparent)
                                        .combinedClickable(onClick = { SoundFx.play(Sfx.CLICK); minutes = mins })
                                        .padding(vertical = 6.dp),
                                    contentAlignment = Alignment.Center,
                                ) { Text("$mins", style = MaterialTheme.typography.labelLarge, color = if (on) Ice else Muted) }
                            }
                        }
                        val custom = minutes !in listOf(10, 15, 25, 45, 60, 90)
                        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("minutes", style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.weight(1f))
                            Text(
                                if (custom) "⌨ $minutes MIN" else "⌨ TYPE",
                                style = MaterialTheme.typography.labelLarge, color = if (custom) Ice else Glow,
                                modifier = Modifier
                                    .border(1.dp, if (custom) Glow else Glow.copy(alpha = .4f))
                                    .background(if (custom) Glow.copy(alpha = .15f) else Color.Transparent)
                                    .combinedClickable(onClick = { SoundFx.play(Sfx.CLICK); typing = true })
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Countdown(onDayChanged: () -> Unit) {
    var remaining by remember { mutableStateOf(timeToMidnight()) }
    LaunchedEffect(Unit) {
        var day = LocalDate.now()
        while (true) {
            delay(1000)
            remaining = timeToMidnight()
            if (LocalDate.now() != day) {
                day = LocalDate.now()
                onDayChanged()
            }
        }
    }
    val s = remaining.seconds
    Text(
        "Resets in %02d:%02d:%02d".format(s / 3600, (s % 3600) / 60, s % 60),
        style = MaterialTheme.typography.labelSmall,
        color = if (s < 3600) Danger else Muted,
    )
}

private fun timeToMidnight(): Duration {
    val now = LocalDateTime.now()
    return Duration.between(now, now.toLocalDate().plusDays(1).atStartOfDay())
}

/** Gate-rank badge with a slowly pulsing glow. */
@Composable
private fun GateBadge(d: Difficulty, cleared: Boolean) {
    val c = if (cleared) Muted else gradeColor(d)
    val pulse by rememberInfiniteTransition(label = "gate").animateFloat(
        .15f, .45f, infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Reverse), label = "p"
    )
    Box(
        Modifier
            .size(34.dp)
            .drawBehind {
                if (!cleared) drawRect(Brush.radialGradient(listOf(c.copy(alpha = pulse), Color.Transparent), radius = size.maxDimension))
            }
            .border(1.dp, c),
        contentAlignment = Alignment.Center,
    ) {
        Text(d.name, color = c, style = MaterialTheme.typography.titleMedium)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DungeonRow(quest: Quest, onRaid: (Long) -> Unit, onFocus: (Quest) -> Unit, onEdit: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = {}, onLongClick = { SoundFx.play(Sfx.CLICK); onEdit() })
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GateBadge(quest.difficulty, quest.done)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                quest.title,
                color = if (quest.done) Muted else Ice,
                style = MaterialTheme.typography.bodyLarge,
                textDecoration = if (quest.done) TextDecoration.LineThrough else null,
            )
            Text(
                "${quest.stat.label} · +${quest.difficulty.xp} EXP · +${quest.difficulty.gold} G",
                color = Muted,
                style = MaterialTheme.typography.labelSmall,
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (quest.done) {
                Text(
                    "CLEARED",
                    color = Success,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.border(1.dp, Success.copy(alpha = .5f)).background(Success.copy(alpha = .1f)).padding(horizontal = 8.dp, vertical = 6.dp),
                )
            } else {
                SystemButton("Raid", { onRaid(quest.id) }, accent = gradeColor(quest.difficulty).let { if (it == Muted) Glow else it }, playSound = false)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!quest.done) {
                    Text(
                        "▶ FOCUS",
                        color = Violet,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.combinedClickable(onClick = { onFocus(quest) }).padding(4.dp),
                    )
                }
                Text(
                    "✎ EDIT",
                    color = if (quest.done) Gold else Muted,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.combinedClickable(onClick = { SoundFx.play(Sfx.CLICK); onEdit() }).padding(4.dp),
                )
            }
        }
    }
}
