package com.example.producitivityapp.ui.screens

import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.draw.alpha
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.draw.drawBehind
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.producitivityapp.data.Habit
import com.example.producitivityapp.data.HabitForm
import com.example.producitivityapp.data.HabitFreq
import com.example.producitivityapp.data.HabitLogic
import com.example.producitivityapp.data.Measure
import com.example.producitivityapp.data.PALETTE
import com.example.producitivityapp.data.Stat
import com.example.producitivityapp.fx.Haptics
import com.example.producitivityapp.fx.Sfx
import com.example.producitivityapp.fx.SoundFx
import com.example.producitivityapp.schedule.ScheduleLogic
import com.example.producitivityapp.ui.components.PalettePicker
import com.example.producitivityapp.ui.components.SystemButton
import com.example.producitivityapp.ui.components.SystemPanel
import com.example.producitivityapp.ui.components.XpBar
import com.example.producitivityapp.ui.theme.Danger
import com.example.producitivityapp.ui.theme.Glow
import com.example.producitivityapp.ui.theme.Gold
import com.example.producitivityapp.ui.theme.Ice
import com.example.producitivityapp.ui.theme.Muted
import com.example.producitivityapp.ui.theme.Success
import com.example.producitivityapp.ui.theme.Violet
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

private fun freqText(h: Habit, weekStart: Int) = when (h.freq) {
    HabitFreq.DAILY -> "Every day"
    HabitFreq.WEEKLY -> if (h.perWeek == 1) "Once a week" else "${h.perWeek}× a week"
    HabitFreq.DAYS -> ScheduleLogic.weekOrder(weekStart).filter { it in h.days }.joinToString(" ") { dayShort(it) }
}

private fun clock(min: Int) = com.example.producitivityapp.prefs.UserPrefs.clock(min)

@Composable
fun HabitsScreen(
    habits: List<Habit>,
    today: Long,
    weekStart: Int,
    onToggle: (Long, Long, Boolean) -> Unit,
    onRaise: (Long) -> Unit,
    onSave: (Habit, Boolean) -> Unit,
    onDelete: (Long) -> Unit,
    onVacation: Boolean = false,
    modifier: Modifier = Modifier,
    /** Shadows bound to habits, by habit id. */
    shadows: Map<Long, com.example.producitivityapp.data.Shadow> = emptyMap(),
    /** Each habit's plant in the Sanctuary. */
    plants: Map<Long, PlantView> = emptyMap(),
    onOpenSanctuary: () -> Unit = {},
) {
    var editing by remember { mutableStateOf<Pair<Habit, Boolean>?>(null) }
    var monthView by rememberSaveable { mutableStateOf(false) }
    fun newHabit() {
        editing = Habit(id = 0, name = "", argb = PALETTE[(habits.size * 5) % PALETTE.size], createdDay = today) to true
    }
    val check: (Habit, Boolean) -> Unit = { h, lite ->
        val doing = today !in h.done || (today in h.lite) != lite
        if (doing) { SoundFx.play(Sfx.STAT_UP); SoundFx.play(Sfx.COIN, if (lite) 1f else 1.2f); Haptics.impact() } else SoundFx.play(Sfx.TOGGLE_OFF)
        onToggle(h.id, today, lite)
    }

    Column(
        modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        val due = habits.filter { HabitLogic.isDueOn(it, today, weekStart) }
        val doneToday = due.count { today in it.done }
        SystemPanel(Modifier.fillMaxWidth(), title = "Today's Habits", accent = if (due.isNotEmpty() && doneToday == due.size) Success else Violet) {
            when {
                onVacation -> Text("☾ On vacation. Your streaks are frozen and safe. Check in anyway if you like.", color = Success)
                habits.isEmpty() -> {
                    Text("Build the person you want to become, one small habit at a time.", color = Muted)
                    Spacer(Modifier.height(4.dp))
                    Text("Stack it on a routine, bundle it with a treat, or give it a time and place.", style = MaterialTheme.typography.labelSmall, color = Muted)
                }
                due.isEmpty() -> Text("Nothing due today. Rest is part of training.", color = Muted)
            }
            if (due.isNotEmpty()) {
                XpBar(doneToday / due.size.toFloat(), accent = if (doneToday == due.size) Success else Violet)
                Text("$doneToday / ${due.size} kept today", style = MaterialTheme.typography.labelSmall, color = Muted,
                    modifier = Modifier.align(Alignment.End).padding(top = 4.dp, bottom = 6.dp))
                // Stacked habits follow their anchor.
                val ordered = due.sortedBy { h -> if (h.anchorId != 0L) due.indexOfFirst { it.id == h.anchorId } + .5 else due.indexOf(h).toDouble() }
                ordered.forEach { h ->
                    val anchorDone = h.anchorId != 0L && habits.find { it.id == h.anchorId }?.let { today in it.done } == true
                    HabitCheckRow(h, today, weekStart, next = anchorDone && today !in h.done, onFull = { check(h, false) }, onLite = { check(h, true) }, plant = plants[h.id])
                }
                Text("Tap to check in · LITE = a smaller version: half the reward, streak kept", style = MaterialTheme.typography.labelSmall, color = Muted,
                    modifier = Modifier.padding(top = 6.dp))
            }
        }

        if (habits.isNotEmpty()) SanctuaryStrip(habits, plants, onOpenSanctuary)

        if (habits.isNotEmpty()) {
            SystemPanel(Modifier.fillMaxWidth(), title = "Consistency", accent = Glow, appearDelayMs = 120) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(false to "20 WEEKS", true to "MONTH").forEach { (m, label) ->
                        Choice(label, monthView == m, Glow) { monthView = m }
                    }
                }
                Spacer(Modifier.height(10.dp))
                if (monthView) MonthLog(today, weekStart, Glow) { HabitLogic.dayIntensity(habits, it) }
                else Heatmap(weeks = 20, weekStart = weekStart, today = today, color = Glow, cell = 13.dp) { HabitLogic.dayIntensity(habits, it) }
                Spacer(Modifier.height(8.dp))
                HeatLegend(Glow)
            }

            SystemPanel(Modifier.fillMaxWidth(), title = "Habits", accent = Violet, appearDelayMs = 220) {
                habits.forEach { h ->
                    HabitCard(h, today, weekStart, monthView, onRaise = { onRaise(h.id) }, shadow = shadows[h.id], plant = plants[h.id]) { SoundFx.play(Sfx.CLICK); editing = h to false }
                }
            }
        }

        SystemButton("+ New Habit", ::newHabit, Modifier.fillMaxWidth(), accent = Violet)
        Text(
            "Tap a card to edit, fix yesterday, or delete",
            style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.align(Alignment.CenterHorizontally),
        )
    }

    editing?.let { (h, isNew) ->
        val live = if (isNew) h else habits.find { it.id == h.id } ?: h
        HabitEditor(
            live, isNew, today, weekStart, habits,
            onDismiss = { editing = null },
            onSave = { onSave(it, isNew); editing = null },
            onToggleDay = { day, lite -> onToggle(live.id, day, lite) },
            onDelete = { onDelete(live.id); editing = null },
        )
    }
}

/** The Sanctuary at a glance: every plant in a row, the thirsty ones drooping. Tap to go there. */
@Composable
private fun SanctuaryStrip(habits: List<Habit>, plants: Map<Long, PlantView>, onOpen: () -> Unit) {
    val thirsty = habits.count { plants[it.id]?.droop == true }
    Column(
        Modifier.fillMaxWidth().background(Color(0xFF071022)).border(1.dp, Success.copy(alpha = .35f)).clickable { SoundFx.play(Sfx.WHOOSH); onOpen() }.padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("SANCTUARY", style = MaterialTheme.typography.labelLarge, color = Success, modifier = Modifier.weight(1f))
            if (thirsty > 0) Text("$thirsty thirsty  ", style = MaterialTheme.typography.labelSmall, color = Gold)
            Text("▸", style = MaterialTheme.typography.labelLarge, color = Success)
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.Bottom) {
            habits.take(6).forEach { h ->
                plants[h.id]?.let { v -> com.example.producitivityapp.fx.PlantIcon(v.species, v.stage, Modifier.size(44.dp, 58.dp), droop = if (v.droop) .55f else 0f, seed = h.id.toInt()) }
            }
            if (habits.size > 6) Text("+${habits.size - 6}", style = MaterialTheme.typography.labelSmall, color = Muted)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HabitCheckRow(h: Habit, today: Long, weekStart: Int, next: Boolean, onFull: () -> Unit, onLite: () -> Unit, plant: PlantView? = null) {
    val c = Color(h.argb)
    val done = today in h.done
    val lite = today in h.lite
    val fill by animateFloatAsState(if (done) (if (lite) .55f else 1f) else 0f, tween(260), label = "fill")
    val streak = HabitLogic.streak(h, today, weekStart)
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp)
            .border(if (next) 2.dp else 1.dp, if (next) c else c.copy(alpha = .3f + .5f * fill))
            .background(c.copy(alpha = .05f + .13f * fill))
            .combinedClickable(onClick = onFull, onLongClick = onLite)
            .padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(28.dp)) {
                drawCircle(c.copy(alpha = .35f), style = Stroke(2.dp.toPx()))
                drawCircle(c, radius = size.minDimension / 2 * fill)
            }
            if (done) Text(if (lite) "½" else "✓", style = MaterialTheme.typography.labelLarge, color = Color.Black.copy(alpha = .75f))
        }
        plant?.let { v ->
            Spacer(Modifier.width(6.dp))
            com.example.producitivityapp.fx.PlantIcon(v.species, v.stage, Modifier.size(26.dp, 34.dp), droop = if (v.droop && !done) .55f else 0f, seed = h.id.toInt(), animate = false)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (next) Text("NEXT ▸ ", style = MaterialTheme.typography.labelSmall, color = c)
                Text(h.name, style = MaterialTheme.typography.bodyLarge, color = Ice, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val amount = HabitLogic.amountText(h)
            val sub = buildList {
                if (amount.isNotBlank()) add(amount)
                if (h.form == HabitForm.STACK && h.anchor.isNotBlank()) add("after ${h.anchor}")
                if (h.form == HabitForm.PLAN && h.time >= 0) add(clock(h.time) + if (h.location.isNotBlank()) " · ${h.location}" else "")
                if (h.form == HabitForm.BUNDLE && h.want.isNotBlank()) add("then: ${h.want}")
                if (h.freq == HabitFreq.WEEKLY) add("${HabitLogic.doneInWeek(h, today, weekStart)}/${h.perWeek} this week")
                if (isEmpty()) add(freqText(h, weekStart) + " · ${h.stat.label}")
            }
            Text(sub.joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(horizontalAlignment = Alignment.End) {
            if (streak > 0) Text("🔥 $streak", style = MaterialTheme.typography.labelLarge, color = Gold)
            Text("+${HabitLogic.gold(h, lite)} G", style = MaterialTheme.typography.labelSmall, color = if (done) Gold else Muted)
        }
        Spacer(Modifier.width(6.dp))
        Text(
            "LITE",
            style = MaterialTheme.typography.labelSmall,
            color = if (lite) Color.Black.copy(alpha = .8f) else c,
            modifier = Modifier
                .border(1.dp, c.copy(alpha = .6f))
                .background(if (lite) c else Color.Transparent)
                .clickable(onClick = onLite)
                .padding(horizontal = 6.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun HabitCard(h: Habit, today: Long, weekStart: Int, monthView: Boolean, onRaise: () -> Unit, shadow: com.example.producitivityapp.data.Shadow? = null, plant: PlantView? = null, onClick: () -> Unit) {
    val c = Color(h.argb)
    val streak = HabitLogic.streak(h, today, weekStart)
    val rate = HabitLogic.completionRate(h, today, weekStart)
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).background(c.copy(alpha = .06f)).border(1.dp, c.copy(alpha = .35f)).clickable(onClick = onClick).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).background(c, CircleShape))
            Spacer(Modifier.width(8.dp))
            Text(h.name, style = MaterialTheme.typography.titleMedium.copy(shadow = Shadow(c, blurRadius = 12f)), color = c,
                modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            // Its bound shadow: flickers when its loyalty is breaking.
            shadow?.let { s ->
                val low = s.loyalty < 40
                val a = if (low) {
                    val inf = androidx.compose.animation.core.rememberInfiniteTransition(label = "bond")
                    val v by inf.animateFloat(.25f, 1f, androidx.compose.animation.core.infiniteRepeatable(
                        androidx.compose.animation.core.tween(600), androidx.compose.animation.core.RepeatMode.Reverse), label = "a")
                    v
                } else 1f
                com.example.producitivityapp.fx.ShadowFigure(s.form, s.grade, s.seed, Modifier.size(22.dp, 32.dp).alpha(a), animate = false, injured = s.injured)
                Spacer(Modifier.width(4.dp))
            }
            plant?.let { v ->
                com.example.producitivityapp.fx.PlantIcon(v.species, v.stage, Modifier.size(24.dp, 32.dp), droop = if (v.droop) .55f else 0f, seed = h.id.toInt(), animate = false)
                Spacer(Modifier.width(4.dp))
            }
            if (!h.remind) Text("🔕 ", color = Muted)
            Text("✎", color = Muted)
        }
        HabitLogic.blueprint(h)?.let {
            Text("“$it”", style = MaterialTheme.typography.labelSmall.copy(fontStyle = FontStyle.Italic), color = Ice, modifier = Modifier.padding(top = 2.dp))
        }
        Text(freqText(h, weekStart) + " · trains ${h.stat.full}", style = MaterialTheme.typography.labelSmall, color = Muted)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            StatBox("STREAK", "$streak ${HabitLogic.streakUnit(h)}${if (streak == 1) "" else "s"}", Gold)
            StatBox("28 DAYS", "${(rate * 100).toInt()}%", c)
            if (h.measure != Measure.NONE) StatBox("TARGET", HabitLogic.amountText(h), Ice)
            else StatBox("TOTAL", "${h.done.size}", Ice)
            StatBox("LEVEL", "${h.level}", Violet)
        }
        if (HabitLogic.canRaise(h, today)) {
            Spacer(Modifier.height(10.dp))
            Column(Modifier.fillMaxWidth().background(c.copy(alpha = .1f)).border(1.dp, c).padding(10.dp)) {
                Text("⬆ READY TO LEVEL UP", style = MaterialTheme.typography.labelLarge, color = c)
                Text(
                    "You've kept it strong all week. Raise ${HabitLogic.amountText(h)} → ${HabitLogic.amountText(h, HabitLogic.nextTarget(h))} " +
                        "for +${HabitLogic.RAISE_GOLD} G now and +1 G on every check-in after.",
                    style = MaterialTheme.typography.labelSmall, color = Ice,
                )
                Spacer(Modifier.height(6.dp))
                SystemButton("Raise intensity", onRaise, Modifier.fillMaxWidth(), accent = c, playSound = false)
            }
        }
        Spacer(Modifier.height(8.dp))
        if (monthView) MonthLog(today, weekStart, c, compact = true) { HabitLogic.cell(h, it, today) }
        else Heatmap(weeks = 14, weekStart = weekStart, today = today, color = c, cell = 11.dp) { HabitLogic.cell(h, it, today) }
    }
}

@Composable
private fun StatBox(label: String, value: String, color: Color) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = Muted)
        Text(value, style = MaterialTheme.typography.labelLarge, color = color)
    }
}

/**
 * GitHub-style heatmap: one column per week, one row per weekday (in the player's week order).
 * [value] gives 0..1 for a day, or null when nothing was expected.
 */
@Composable
fun Heatmap(weeks: Int, weekStart: Int, today: Long, color: Color, cell: Dp, value: (Long) -> Float?) {
    val first = ScheduleLogic.weekStartOf(today, weekStart) - (weeks - 1) * 7L
    val labels = ScheduleLogic.weekOrder(weekStart)
    Row {
        Column(Modifier.padding(end = 4.dp)) {
            labels.forEachIndexed { i, d ->
                Box(Modifier.height(cell + 2.dp), contentAlignment = Alignment.CenterStart) {
                    if (i % 2 == 0) Text(dayShort(d).take(1), style = MaterialTheme.typography.labelSmall, color = Muted)
                }
            }
        }
        Canvas(Modifier.width((cell + 2.dp) * weeks).height((cell + 2.dp) * 7)) {
            val s = cell.toPx()
            val gap = 2.dp.toPx()
            for (w in 0 until weeks) for (r in 0 until 7) {
                val day = first + w * 7 + r
                if (day > today) continue
                val v = value(day)
                val tl = Offset(w * (s + gap), r * (s + gap))
                val cr = CornerRadius(s * .22f)
                if (v == null) {
                    drawRoundRect(color.copy(alpha = .07f), tl, Size(s, s), cr)
                } else {
                    drawRoundRect(color.copy(alpha = .12f + .88f * v.coerceIn(0f, 1f)), tl, Size(s, s), cr)
                }
                if (day == today) drawRoundRect(Color.White, tl, Size(s, s), cr, style = Stroke(1.5.dp.toPx()))
            }
        }
    }
}

/** A month calendar coloured by how fully the day was kept, with a monthly tally. Swipe months with the arrows. */
@Composable
private fun MonthLog(today: Long, weekStart: Int, color: Color, compact: Boolean = false, value: (Long) -> Float?) {
    val thisMonth = YearMonth.from(LocalDate.ofEpochDay(today))
    var offset by remember { mutableIntStateOf(0) }
    val ym = thisMonth.minusMonths(offset.toLong())
    val first = ym.atDay(1).toEpochDay()
    val last = ym.atEndOfMonth().toEpochDay()
    val order = ScheduleLogic.weekOrder(weekStart)
    val lead = order.indexOf(ym.atDay(1).dayOfWeek.value)
    val days = (first..minOf(last, today)).toList()
    val values = days.mapNotNull { value(it) }
    val kept = values.count { it >= .99f }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("◂", color = Glow, modifier = Modifier.clickable { SoundFx.play(Sfx.CLICK); offset++ }.padding(horizontal = 10.dp, vertical = 4.dp))
            Text(ym.format(DateTimeFormatter.ofPattern("MMMM yyyy")).uppercase(), style = MaterialTheme.typography.labelLarge, color = Ice,
                modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
            Text("▸", color = if (offset > 0) Glow else Muted.copy(alpha = .3f),
                modifier = Modifier.clickable(enabled = offset > 0) { SoundFx.play(Sfx.CLICK); offset-- }.padding(horizontal = 10.dp, vertical = 4.dp))
        }
        if (!compact) Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            order.forEach { d -> Text(dayShort(d).take(2), style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.weight(1f), textAlign = TextAlign.Center) }
        }
        val cells = List(lead) { null } + (first..last).toList()
        cells.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth().padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                for (i in 0 until 7) {
                    val d = week.getOrNull(i)
                    Box(Modifier.weight(1f).aspectRatio(if (compact) 1.6f else 1.15f), contentAlignment = Alignment.Center) {
                        if (d != null) {
                            val v = if (d > today) null else value(d)
                            Box(
                                Modifier.matchParentSize()
                                    .background(if (v == null) color.copy(alpha = if (d > today) .03f else .07f) else color.copy(alpha = .12f + .88f * v))
                                    .border(if (d == today) 1.5.dp else 0.dp, if (d == today) Color.White else Color.Transparent),
                            )
                            if (!compact) Text(
                                "${LocalDate.ofEpochDay(d).dayOfMonth}", style = MaterialTheme.typography.labelSmall,
                                color = if (v != null && v > .5f) Color.Black.copy(alpha = .75f) else Muted,
                            )
                        }
                    }
                }
            }
        }
        Text(
            if (values.isEmpty()) "Nothing tracked this month yet."
            else "$kept of ${values.size} tracked days fully kept · ${(values.average() * 100).toInt()}% overall",
            style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 6.dp),
        )
    }
}

@Composable
private fun HeatLegend(color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Less", style = MaterialTheme.typography.labelSmall, color = Muted)
        Spacer(Modifier.width(6.dp))
        listOf(0f, .33f, .66f, 1f).forEach {
            Box(Modifier.padding(horizontal = 2.dp).size(11.dp).background(color.copy(alpha = .12f + .88f * it)))
        }
        Spacer(Modifier.width(6.dp))
        Text("More", style = MaterialTheme.typography.labelSmall, color = Muted)
    }
}

// ------------------------------------------------------------------ editor

/** Plain words of the habit sentence, one Text per word so the sentence wraps naturally. */
@Composable
private fun Words(text: String) {
    text.split(' ').filter { it.isNotEmpty() }.forEach {
        Text(it, style = MaterialTheme.typography.titleMedium, color = Muted, modifier = Modifier.padding(vertical = 5.dp))
    }
}

/** A blank in the habit sentence: shows the answer (or a hint) underlined; tap to fill it in. */
@Composable
private fun Blank(value: String, hint: String, accent: Color, suffix: String = "", onClick: () -> Unit) {
    val empty = value.isBlank()
    Row(verticalAlignment = Alignment.Bottom) {
        Text(
            if (empty) hint else value,
            style = MaterialTheme.typography.titleMedium.copy(fontStyle = if (empty) FontStyle.Italic else FontStyle.Normal),
            color = if (empty) accent.copy(alpha = .6f) else Ice,
            modifier = Modifier
                .clickable { SoundFx.play(Sfx.CLICK, gain = .5f); onClick() }
                .drawBehind { drawLine(accent, Offset(0f, size.height), Offset(size.width, size.height), 2.dp.toPx()) }
                .padding(horizontal = 3.dp, vertical = 5.dp),
        )
        if (suffix.isNotEmpty()) Text(suffix, style = MaterialTheme.typography.titleMedium, color = Muted, modifier = Modifier.padding(vertical = 5.dp))
    }
}

/** One line of the editor: label on the left, current value on the right; tap to open its options. */
@Composable
private fun OptionLine(
    label: String, value: String, open: Boolean, accent: Color, onClick: () -> Unit,
    valueColor: Color = Ice, content: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().clickable { SoundFx.play(Sfx.CLICK, gain = .5f); onClick() }.padding(vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = Ice.copy(alpha = .85f), modifier = Modifier.weight(1f))
            Text(value, style = MaterialTheme.typography.labelLarge, color = valueColor, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 12.dp).weight(1f, fill = false))
            Text(if (open) "  ▾" else "  ›", style = MaterialTheme.typography.labelLarge, color = accent)
        }
        androidx.compose.animation.AnimatedVisibility(open) {
            Column(Modifier.padding(bottom = 14.dp)) { content() }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Muted.copy(alpha = .18f)))
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun HabitEditor(
    h0: Habit,
    isNew: Boolean,
    today: Long,
    weekStart: Int,
    all: List<Habit>,
    onDismiss: () -> Unit,
    onSave: (Habit) -> Unit,
    onToggleDay: (Long, Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    var form by remember { mutableStateOf(if (isNew) HabitForm.STACK else h0.form) }
    var name by remember { mutableStateOf(h0.name) }
    var anchor by remember { mutableStateOf(h0.anchor) }
    var anchorId by remember { mutableLongStateOf(h0.anchorId) }
    var want by remember { mutableStateOf(h0.want) }
    var time by remember { mutableIntStateOf(h0.time) }
    var location by remember { mutableStateOf(h0.location) }
    var color by remember { mutableLongStateOf(h0.argb) }
    var stat by remember { mutableStateOf(h0.stat) }
    var freq by remember { mutableStateOf(h0.freq) }
    var days by remember { mutableStateOf(h0.days.ifEmpty { setOf(LocalDate.ofEpochDay(today).dayOfWeek.value) }) }
    var perWeek by remember { mutableIntStateOf(h0.perWeek) }
    var measure by remember { mutableStateOf(h0.measure) }
    var target by remember { mutableStateOf(if (h0.target > 0) h0.target.toString() else "") }
    var sets by remember { mutableIntStateOf(h0.sets.coerceAtLeast(1)) }
    var remind by remember { mutableStateOf(h0.remind) }
    var alarms by remember { mutableIntStateOf(h0.alarms) }
    var confirmDelete by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<String?>(null) }
    fun toggle(k: String) { open = if (open == k) null else k }
    val accent = Color(color)
    val targetValue = target.toIntOrNull() ?: 0
    val valid = name.isNotBlank() && (freq != HabitFreq.DAYS || days.isNotEmpty()) && (measure == Measure.NONE || targetValue > 0)
    val draft = h0.copy(
        name = name.trim(), form = form, anchor = anchor.trim(), anchorId = if (form == HabitForm.STACK) anchorId else 0,
        want = want.trim(), time = time, location = location.trim(), argb = color, stat = stat, freq = freq,
        days = if (freq == HabitFreq.DAYS) days else emptySet(), perWeek = perWeek,
        measure = measure, target = if (measure == Measure.NONE) 0 else targetValue, sets = if (measure == Measure.REPS) sets else 1,
        remind = remind, alarms = if (remind) alarms else 0,
    )
    fun save() { SoundFx.play(if (isNew) Sfx.GATE_OPEN else Sfx.STAT_UP); onSave(draft) }
    val start = com.example.producitivityapp.nudge.HabitReminders.DEFAULT_START

    EditorPage(if (isNew) "NEW HABIT" else "EDIT HABIT", accent, valid, onDismiss, onSave = ::save) {
        // ---- formula: one row of pills
        androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(HabitForm.STACK, HabitForm.BUNDLE, HabitForm.PLAN, HabitForm.PLAIN).forEach { f ->
                val on = f == form
                Text(
                    f.label.uppercase(), style = MaterialTheme.typography.labelLarge, color = if (on) Ice else Muted,
                    modifier = Modifier.border(1.dp, if (on) accent else Muted.copy(alpha = .3f))
                        .background(if (on) accent.copy(alpha = .15f) else Color.Transparent)
                        .clickable { SoundFx.play(Sfx.CLICK, gain = .5f); form = f }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }

        // ---- the habit, as one sentence
        Column(Modifier.fillMaxWidth().border(1.dp, accent.copy(alpha = .35f)).background(accent.copy(alpha = .05f)).padding(16.dp)) {
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                when (form) {
                    HabitForm.PLAIN -> { Words("I will"); Blank(name, "do something small", accent) { editing = "name" } }
                    HabitForm.STACK -> {
                        Words("After I"); Blank(anchor, "current habit", accent, ",") { editing = "anchor" }
                        Words("I will"); Blank(name, "new habit", accent) { editing = "name" }
                    }
                    HabitForm.BUNDLE -> {
                        Words("After I"); Blank(name, "habit I need", accent, ",") { editing = "name" }
                        Words("I will"); Blank(want, "habit I want", accent) { editing = "want" }
                    }
                    HabitForm.PLAN -> {
                        Words("I will"); Blank(name, "behaviour", accent) { editing = "name" }
                        Words("at"); Blank(if (time >= 0) clock(time) else "", "time", accent) { pickTime(context, if (time >= 0) time else 18 * 60) { time = it } }
                        Words("in"); Blank(location, "place", accent) { editing = "location" }
                    }
                }
            }
            Text(
                when (form) {
                    HabitForm.STACK -> "Tie it to something you already do every day."
                    HabitForm.BUNDLE -> "Do what you need, then enjoy what you want. The System hands you the treat on check-in."
                    HabitForm.PLAN -> "A set time and place makes it automatic."
                    HabitForm.PLAIN -> "Keep it small enough to do on a bad day."
                },
                style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 10.dp),
            )
        }

        // ---- everything else, one line each
        Column(Modifier.fillMaxWidth()) {
            OptionLine("Repeat", freqText(draft, weekStart), open == "repeat", accent, { toggle("repeat") }) {
                ChoiceRow(HabitFreq.entries, freq, { it.label }, { accent }) { freq = it }
                Spacer(Modifier.height(8.dp))
                when (freq) {
                    HabitFreq.DAYS -> DayToggles(days, weekStart, accent) { days = it }
                    HabitFreq.WEEKLY -> ChoiceRow((1..6).toList(), perWeek, { "$it×" }, { accent }) { perWeek = it }
                    HabitFreq.DAILY -> {}
                }
            }
            OptionLine("Goal", if (measure == Measure.NONE) "Just show up" else if (targetValue > 0) HabitLogic.amountText(draft) else "Set a number",
                open == "goal", accent, { toggle("goal") }) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Measure.entries.forEach { m -> Choice(if (m == Measure.NONE) "NONE" else m.label.uppercase(), m == measure, accent) { measure = m } }
                }
                if (measure != Measure.NONE) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 8.dp)) {
                        Box(Modifier.weight(1f)) {
                            SystemTextField(target, { s -> target = s.filter { it.isDigit() }.take(4) }, when (measure) {
                                Measure.TIMES -> "Times"
                                Measure.MINUTES -> "Minutes"
                                else -> "Reps per set"
                            }, keyboardType = KeyboardType.Number)
                        }
                        if (measure == Measure.REPS) Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                            Text("SETS", style = MaterialTheme.typography.labelSmall, color = Muted)
                            Text("−", color = accent, style = MaterialTheme.typography.titleMedium, modifier = Modifier.clickable { if (sets > 1) sets-- }.padding(10.dp))
                            Text("$sets", color = Ice, style = MaterialTheme.typography.titleMedium)
                            Text("+", color = accent, style = MaterialTheme.typography.titleMedium, modifier = Modifier.clickable { if (sets < 20) sets++ }.padding(10.dp))
                        }
                    }
                }
                Text("With a number, the System tells you when you're ready to go 10% harder, for a bonus. LITE check-ins (any smaller amount) keep the streak for half the reward.",
                    style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 6.dp))
            }
            OptionLine("Trains", stat.full, open == "stat", accent, { toggle("stat") }, valueColor = Violet) {
                ChoiceRow(Stat.entries, stat, { it.label }, { Violet }) { stat = it }
            }
            OptionLine(
                "Reminder",
                if (!remind) "Off" else clock(if (time >= 0) time else start) + if (alarms > 0) " · $alarms alarm${if (alarms > 1) "s" else ""}" else "",
                open == "remind", accent, { toggle("remind") }, valueColor = if (remind) Success else Muted,
            ) {
                ToggleRow("Remind me until it's done", remind) { remind = it; SoundFx.play(Sfx.CLICK, gain = .5f) }
                if (remind) {
                    PickerField("FIRST REMINDER", clock(if (time >= 0) time else start)) { pickTime(context, if (time >= 0) time else start) { time = it } }
                    Spacer(Modifier.height(10.dp))
                    Text("LOUD ALARMS IN THE EVENING IF STILL NOT DONE", style = MaterialTheme.typography.labelSmall, color = Muted)
                    Spacer(Modifier.height(6.dp))
                    ChoiceRow(listOf(0, 1, 2), alarms, { if (it == 0) "NONE" else "$it" }, { Danger }) { alarms = it }
                    val preview = com.example.producitivityapp.nudge.HabitReminders.slotsFor(draft)
                    Text(
                        "Notifications at " + preview.filter { !it.alarm }.joinToString(", ") { clock(it.minute) } +
                            (preview.filter { it.alarm }.takeIf { it.isNotEmpty() }?.let { a -> " · alarm${if (a.size > 1) "s" else ""} at " + a.joinToString(", ") { clock(it.minute) } } ?: "") +
                            ". Each has buttons to mark it done, skip today, or stop reminders for this habit.",
                        style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
            OptionLine("Colour", "●", open == "colour", accent, { toggle("colour") }, valueColor = accent) {
                PalettePicker(color, { color = it })
            }
            if (!isNew) OptionLine("Check in", if (today in h0.done) "Done today" else "Not yet today", open == "check", accent, { toggle("check") },
                valueColor = if (today in h0.done) Success else Muted) {
                listOf(today - 1 to "Yesterday", today to "Today").forEach { (d, label) ->
                    val on = d in h0.done
                    val lite = d in h0.lite
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(label + " · " + LocalDate.ofEpochDay(d).format(DateTimeFormatter.ofPattern("EEE")), style = MaterialTheme.typography.labelLarge,
                            color = Ice, modifier = Modifier.weight(1.2f))
                        Choice(if (on && !lite) "✓ FULL" else "FULL", on && !lite, accent) { SoundFx.play(Sfx.STAT_UP); onToggleDay(d, false) }
                        Choice(if (lite) "✓ LITE" else "LITE", lite, accent) { SoundFx.play(Sfx.STAT_UP); onToggleDay(d, true) }
                    }
                }
            }
        }

        Text(
            "Each check-in: +${HabitLogic.gold(draft)} G, +${HabitLogic.xp(draft)} EXP · LITE: +${HabitLogic.gold(draft, true)} G",
            style = MaterialTheme.typography.labelSmall, color = Gold,
        )
        SystemButton(if (isNew) "Create habit" else "Save changes", ::save, Modifier.fillMaxWidth(), enabled = valid, accent = accent)
        if (!isNew) SystemButton(if (confirmDelete) "Tap again to delete habit" else "Delete habit",
            { if (confirmDelete) { SoundFx.play(Sfx.SEAL); onDelete() } else confirmDelete = true },
            Modifier.fillMaxWidth(), accent = Danger)
    }

    // Filling in a blank of the sentence.
    editing?.let { key ->
        var text by remember(key) { mutableStateOf(when (key) { "anchor" -> anchor; "want" -> want; "location" -> location; else -> name }) }
        fun apply(v: String) {
            when (key) {
                "anchor" -> { anchor = v; if (all.none { it.id == anchorId && it.name.equals(v, true) }) anchorId = 0 }
                "want" -> want = v
                "location" -> location = v
                else -> name = v
            }
            editing = null
        }
        com.example.producitivityapp.ui.components.SystemDialog(
            title = when (key) { "anchor" -> "After I…"; "want" -> "Then I get to…"; "location" -> "Where?"; else -> "I will…" },
            onDismiss = { editing = null }, accent = accent, confirmText = "Done", dismissText = "Cancel",
            onConfirm = { apply(text.trim()) },
        ) {
            SystemTextField(text, { text = it.take(48) }, when (key) {
                "anchor" -> "e.g. pour my morning coffee"
                "want" -> "e.g. watch one episode"
                "location" -> "e.g. the library"
                else -> when (form) {
                    HabitForm.BUNDLE -> "e.g. finish 20 push-ups"
                    HabitForm.PLAN -> "e.g. study DSA for 30 min"
                    else -> "e.g. meditate for one minute"
                }
            })
            val others = all.filter { it.id != h0.id }
            if (key == "anchor" && others.isNotEmpty()) {
                Text("OR AFTER ONE OF YOUR HABITS", style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
                others.take(8).forEach { o ->
                    Text(
                        o.name, style = MaterialTheme.typography.labelLarge, color = Color(o.argb),
                        modifier = Modifier.fillMaxWidth().clickable {
                            SoundFx.play(Sfx.CLICK, gain = .5f)
                            anchorId = o.id; anchor = o.name.replaceFirstChar { it.lowercase() }; editing = null
                        }.padding(vertical = 8.dp),
                    )
                }
            }
        }
    }
}
