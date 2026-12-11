package com.example.producitivityapp.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.producitivityapp.data.GameState
import com.example.producitivityapp.data.Habit
import com.example.producitivityapp.data.SanctuaryLogic
import com.example.producitivityapp.data.ShadowLogic
import com.example.producitivityapp.data.Species
import com.example.producitivityapp.data.Stage
import com.example.producitivityapp.fx.PlantIcon
import com.example.producitivityapp.fx.ShadowFigure
import com.example.producitivityapp.fx.Sfx
import com.example.producitivityapp.fx.SoundFx
import com.example.producitivityapp.fx.drawPlant
import com.example.producitivityapp.fx.lurkers
import com.example.producitivityapp.fx.nightSky
import com.example.producitivityapp.ui.components.SystemDialog
import com.example.producitivityapp.ui.components.XpBar
import com.example.producitivityapp.ui.theme.Danger
import com.example.producitivityapp.ui.theme.Gold
import com.example.producitivityapp.ui.theme.Ice
import com.example.producitivityapp.ui.theme.Muted
import com.example.producitivityapp.ui.theme.Success

/** One habit's plant, as the Habits page shows it. */
data class PlantView(val species: Species, val stage: Stage, val droop: Boolean, val care: Int)

fun plantViews(s: GameState): Map<Long, PlantView> = s.habits.associate { h ->
    val p = SanctuaryLogic.plant(s, h)
    val care = SanctuaryLogic.care(h, p)
    h.id to PlantView(SanctuaryLogic.species(h, p), SanctuaryLogic.stage(care), SanctuaryLogic.drooping(h, s.lastResetDay), care)
}

/**
 * The Sanctuary: a night garden with a plant for every habit and the shadows guarding them. Tap
 * a plot to choose its plant or its guard.
 */
@Composable
fun SanctuaryScreen(state: GameState, onClose: () -> Unit, onGuard: (Long, Long) -> Unit, onSpecies: (Long, Species?) -> Unit) {
    BackHandler { SoundFx.play(Sfx.PANEL_CLOSE); onClose() }
    val clock by rememberInfiniteTransition(label = "night").animateFloat(0f, 600f, infiniteRepeatable(tween(600_000, easing = LinearEasing)), label = "t")
    val guards = SanctuaryLogic.guards(state)
    val views = plantViews(state)
    var open by remember { mutableStateOf<Habit?>(null) }
    Box(Modifier.fillMaxSize().background(Color(0xFF040812))) {
        // The moon sits low behind the text at the bottom, not behind a plot.
        Canvas(Modifier.fillMaxSize()) { nightSky(clock, moonAt = Offset(size.width * .82f, size.height * .86f)) }
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("✕", style = MaterialTheme.typography.titleMedium, color = Muted, modifier = Modifier.clickable { SoundFx.play(Sfx.PANEL_CLOSE); onClose() }.padding(10.dp))
                Spacer(Modifier.weight(1f))
                Text("SANCTUARY", style = MaterialTheme.typography.headlineMedium, color = Ice)
                Spacer(Modifier.weight(1f))
                Spacer(Modifier.width(44.dp))
            }
            val thirsty = views.values.count { it.droop }
            val guarded = guards.values.count { it != null }
            Text(
                "${state.habits.size} plant${if (state.habits.size == 1) "" else "s"} · $guarded guarded" + if (thirsty > 0) " · $thirsty thirsty" else "",
                style = MaterialTheme.typography.labelLarge, color = if (thirsty > 0) Gold else Muted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
            )
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (state.habits.isEmpty()) Text("Every habit plants a seed here. Add a habit and check in to grow it.", style = MaterialTheme.typography.bodyLarge, color = Muted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 60.dp))
                if (!state.army.unlocked && state.habits.isNotEmpty()) Text(
                    "Nothing guards your garden yet. When the first plant sprouts, something will come for it, and the shadows will answer.",
                    style = MaterialTheme.typography.labelLarge, color = Gold, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
                )
                state.habits.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { h -> Plot(h, views.getValue(h.id), guards[h.id], clock, Modifier.weight(1f)) { SoundFx.play(Sfx.CLICK); open = h } }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
                Text(
                    "Checking in waters a plant. Seed → sprout at ${Stage.SPROUT.at} check-ins, bud at ${Stage.BUD.at}, bloom at ${Stage.BLOOM.at}, grown at ${Stage.GROWN.at}. " +
                        "Miss a day and it droops; miss twice and monsters raid it at night. A guard drives them off; an unguarded plant loses ${SanctuaryLogic.RAID_LOSS} check-ins of growth. Nothing here dies.",
                    style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 8.dp),
                )
                Spacer(Modifier.height(20.dp))
            }
        }
    }
    open?.let { h -> PlotSheet(state, h, guards[h.id], onDismiss = { open = null }, onGuard = { onGuard(h.id, it) }, onSpecies = { onSpecies(h.id, it) }) }
}

@Composable
private fun Plot(h: Habit, v: PlantView, guard: com.example.producitivityapp.data.Shadow?, clock: Float, modifier: Modifier, onClick: () -> Unit) {
    val c = Color(v.species.argb)
    Column(modifier.border(1.dp, c.copy(alpha = if (v.droop) .25f else .45f)).background(Color(0xFF071022).copy(alpha = .55f)).clickable(onClick = onClick).padding(8.dp)) {
        Box(Modifier.fillMaxWidth().height(150.dp)) {
            Canvas(Modifier.fillMaxSize()) {
                val base = Offset(size.width * (if (guard != null) .40f else .5f), size.height * .95f)
                if (v.droop) lurkers(Offset(size.width * .55f, size.height * .55f), size.width * .5f, clock, .9f, seed = h.id.toInt(), count = 2)
                drawPlant(v.species, v.stage, base, size.height * .92f, clock, if (v.droop) .55f else 0f, h.id.toInt())
            }
            guard?.let { g -> ShadowFigure(g.form, g.grade, g.seed, Modifier.align(Alignment.BottomEnd).size(48.dp, 72.dp)) }
        }
        Text(h.name, style = MaterialTheme.typography.labelLarge, color = Ice, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("${v.species.label} · ${v.stage.label}" + if (v.droop) " · thirsty" else "", style = MaterialTheme.typography.labelSmall, color = if (v.droop) Gold else c)
        XpBar(SanctuaryLogic.progress(v.care), accent = c, height = 4.dp, modifier = Modifier.padding(top = 4.dp))
        val next = SanctuaryLogic.next(v.care)
        Text(next?.let { "${it.label} in ${it.at - v.care} check-in${if (it.at - v.care == 1) "" else "s"}" } ?: "Fully grown", style = MaterialTheme.typography.labelSmall, color = Muted)
        Text(guard?.let { "Guard: ${it.displayName}" } ?: "Unguarded", style = MaterialTheme.typography.labelSmall, color = if (guard != null) Success else Danger.copy(alpha = .8f), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun PlotSheet(state: GameState, h: Habit, guard: com.example.producitivityapp.data.Shadow?, onDismiss: () -> Unit, onGuard: (Long) -> Unit, onSpecies: (Species?) -> Unit) {
    val p = SanctuaryLogic.plant(state, h)
    val sp = SanctuaryLogic.species(h, p)
    val care = SanctuaryLogic.care(h, p)
    val c = Color(sp.argb)
    SystemDialog(title = h.name, onDismiss = onDismiss, accent = c, confirmText = "Done") {
        Box(Modifier.fillMaxWidth().height(150.dp), contentAlignment = Alignment.Center) { PlantIcon(sp, SanctuaryLogic.stage(care), Modifier.size(130.dp, 150.dp), seed = h.id.toInt()) }
        Text("${sp.label} · ${SanctuaryLogic.stage(care).label} · $care check-ins", style = MaterialTheme.typography.labelLarge, color = c)
        Text(sp.blurb, style = MaterialTheme.typography.labelSmall, color = Muted)
        if (p.defended > 0 || p.losses > 0) Text("Raids: ${p.defended} defended, ${p.losses} lost", style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(10.dp))
        SectionLabel("Plant", c)
        Species.entries.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { s -> Choice(s.label.uppercase(), s == sp, Color(s.argb)) { onSpecies(if (s == Species.of(h.stat)) null else s) } }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        SectionLabel("Guard", c)
        if (!state.army.unlocked) Text("Your army hasn't awakened yet.", style = MaterialTheme.typography.labelSmall, color = Muted)
        else {
            Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Choice("AUTO", p.guardId == 0L, c) { onGuard(0) }
                Choice("NONE", p.guardId == -1L, Danger) { onGuard(-1) }
            }
            Text(guard?.let { "Now: ${it.displayName} (${it.form.label}, ${it.grade.label})" } ?: "Now: no one", style = MaterialTheme.typography.labelSmall, color = if (guard != null) Success else Danger)
            val ready = ShadowLogic.active(state.army).filter { !it.injured }.sortedByDescending { it.might }
            ready.take(8).forEach { s ->
                val on = p.guardId == s.id
                Row(Modifier.fillMaxWidth().padding(top = 6.dp).border(1.dp, c.copy(alpha = if (on) .9f else .2f)).clickable { SoundFx.play(Sfx.SELECT); onGuard(s.id) }.padding(6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    ShadowFigure(s.form, s.grade, s.seed, Modifier.size(26.dp, 38.dp), animate = false)
                    Spacer(Modifier.width(8.dp))
                    Text(s.displayName, style = MaterialTheme.typography.labelLarge, color = Ice, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text("${s.form.label} · ${s.grade.label}", style = MaterialTheme.typography.labelSmall, color = Muted)
                }
            }
            Text("Guardians are picked first for AUTO. Injured or dormant shadows can't stand guard.", style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 6.dp))
        }
    }
}
