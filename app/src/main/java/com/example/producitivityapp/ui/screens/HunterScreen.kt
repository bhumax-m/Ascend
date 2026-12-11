package com.example.producitivityapp.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.producitivityapp.data.GameState
import com.example.producitivityapp.data.ShadowLogic
import com.example.producitivityapp.fx.PlantIcon
import com.example.producitivityapp.fx.ShadowFigure
import com.example.producitivityapp.fx.Sfx
import com.example.producitivityapp.fx.SoundFx
import com.example.producitivityapp.ui.components.Avatar
import com.example.producitivityapp.ui.components.SectionTitle
import com.example.producitivityapp.ui.theme.Danger
import com.example.producitivityapp.ui.theme.Glow
import com.example.producitivityapp.ui.theme.Gold
import com.example.producitivityapp.ui.theme.Ice
import com.example.producitivityapp.ui.theme.Muted
import com.example.producitivityapp.ui.theme.Success

/** Whether the Hunter tab has something waiting: points to spend, remains to raise, a thirsty plant. */
fun hunterAttention(s: GameState): Boolean {
    val p = s.player ?: return false
    val awaiting = s.army.unlocked && s.army.offers.isNotEmpty() && ShadowLogic.ariseLeft(s.army, s.lastResetDay) > 0
    return p.statPoints > 0 || awaiting || plantViews(s).values.any { it.droop }
}

/**
 * The Hunter tab: everything about you as a player, one tap away. Four tiles (your army, the
 * Sanctuary, the Shop, your status), each saying what needs you, then themes, notes and the widget.
 */
@Composable
fun HunterScreen(
    state: GameState,
    onArmy: () -> Unit,
    onSanctuary: () -> Unit,
    onShop: () -> Unit,
    onStatus: () -> Unit,
    onNotes: () -> Unit,
    widget: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val p = state.player ?: return
    val a = state.army
    val plants = plantViews(state)
    val thirsty = plants.values.count { it.droop }
    var themes by rememberSaveable { mutableStateOf(false) }
    Column(modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val strongest = ShadowLogic.strongest(a)?.takeIf { a.unlocked }
            Tile(
                "Army", com.example.producitivityapp.fx.Void,
                when {
                    !a.unlocked -> "Not awake yet" to Muted
                    a.offers.isNotEmpty() && ShadowLogic.ariseLeft(a, state.lastResetDay) > 0 -> "${a.offers.size} awaiting ARISE" to Gold
                    else -> "${a.shadows.size} shadow${if (a.shadows.size == 1) "" else "s"}" to Muted
                },
                onArmy,
            ) {
                if (strongest != null) ShadowFigure(strongest.form, strongest.grade, strongest.seed, Modifier.size(64.dp, 92.dp))
                else Text("♜", fontSize = 44.sp, color = Muted)
            }
            Tile(
                "Sanctuary", Success,
                when {
                    state.habits.isEmpty() -> "Add a habit to plant one" to Muted
                    thirsty > 0 -> "$thirsty thirsty" to Gold
                    else -> "${state.habits.size} plant${if (state.habits.size == 1) "" else "s"}" to Muted
                },
                onSanctuary,
            ) {
                Row(verticalAlignment = Alignment.Bottom) {
                    state.habits.take(3).forEach { h -> plants[h.id]?.let { v -> PlantIcon(v.species, v.stage, Modifier.size(30.dp, 84.dp), droop = if (v.droop) .55f else 0f, seed = h.id.toInt()) } }
                    if (state.habits.isEmpty()) Text("✿", fontSize = 44.sp, color = Muted)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Tile("Shop", Gold, (state.loan?.let { "You owe ${it.owed} G" to Danger } ?: ("${p.gold} G to spend" to Muted)), onShop) {
                Text("G", fontSize = 48.sp, color = Gold, style = MaterialTheme.typography.displayLarge)
            }
            Tile("Status", Glow, (if (p.statPoints > 0) "${p.statPoints} points to spend" to Gold else "Lv ${p.level} · ${p.rank.name}-rank" to Muted), onStatus) {
                Avatar(p.avatar, 72.dp)
            }
        }

        SectionTitle("More", Muted, Modifier.padding(top = 8.dp))
        Entry("◐", "Themes", "Recolour the app; earned through your army", Glow) { themes = !themes }
        if (themes) ThemesPanel(a)
        Entry("✎", "Notes and journal", "Jot things down, see your days", Glow, onNotes)
        widget?.let { Entry("▣", "Add the Today widget", "Finish things from your home screen", Success, it) }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun RowScope.Tile(title: String, accent: Color, sub: Pair<String, Color>, onClick: () -> Unit, art: @Composable () -> Unit) {
    Column(
        Modifier.weight(1f).heightIn(min = 156.dp).background(accent.copy(alpha = .07f)).border(1.dp, accent.copy(alpha = .45f))
            .clickable { SoundFx.play(Sfx.CLICK); onClick() }.padding(12.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(96.dp), contentAlignment = Alignment.Center) { art() }
        Spacer(Modifier.weight(1f))
        Text(title.uppercase(), style = MaterialTheme.typography.titleMedium, color = Ice)
        Text(sub.first, style = MaterialTheme.typography.labelSmall, color = sub.second, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Entry(glyph: String, title: String, sub: String, color: Color, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).border(1.dp, color.copy(alpha = .25f)).clickable { SoundFx.play(Sfx.CLICK); onClick() }.padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(glyph, style = MaterialTheme.typography.titleLarge, color = color, modifier = Modifier.width(36.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Ice)
            Text(sub, style = MaterialTheme.typography.labelSmall, color = Muted)
        }
        Text("▸", color = color)
    }
}
