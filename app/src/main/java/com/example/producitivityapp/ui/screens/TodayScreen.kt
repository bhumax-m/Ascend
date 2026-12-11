package com.example.producitivityapp.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.producitivityapp.data.GameState
import com.example.producitivityapp.data.QuickAdd
import com.example.producitivityapp.data.Today
import com.example.producitivityapp.data.TodayItem
import com.example.producitivityapp.data.TodayKind
import com.example.producitivityapp.evals.EvalRepo
import com.example.producitivityapp.fx.Haptics
import com.example.producitivityapp.fx.Sfx
import com.example.producitivityapp.fx.SoundFx
import com.example.producitivityapp.schedule.EventKinds
import com.example.producitivityapp.schedule.Occurrence
import com.example.producitivityapp.schedule.ScheduleLogic
import com.example.producitivityapp.schedule.ScheduleRepo
import com.example.producitivityapp.ui.components.SystemButton
import com.example.producitivityapp.ui.components.XpBar
import com.example.producitivityapp.ui.theme.Danger
import com.example.producitivityapp.ui.theme.Glow
import com.example.producitivityapp.ui.theme.Gold
import com.example.producitivityapp.ui.theme.Ice
import com.example.producitivityapp.ui.theme.Muted
import com.example.producitivityapp.ui.theme.Success
import com.example.producitivityapp.ui.theme.Violet
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * The page the app opens on: one thing to do now, then everything else for today in one list.
 * A tap on a circle finishes it (tap again, or UNDO, takes it back).
 */
@Composable
fun TodayScreen(
    state: GameState,
    today: Long,
    weekStart: Int,
    onTap: (TodayItem) -> Unit,
    onFocus: (TodayItem) -> Unit,
    onQuickAdd: (QuickAdd.Parsed) -> Unit,
    onOpen: (String) -> Unit,
    onDayChanged: () -> Unit,
    modifier: Modifier = Modifier,
    focusAdd: Boolean = false,
    onFocusAddHandled: () -> Unit = {},
    /** The guided tour is asking for something to be added. */
    highlightAdd: Boolean = false,
    /** Habits' plants: shown on their rows; a tap on one opens the Sanctuary. */
    plants: Map<Long, PlantView> = emptyMap(),
    onOpenSanctuary: () -> Unit = {},
) {
    val items = remember(state, today, weekStart) { Today.items(state, today, weekStart) }
    val open = items.filter { !it.done }
    val done = items.filter { it.done }
    val events by ScheduleRepo.all.collectAsState()
    val kinds by ScheduleRepo.kinds.collectAsState()
    val book by EvalRepo.book.collectAsState()
    val courses by ScheduleRepo.courses.collectAsState()
    val now by produceState(System.currentTimeMillis()) { while (true) { value = System.currentTimeMillis(); delay(20_000) } }
    LaunchedEffect(now / 60_000) { if (LocalDate.now().toEpochDay() > today && state.lastResetDay > 0) onDayChanged() }
    var showDone by rememberSaveable { mutableStateOf(false) }
    var undo by remember { mutableStateOf<TodayItem?>(null) }
    var undoTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(undoTick) { if (undo != null) { delay(5_000); undo = null } }

    fun tap(item: TodayItem) {
        SoundFx.play(if (item.done) Sfx.TOGGLE_OFF else Sfx.SHING, gain = .7f)
        Haptics.tick()
        undo = if (item.done) null else item.copy(done = true)
        undoTick++
        onTap(item)
    }

    Box(modifier) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // ---- the day at a glance
            Column {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(LocalDate.ofEpochDay(today).format(DateTimeFormatter.ofPattern("EEEE d MMM")), style = MaterialTheme.typography.titleLarge, color = Ice, modifier = Modifier.weight(1f))
                    Text(if (items.isEmpty()) "" else "${done.size} / ${items.size}", style = MaterialTheme.typography.labelLarge, color = if (open.isEmpty() && items.isNotEmpty()) Success else Muted)
                }
                Spacer(Modifier.height(6.dp))
                XpBar(if (items.isEmpty()) 0f else done.size / items.size.toFloat(), accent = if (open.isEmpty() && items.isNotEmpty()) Success else Glow, height = 6.dp)
                val dailiesLeft = open.count { it.kind == TodayKind.DAILY }
                if (dailiesLeft > 0 && Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).hour >= 18 && !state.onVacation(today)) Text(
                    "$dailiesLeft daily ${if (dailiesLeft == 1) "quest" else "quests"} left before midnight's penalty.",
                    style = MaterialTheme.typography.labelSmall, color = Danger, modifier = Modifier.padding(top = 6.dp),
                )
            }

            DebtLine(state) { onOpen("shop") }

            Box(Modifier.tourTarget(highlightAdd)) { QuickAddBar(today, onQuickAdd, compact = true, focusNow = focusAdd, onFocused = onFocusAddHandled) }

            // ---- a class on now, or about to start
            val soon = ScheduleLogic.occurrencesOn(events, today).firstOrNull { it.endMillis() > now && it.startMillis() - now < 30 * 60_000L }
            NowCard(null, soon, now, kinds, onFocus, ::tap) { onOpen("schedule") }

            // ---- what's coming up
            val later = ScheduleLogic.occurrencesOn(events, today).filter { it.endMillis() > now && it != soon }.take(3)
            val exams = book.evals.filter { e -> e.day != null && e.day in today..(today + 7) && !e.graded && courses.any { it.id == e.courseId } }.sortedBy { it.day }.take(2)
            if (later.isNotEmpty() || exams.isNotEmpty()) Section("Coming up", "Plan ▸", { onOpen("schedule") }) {
                later.forEach { o -> Line(ScheduleRepo.timeText(o.event.startMin), o.event.title, EventKinds.resolve(o.event, kinds).color(), o.event.location) { onOpen("schedule") } }
                exams.forEach { e ->
                    val d = (e.day!! - today).toInt()
                    Line(if (d == 0) "TODAY" else if (d == 1) "TMRW" else "${d} DAYS", "${courses.first { it.id == e.courseId }.displayName} · ${e.name}", Gold, "exam") { onOpen("schedule") }
                }
            }

            // ---- everything else
            if (open.isNotEmpty()) Section("To do", "All quests ▸", { onOpen("dungeons") }) {
                open.forEach { i -> ItemRow(i, ::tap, plants[i.id].takeIf { i.isHabit }, onFocus.takeIf { !i.isHabit }, onOpenSanctuary) }
            }
            if (items.isEmpty()) {
                Text("Nothing on today's list yet.\nAdd something above, or set up a daily quest or a habit.", style = MaterialTheme.typography.bodyLarge, color = Muted)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SystemButton("Quests", { onOpen("dungeons") }, Modifier.weight(1f))
                    SystemButton("Habits", { onOpen("habits") }, Modifier.weight(1f), accent = Violet)
                }
            }
            if (done.isNotEmpty()) Column(Modifier.animateContentSize()) {
                Row(Modifier.fillMaxWidth().clickable { SoundFx.play(Sfx.CLICK, gain = .5f); showDone = !showDone }.padding(vertical = 10.dp)) {
                    Text((if (showDone) "▾" else "▸") + " Done today · ${done.size}", style = MaterialTheme.typography.labelLarge, color = Success)
                }
                if (showDone) done.forEach { i -> ItemRow(i, ::tap, plants[i.id].takeIf { i.isHabit }, null, onOpenSanctuary) }
            }
            Spacer(Modifier.height(64.dp))
        }

        // ---- undo
        AnimatedVisibility(undo != null, Modifier.align(Alignment.BottomCenter), enter = fadeIn(), exit = fadeOut()) {
            undo?.let { u ->
                Row(
                    Modifier.padding(12.dp).fillMaxWidth().background(Color(0xF20B1730)).border(1.dp, Success.copy(alpha = .6f)).padding(start = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("✓ ${u.title}", style = MaterialTheme.typography.labelLarge, color = Ice, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("UNDO", style = MaterialTheme.typography.labelLarge, color = Gold,
                        modifier = Modifier.clickable { SoundFx.play(Sfx.TOGGLE_OFF, gain = .6f); undo = null; onTap(u) }.padding(16.dp))
                }
            }
        }
    }
}

/** Plain, easy to read text for the names of things. */
private val plain = androidx.compose.ui.text.TextStyle(fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif, fontSize = 17.sp, lineHeight = 22.sp)

/** The single next thing: a class that is on or about to start, otherwise the top of the list. */
@Composable
private fun NowCard(
    item: TodayItem?, soon: Occurrence?, now: Long, kinds: List<com.example.producitivityapp.schedule.EventKind>,
    onFocus: (TodayItem) -> Unit, onTap: (TodayItem) -> Unit, onOpenPlan: () -> Unit,
) {
    if (item == null && soon == null) return
    val color = if (soon != null) EventKinds.resolve(soon.event, kinds).color() else Color(item!!.argb)
    Column(Modifier.fillMaxWidth().background(color.copy(alpha = .10f)).border(1.dp, color.copy(alpha = .7f)).padding(16.dp)) {
        if (soon != null) {
            val start = soon.startMillis()
            Text(if (start <= now) "HAPPENING NOW" else "STARTS IN ${((start - now) / 60_000).coerceAtLeast(1)} MIN", style = MaterialTheme.typography.labelSmall, color = color)
            Text(soon.event.title, style = MaterialTheme.typography.titleLarge, color = Ice, modifier = Modifier.padding(top = 4.dp))
            Text(listOf("${ScheduleRepo.timeText(soon.event.startMin)} – ${ScheduleRepo.timeText(soon.event.endMin)}", soon.event.location).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.labelLarge, color = Muted, modifier = Modifier.padding(top = 2.dp))
            if (item == null) return@Column
            Spacer(Modifier.height(12.dp))
            Text("Then", style = MaterialTheme.typography.labelSmall, color = Muted)
        } else Text("DO THIS NOW", style = MaterialTheme.typography.labelSmall, color = color)
        val i = item ?: return@Column
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
            Text((if (i.kind == TodayKind.STUDY) "📖 " else "") + i.title, style = if (soon == null) MaterialTheme.typography.titleLarge else plain, color = Ice,
                modifier = Modifier.weight(1f), maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(i.tag, style = MaterialTheme.typography.labelSmall, color = Color(i.argb))
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!i.isHabit) SystemButton("▶ Focus", { onFocus(i) }, Modifier.weight(1f), accent = Violet)
            SystemButton("✓ Done", { onTap(i) }, Modifier.weight(1f), accent = Success, playSound = false)
        }
    }
}

@Composable
private fun Section(title: String, link: String, onLink: () -> Unit, content: @Composable () -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            com.example.producitivityapp.ui.components.SectionTitle(title, Glow, Modifier.weight(1f))
            Text(link, style = MaterialTheme.typography.labelLarge, color = Muted, modifier = Modifier.clickable { SoundFx.play(Sfx.CLICK, gain = .5f); onLink() }.padding(8.dp))
        }
        content()
    }
}

@Composable
private fun Line(left: String, title: String, color: Color, note: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(left, style = MaterialTheme.typography.labelLarge, color = color, modifier = Modifier.width(84.dp), maxLines = 1)
        Text(title, style = plain, color = Ice, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (note.isNotBlank()) Text(note, style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(start = 8.dp), maxLines = 1)
    }
}

/** One thing to do: a big circle to tap, its name, and a short note. */
@Composable
private fun ItemRow(i: TodayItem, onTap: (TodayItem) -> Unit, plant: PlantView? = null, onFocus: ((TodayItem) -> Unit)? = null, onPlant: () -> Unit = {}) {
    val c = Color(i.argb)
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(48.dp).clickable { onTap(i) }.semantics { contentDescription = (if (i.done) "Undo " else "Finish ") + i.title },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(24.dp)) {
                val r = size.minDimension / 2 - 1.5.dp.toPx()
                if (i.done) {
                    drawCircle(Success.copy(alpha = .25f), r)
                    drawCircle(Success, r, style = Stroke(2.dp.toPx()))
                    drawLine(Success, Offset(size.width * .28f, size.height * .52f), Offset(size.width * .44f, size.height * .68f), 2.5.dp.toPx(), StrokeCap.Round)
                    drawLine(Success, Offset(size.width * .44f, size.height * .68f), Offset(size.width * .74f, size.height * .34f), 2.5.dp.toPx(), StrokeCap.Round)
                } else drawCircle(c, r, style = Stroke(2.dp.toPx()))
            }
        }
        Spacer(Modifier.width(6.dp))
        Text(
            (if (i.kind == TodayKind.STUDY) "📖 " else "") + i.title,
            style = plain, color = if (i.done) Muted else Ice, modifier = Modifier.weight(1f),
            textDecoration = if (i.done) TextDecoration.LineThrough else null, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        Text(if (i.kind == TodayKind.DAILY) "DAILY ${i.tag.substringBefore('-')}" else i.tag, style = MaterialTheme.typography.labelSmall, color = if (i.done) Muted else c, modifier = Modifier.padding(start = 8.dp))
        // A quest can be raided with a clock; a habit shows its plant (tap: the Sanctuary).
        if (plant != null) Box(
            Modifier.padding(start = 4.dp).size(40.dp, 48.dp).clickable { SoundFx.play(Sfx.CLICK, gain = .5f); onPlant() }.semantics { contentDescription = "Open the Sanctuary" },
            contentAlignment = Alignment.Center,
        ) { com.example.producitivityapp.fx.PlantIcon(plant.species, plant.stage, Modifier.size(30.dp, 40.dp), droop = if (plant.droop && !i.done) .55f else 0f, seed = i.id.toInt(), animate = false) }
        else if (onFocus != null && !i.done) Box(
            Modifier.padding(start = 4.dp).size(40.dp, 48.dp).clickable { onFocus(i) }.semantics { contentDescription = "Focus on " + i.title },
            contentAlignment = Alignment.Center,
        ) { Text("▶", color = Violet, style = MaterialTheme.typography.titleMedium) }
    }
}

// ==================================================================== more

/** One entry of the More page. */
class MoreEntry(val glyph: String, val title: String, val sub: String, val color: Color, val onClick: () -> Unit)

/** Everything that isn't needed every hour, in one plain list of big buttons. */
@Composable
fun MoreScreen(entries: List<MoreEntry>, modifier: Modifier = Modifier) {
    Column(modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        entries.forEach { e ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 68.dp).background(e.color.copy(alpha = .06f)).border(1.dp, e.color.copy(alpha = .35f))
                    .clickable { SoundFx.play(Sfx.CLICK); e.onClick() }.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(e.glyph, style = MaterialTheme.typography.titleLarge, color = e.color, modifier = Modifier.width(40.dp))
                Column(Modifier.weight(1f)) {
                    Text(e.title, style = MaterialTheme.typography.titleMedium, color = Ice)
                    Text(e.sub, style = MaterialTheme.typography.labelSmall, color = Muted)
                }
                Text("▸", color = e.color)
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}
