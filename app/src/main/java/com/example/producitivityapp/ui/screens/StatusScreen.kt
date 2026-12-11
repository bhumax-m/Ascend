package com.example.producitivityapp.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.drawText
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.producitivityapp.ui.components.Avatar
import com.example.producitivityapp.fx.Sfx
import com.example.producitivityapp.fx.SoundFx
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.producitivityapp.data.GameLogic
import com.example.producitivityapp.data.Player
import com.example.producitivityapp.data.Rank
import com.example.producitivityapp.data.Stat
import com.example.producitivityapp.ui.components.LabelValue
import com.example.producitivityapp.ui.components.SystemPanel
import com.example.producitivityapp.ui.components.XpBar
import com.example.producitivityapp.ui.theme.Danger
import com.example.producitivityapp.ui.theme.Glow
import com.example.producitivityapp.ui.theme.Gold
import com.example.producitivityapp.ui.theme.Ice
import com.example.producitivityapp.ui.theme.Muted
import com.example.producitivityapp.ui.theme.Success
import com.example.producitivityapp.ui.theme.Violet

fun rankColor(rank: Rank): Color = when (rank) {
    Rank.E -> Muted
    Rank.D -> Success
    Rank.C -> Glow
    Rank.B -> Violet
    Rank.A -> Gold
    Rank.S -> Danger
}

@Composable
fun StatusScreen(
    player: Player,
    log: Map<Long, com.example.producitivityapp.data.DayLog>,
    restDays: Set<Long>,
    today: Long,
    onAllocate: (Stat) -> Unit,
    onAvatarClick: () -> Unit,
    onRename: (String) -> Unit,
    onShowReport: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    /** The army's strongest shadow, standing behind the player's portrait. */
    topShadow: com.example.producitivityapp.data.Shadow? = null,
    /** For the themes the army has earned. */
    army: com.example.producitivityapp.data.Army = com.example.producitivityapp.data.Army(),
) {
    var showRank by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    Column(
        modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        SystemPanel(Modifier.fillMaxWidth(), title = "Status") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { SoundFx.play(Sfx.CLICK); onAvatarClick() }) {
                    Box(contentAlignment = Alignment.BottomCenter) {
                        topShadow?.let { s ->
                            com.example.producitivityapp.fx.ShadowFigure(
                                s.form, s.grade, s.seed,
                                Modifier.size(70.dp, 104.dp).graphicsLayer { translationX = -26.dp.toPx(); translationY = 8.dp.toPx(); alpha = .9f },
                            )
                        }
                        Avatar(player.avatar, 72.dp)
                    }
                    Text("✎ PHOTO", style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 2.dp))
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.clickable { SoundFx.play(Sfx.CLICK); renaming = true }) { LabelValue("Name ✎", player.name) }
                    LabelValue("Title", player.rank.title, valueColor = rankColor(player.rank))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { SoundFx.play(Sfx.SELECT); showRank = !showRank }) {
                    RankEmblem(player.rank, 64.dp)
                    Text("RANK ⓘ", style = MaterialTheme.typography.labelSmall, color = Muted)
                }
            }
            androidx.compose.animation.AnimatedVisibility(showRank) { RankProgress(player) }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text("LV.", style = MaterialTheme.typography.titleMedium, color = Muted, modifier = Modifier.padding(bottom = 10.dp))
                Text("${player.level}", style = MaterialTheme.typography.displayLarge, color = Ice)
            }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth()) {
                Text("EXP", style = MaterialTheme.typography.labelSmall, color = Muted)
                Spacer(Modifier.weight(1f))
                Text("${player.xp} / ${player.xpToNext}", style = MaterialTheme.typography.labelSmall, color = Ice)
            }
            Spacer(Modifier.height(4.dp))
            XpBar(player.xp / player.xpToNext.toFloat())
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                LabelValue("Gold", "${player.gold} G", valueColor = Gold)
                LabelValue("Streak", "${player.streak}d", valueColor = if (player.streak > 0) Success else Ice)
                LabelValue("Best", "${player.bestStreak}d")
                LabelValue("Cleared", "${player.questsCleared}")
            }
        }

        SystemPanel(Modifier.fillMaxWidth(), title = "Attributes", appearDelayMs = 140) {
            if (player.statPoints > 0) {
                Text(
                    "Available points: ${player.statPoints}",
                    color = Gold,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
                Spacer(Modifier.height(12.dp))
            }
            AttributeRadar(player)
            Spacer(Modifier.height(16.dp))
            Stat.entries.forEach { stat ->
                StatRow(player, stat, canAllocate = player.statPoints > 0, onAllocate = { onAllocate(stat) })
                Spacer(Modifier.height(12.dp))
            }
            Text(
                "Clear quests to train attributes. Every ${GameLogic.STAT_XP_PER_POINT} quest EXP in a stat adds +1.",
                style = MaterialTheme.typography.labelSmall,
                color = Muted,
            )
        }

        GrowthPanel(log, restDays, today)

        SystemPanel(Modifier.fillMaxWidth(), title = "Reports", accent = Violet, appearDelayMs = 260) {
            val month = java.time.LocalDate.ofEpochDay(today).withDayOfMonth(1).toEpochDay()
            val logs = (month..today).mapNotNull { log[it] }
            Text("THIS MONTH", style = MaterialTheme.typography.labelSmall, color = Muted)
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                LabelValue("EXP", "%,d".format(logs.sumOf { it.xp }), valueColor = Glow)
                LabelValue("Gold", "${logs.sumOf { it.gold }} G", valueColor = Gold)
                LabelValue("Dungeons", "${logs.sumOf { it.quests }}")
                LabelValue("Habits", "${logs.sumOf { it.habits }}", valueColor = Success)
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                com.example.producitivityapp.ui.components.SystemButton("Last week's report", { onShowReport(false) }, Modifier.weight(1f), accent = Violet)
                com.example.producitivityapp.ui.components.SystemButton("This week so far", { onShowReport(true) }, Modifier.weight(1f))
            }
        }
    }

    if (renaming) {
        var name by remember { mutableStateOf(player.name) }
        com.example.producitivityapp.ui.components.SystemDialog(
            title = "Rename Player",
            onDismiss = { renaming = false },
            confirmText = "Confirm",
            dismissText = "Cancel",
            confirmEnabled = name.isNotBlank(),
            onConfirm = { onRename(name); SoundFx.play(Sfx.STAT_UP); renaming = false },
        ) {
            SystemTextField(name, { name = it.take(20) }, "Player name")
        }
    }
}

/** Themes earned through the army: pick one, and choose whether its commander stands behind the main pages. */
@Composable
internal fun ThemesPanel(army: com.example.producitivityapp.data.Army) {
    val chosen = com.example.producitivityapp.ui.theme.ThemeState.chosen
    SystemPanel(Modifier.fillMaxWidth(), title = "Themes", appearDelayMs = 240) {
        Text("Earned through your army. A theme recolours the app; its commander can stand behind every main page.", style = MaterialTheme.typography.labelSmall, color = Muted)
        Spacer(Modifier.height(8.dp))
        com.example.producitivityapp.ui.theme.AppTheme.entries.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { t ->
                    val open = com.example.producitivityapp.ui.theme.Themes.unlocked(t, army)
                    val c = Color(t.glow)
                    val on = t == chosen
                    val cmd = com.example.producitivityapp.ui.theme.Themes.commander(t, army)
                    Column(
                        Modifier.weight(1f).border(if (on) 2.dp else 1.dp, c.copy(alpha = if (on) 1f else if (open) .45f else .15f))
                            .background(Color(t.deep).copy(alpha = if (open) .9f else .4f))
                            .clickable(enabled = open) { SoundFx.play(Sfx.SELECT); com.example.producitivityapp.prefs.UserPrefs.setTheme(t) }
                            .padding(10.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(t.label.uppercase(), style = MaterialTheme.typography.labelLarge, color = if (open) c else Muted)
                                Text(if (open) (if (on) "IN USE" else "TAP TO USE") else "LOCKED", style = MaterialTheme.typography.labelSmall, color = if (on) c else Muted)
                            }
                            if (open && cmd != null) com.example.producitivityapp.fx.ShadowFigure(cmd.form, cmd.grade, cmd.seed, Modifier.size(30.dp, 44.dp), animate = false)
                            else Box(Modifier.size(16.dp).background(c.copy(alpha = if (open) 1f else .3f), androidx.compose.foundation.shape.CircleShape))
                        }
                        Text(if (open) t.blurb else t.requirement, style = MaterialTheme.typography.labelSmall, color = if (open) Ice.copy(alpha = .8f) else Muted, modifier = Modifier.padding(top = 4.dp))
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        val bd = com.example.producitivityapp.ui.theme.ThemeState.backdrop
        Row(Modifier.fillMaxWidth().padding(top = 8.dp).clickable { SoundFx.play(Sfx.CLICK); com.example.producitivityapp.prefs.UserPrefs.setThemeBackdrop(!bd) }.padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(if (bd) "☑" else "☐", style = MaterialTheme.typography.titleMedium, color = Glow)
            Spacer(Modifier.width(8.dp))
            Text("Commander in the background", style = MaterialTheme.typography.labelLarge, color = Ice)
        }
    }
}

/** Atomic Habits' 1% rule: your growth index against the ideal 1.01ⁿ curve. */
@Composable
private fun GrowthPanel(log: Map<Long, com.example.producitivityapp.data.DayLog>, rest: Set<Long>, today: Long) {
    val curve = remember(log, today, rest) { com.example.producitivityapp.data.Growth.curve(log, today, rest) }
    val score = remember(log, today) { com.example.producitivityapp.data.Growth.score(log, today) }
    val last = curve.last()
    var info by remember { mutableStateOf(false) }
    if (info) com.example.producitivityapp.ui.components.SystemDialog(title = "1% Better", onDismiss = { info = false }, accent = Success, confirmText = "Got it") {
        listOf(
            "THE LINE" to "Your growth index, starting at 100 on your first day (or 30 days ago). Each day you match your recent effort it climbs 1%. " +
                "Showing up with less (a habit, a focus session, a smaller quest) holds it. A day with nothing done drops it 1%. Vacation days hold steady.",
            "THE GOLD LINE" to "A perfect run: 1% every day. Over 30 days it compounds to +35%.",
            "THE BIG NUMBER" to "This week's EXP against last week's. When last week was very small, it shows the EXP difference instead of a percentage.",
        ).forEach { (h, t) ->
            Text(h, style = MaterialTheme.typography.labelSmall, color = Success, modifier = Modifier.padding(top = 8.dp))
            Text(t, style = MaterialTheme.typography.bodyMedium, color = Ice)
        }
    }
    Box {
    SystemPanel(Modifier.fillMaxWidth(), title = "Growth · 1% Better", accent = Success, appearDelayMs = 200) {
        Row(verticalAlignment = Alignment.Bottom) {
            // A percentage only when last week had enough in it to compare with; otherwise the EXP difference.
            val up = score.change >= 0
            Text(
                (if (up) "+" else "−") + (score.pct?.let { "${kotlin.math.abs(it)}%" } ?: "${kotlin.math.abs(score.change)} EXP"),
                style = MaterialTheme.typography.displayLarge.copy(fontSize = androidx.compose.ui.unit.TextUnit(if (score.pct != null) 40f else 32f, androidx.compose.ui.unit.TextUnitType.Sp)),
                color = if (up) Success else Danger,
            )
            Spacer(Modifier.width(10.dp))
            Text("GROWTH SCORE\nlast 7 days vs the 7 before\n${score.last} EXP vs ${score.prev}", style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(bottom = 6.dp))
        }
        val since = curve.getOrNull(1)?.day
        if (since != null && curve.size < 31) Text("SINCE ${java.time.LocalDate.ofEpochDay(since).format(java.time.format.DateTimeFormatter.ofPattern("d MMM")).uppercase()}, YOUR FIRST DAY",
            style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 6.dp))
        Spacer(Modifier.height(10.dp))
        val grow = remember { androidx.compose.animation.core.Animatable(0f) }
        androidx.compose.runtime.LaunchedEffect(Unit) { grow.animateTo(1f, androidx.compose.animation.core.tween(1200)) }
        val g = grow.value
        androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(150.dp)) {
            val lo = minOf(curve.minOf { it.actual }, 95f)
            val hi = maxOf(curve.maxOf { maxOf(it.actual, it.ideal) }, 105f)
            fun y(v: Float) = size.height - (v - lo) / (hi - lo) * size.height
            fun x(i: Int) = i / (curve.size - 1f) * size.width
            // 100 baseline
            drawLine(Muted.copy(alpha = .3f), androidx.compose.ui.geometry.Offset(0f, y(100f)), androidx.compose.ui.geometry.Offset(size.width, y(100f)),
                strokeWidth = 1.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(8f, 8f)))
            val shown = (curve.size * g).toInt().coerceAtLeast(2)
            fun line(sel: (com.example.producitivityapp.data.Growth.Point) -> Float) = androidx.compose.ui.graphics.Path().apply {
                curve.take(shown).forEachIndexed { i, p -> if (i == 0) moveTo(x(i), y(sel(p))) else lineTo(x(i), y(sel(p))) }
            }
            drawPath(line { it.ideal }, Gold.copy(alpha = .6f), style = Stroke(1.5.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(10f, 6f))))
            val actual = line { it.actual }
            drawPath(actual, Success, style = Stroke(2.5.dp.toPx()))
            val lp = curve[shown - 1]
            drawCircle(Success, 4.dp.toPx(), androidx.compose.ui.geometry.Offset(x(shown - 1), y(lp.actual)))
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp, 3.dp).background(Success))
            Text("  You  %.1f".format(last.actual), style = MaterialTheme.typography.labelSmall, color = Ice)
            Spacer(Modifier.width(14.dp))
            Box(Modifier.size(10.dp, 3.dp).background(Gold))
            Text("  1%% a day  %.1f".format(last.ideal), style = MaterialTheme.typography.labelSmall, color = Ice)
        }
    }
    Text(
        "ⓘ", style = MaterialTheme.typography.titleLarge, color = Success,
        modifier = Modifier.align(Alignment.TopEnd).clickable { SoundFx.play(Sfx.CLICK); info = true }.padding(horizontal = 14.dp, vertical = 10.dp)
            .semantics { contentDescription = "How growth works" },
    )
    }
}

/** Shown when the rank badge is tapped: EXP still needed for the next hunter rank. */
@Composable
private fun RankProgress(player: Player) {
    val next = GameLogic.nextRankProgress(player)
    Column(
        Modifier.fillMaxWidth().padding(top = 12.dp).border(1.dp, rankColor(player.rank).copy(alpha = .5f))
            .background(rankColor(player.rank).copy(alpha = .06f)).padding(12.dp),
    ) {
        if (next == null) {
            Text("S-RANK REACHED", style = MaterialTheme.typography.labelLarge, color = Danger)
            Text("There is no rank above you. Only levels remain.", style = MaterialTheme.typography.labelSmall, color = Muted)
            Spacer(Modifier.height(10.dp))
            RankGallery(player)
            return@Column
        }
        val (rank, needed) = next
        val span = GameLogic.rankSpan(player) ?: 1
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("NEXT: ", style = MaterialTheme.typography.labelLarge, color = Muted)
            Text("${rank.name}-RANK · ${rank.title.uppercase()}", style = MaterialTheme.typography.labelLarge, color = rankColor(rank))
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "%,d EXP to go".format(needed),
            style = MaterialTheme.typography.titleMedium, color = Ice,
        )
        Text("Reached at LV.${rank.minLevel} · ${rank.minLevel - player.level} levels away",
            style = MaterialTheme.typography.labelSmall, color = Muted)
        Spacer(Modifier.height(8.dp))
        XpBar(1f - needed / span.toFloat(), accent = rankColor(rank))

        // Gallery: every emblem, earned ones in colour with the day they were reached.
        Spacer(Modifier.height(14.dp))
        Text("RANK GALLERY", style = MaterialTheme.typography.labelSmall, color = Muted)
        Spacer(Modifier.height(6.dp))
        RankGallery(player)

        // The whole ladder: what every rank costs from where you stand now.
        Spacer(Modifier.height(14.dp))
        Text("RANK LADDER", style = MaterialTheme.typography.labelSmall, color = Muted)
        Spacer(Modifier.height(4.dp))
        val ladder = GameLogic.rankLadder(player)
        val furthest = ladder.maxOf { it.expNeeded }.coerceAtLeast(1)
        ladder.forEach { step ->
            val c = rankColor(step.rank)
            val current = step.rank == player.rank
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(26.dp).border(if (current) 2.dp else 1.dp, if (step.reached) c else c.copy(alpha = .4f))
                        .background(if (current) c.copy(alpha = .18f) else Color.Transparent),
                    contentAlignment = Alignment.Center,
                ) { Text(step.rank.name, style = MaterialTheme.typography.labelLarge, color = if (step.reached) c else c.copy(alpha = .6f)) }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("${step.rank.title} · LV.${step.rank.minLevel}", style = MaterialTheme.typography.labelSmall, color = if (step.reached) Ice else Muted)
                    if (!step.reached) {
                        Spacer(Modifier.height(3.dp))
                        XpBar(step.expNeeded / furthest.toFloat(), height = 3.dp, accent = c.copy(alpha = .7f))
                    }
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    when {
                        current -> "CURRENT"
                        step.reached -> "✓ CLEARED"
                        else -> "%,d EXP".format(step.expNeeded)
                    },
                    style = MaterialTheme.typography.labelLarge, color = if (step.reached) c else Ice,
                )
            }
        }
    }
}

@Composable
private fun RankGallery(player: Player) {
    var selected by remember { mutableStateOf(player.rank) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Rank.entries.forEach { r ->
            val reached = player.level >= r.minLevel
            Box(
                Modifier.border(if (r == selected) 1.dp else 0.dp, if (r == selected) rankColor(r) else Color.Transparent)
                    .clickable { SoundFx.play(Sfx.SELECT, gain = .5f); selected = r }.padding(3.dp),
            ) { RankEmblem(r, 44.dp, locked = !reached, animate = r == selected) }
        }
    }
    val reached = player.level >= selected.minLevel
    val day = player.rankDays[selected]
    Text(
        if (reached) "${selected.name}-RANK · ${selected.title}" + (day?.let {
            " · reached " + java.time.LocalDate.ofEpochDay(it).format(java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy"))
        } ?: "")
        else "${selected.name}-RANK · locked · reach LV.${selected.minLevel} to awaken this emblem",
        style = MaterialTheme.typography.labelSmall, color = if (reached) rankColor(selected) else Muted,
        modifier = Modifier.padding(top = 6.dp),
    )
}

/** Pentagon chart showing how the five attributes are split. */
@Composable
private fun AttributeRadar(player: Player) {
    val values = Stat.entries.map { player.statValue(it) }
    val max = (values.maxOrNull() ?: 1).coerceAtLeast(GameLogic.BASE_STAT + 5).toFloat()
    val total = values.sum().coerceAtLeast(1)
    val grow = remember { androidx.compose.animation.core.Animatable(0f) }
    androidx.compose.runtime.LaunchedEffect(Unit) { grow.animateTo(1f, androidx.compose.animation.core.tween(900)) }
    val anim = grow.value
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall
    androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(220.dp)) {
        val c = center
        val r = size.minDimension / 2 * .62f
        fun pt(i: Int, f: Float): androidx.compose.ui.geometry.Offset {
            val a = (-PI / 2 + i * 2 * PI / 5).toFloat()
            return androidx.compose.ui.geometry.Offset(c.x + cos(a) * r * f, c.y + sin(a) * r * f)
        }
        fun poly(fs: List<Float>) = androidx.compose.ui.graphics.Path().apply {
            fs.forEachIndexed { i, f -> val p = pt(i, f); if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }
            close()
        }
        // web
        listOf(.25f, .5f, .75f, 1f).forEach { f ->
            drawPath(poly(List(5) { f }), Glow.copy(alpha = if (f == 1f) .45f else .15f), style = Stroke(1.dp.toPx()))
        }
        for (i in 0 until 5) drawLine(Glow.copy(alpha = .15f), c, pt(i, 1f))
        // values
        val shape = poly(values.map { it / max * anim })
        drawPath(shape, Violet.copy(alpha = .28f))
        drawPath(shape, Violet, style = Stroke(2.dp.toPx()))
        values.forEachIndexed { i, v -> drawCircle(Ice, 3.dp.toPx(), pt(i, v / max * anim)) }
        // labels: stat + share of the total
        Stat.entries.forEachIndexed { i, s ->
            val text = "${s.label} ${values[i]}\n${(values[i] * 100f / total).toInt()}%"
            val layout = measurer.measure(text, labelStyle.copy(color = Ice, textAlign = androidx.compose.ui.text.style.TextAlign.Center))
            val p = pt(i, 1.32f)
            drawText(layout, topLeft = androidx.compose.ui.geometry.Offset(p.x - layout.size.width / 2, p.y - layout.size.height / 2))
        }
    }
}

@Composable
private fun StatRow(player: Player, stat: Stat, canAllocate: Boolean, onAllocate: () -> Unit) {
    val trained = (player.statXp[stat] ?: 0) % GameLogic.STAT_XP_PER_POINT
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.width(56.dp)) {
            Text(stat.label, style = MaterialTheme.typography.titleMedium, color = Ice)
        }
        Column(Modifier.weight(1f)) {
            Row {
                Text(stat.full, style = MaterialTheme.typography.labelSmall, color = Muted)
                Spacer(Modifier.weight(1f))
                Text("${player.statValue(stat)}", style = MaterialTheme.typography.titleMedium, color = Ice)
            }
            Spacer(Modifier.height(4.dp))
            XpBar(trained / GameLogic.STAT_XP_PER_POINT.toFloat(), height = 4.dp, accent = Violet)
        }
        Spacer(Modifier.width(12.dp))
        Box(
            Modifier
                .size(32.dp)
                .border(1.dp, if (canAllocate) Gold else Muted.copy(alpha = 0.3f))
                .clickable(enabled = canAllocate, onClick = onAllocate),
            contentAlignment = Alignment.Center,
        ) {
            Text("+", color = if (canAllocate) Gold else Muted.copy(alpha = 0.3f), style = MaterialTheme.typography.titleMedium)
        }
    }
}
