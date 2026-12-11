package com.example.producitivityapp.ui.screens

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import com.example.producitivityapp.data.Devil
import com.example.producitivityapp.data.GameState
import com.example.producitivityapp.fx.ChainedShadow
import com.example.producitivityapp.fx.DevilEmber
import com.example.producitivityapp.fx.FullScreenCanvas
import com.example.producitivityapp.fx.Sfx
import com.example.producitivityapp.fx.SoundFx
import com.example.producitivityapp.fx.drawDevil
import com.example.producitivityapp.fx.rememberDevilArt
import com.example.producitivityapp.ui.components.SystemButton
import com.example.producitivityapp.ui.components.SystemDialog
import com.example.producitivityapp.ui.components.SystemPanel
import com.example.producitivityapp.ui.components.XpBar
import com.example.producitivityapp.ui.theme.Danger
import com.example.producitivityapp.ui.theme.Gold
import com.example.producitivityapp.ui.theme.Ice
import com.example.producitivityapp.ui.theme.Muted
import com.example.producitivityapp.ui.theme.Success
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** "due today", "due in 3 days", "2 days late". */
internal fun dueText(s: GameState): String {
    val d = Devil.daysLeft(s)
    return when {
        d > 1 -> "due in $d days"
        d == 1 -> "due tomorrow"
        d == 0 -> "due today"
        else -> "${-d} day${if (d == -1) "" else "s"} late"
    }
}

/** The devil's corner of the Shop: take a loan, or pay it back. */
@Composable
internal fun DevilPanel(state: GameState, onBorrow: (Int) -> Unit, onRepay: (Int) -> Unit) {
    val p = state.player ?: return
    SystemPanel(Modifier.fillMaxWidth(), title = "The Devil's Loan", accent = DevilEmber, animate = false) {
        val art = rememberDevilArt()
        Box(Modifier.fillMaxWidth().height(160.dp).clipToBounds()) {
            FullScreenCanvas { drawDevil(Offset(center.x, size.height * 1.58f), size.height * 1.36f, 0f, 1f, 1f, if (state.loan?.late == true) 1f else .75f, art) }
        }
        Spacer(Modifier.height(10.dp))
        if (state.loan == null) Offer(state, onBorrow) else Debt(state, p.gold, onRepay)
    }
}

@Composable
private fun Offer(state: GameState, onBorrow: (Int) -> Unit) {
    val max = Devil.limit(state.player!!.rank)
    var amount by rememberSaveable { mutableIntStateOf(max / 20 * 10) }
    var confirm by remember { mutableStateOf(false) }
    val sum = amount.coerceIn(Devil.STEP, max)
    val block = Devil.block(state)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        Step("−", sum > Devil.STEP) { amount = sum - Devil.STEP }
        Text("$sum G", style = MaterialTheme.typography.headlineMedium, color = Gold, modifier = Modifier.padding(horizontal = 24.dp))
        Step("+", sum < max) { amount = (sum + Devil.STEP).coerceAtMost(max) }
    }
    Text("Up to $max G at ${state.player.rank.name}-rank", style = MaterialTheme.typography.labelSmall, color = Muted,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
    Spacer(Modifier.height(10.dp))
    Term("Owed tomorrow", "${Devil.owedAfter(sum, 1)} G")
    Term("Owed on day ${Devil.TERM}", "${Devil.owedAfter(sum, Devil.TERM)} G")
    Term("App passes it can buy", "${Devil.MAX_PASSES}")
    Spacer(Modifier.height(10.dp))
    SystemButton(block ?: "Borrow $sum G", { confirm = true }, Modifier.fillMaxWidth(), enabled = block == null, accent = DevilEmber)
    if (confirm) SystemDialog(
        title = "Sign the deal?", accent = DevilEmber, onDismiss = { confirm = false }, confirmText = "Sign", dismissText = "Walk away",
        onConfirm = { confirm = false; onBorrow(sum) },
    ) {
        Text("$sum G now. The debt grows ${Devil.RATE}% every midnight and is due in ${Devil.TERM} days (${Devil.owedAfter(sum, Devil.TERM)} G by then). Pay early to owe less.",
            style = MaterialTheme.typography.bodyLarge, color = Ice)
        Spacer(Modifier.height(10.dp))
        Text(
            "If you're late, he takes half of all gold you earn" + (if (state.army.unlocked) " and holds your strongest shadow" else "") + " until it's paid.",
            style = MaterialTheme.typography.bodyLarge, color = Danger,
        )
        Spacer(Modifier.height(10.dp))
        Text("Your own gold is spent first. Borrowed gold can pay for ${Devil.MAX_PASSES} app passes.", style = MaterialTheme.typography.labelLarge, color = Muted)
    }
}

@Composable
private fun Debt(state: GameState, gold: Int, onRepay: (Int) -> Unit) {
    val l = state.loan ?: return
    val c = if (l.late) Danger else DevilEmber
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        Text("You owe ${l.owed} G", style = MaterialTheme.typography.titleLarge, color = c, modifier = Modifier.weight(1f))
        Text(dueText(state), style = MaterialTheme.typography.labelLarge, color = c)
    }
    Spacer(Modifier.height(6.dp))
    XpBar(l.paid / (l.paid + l.owed).coerceAtLeast(1).toFloat(), accent = Success, height = 5.dp)
    Spacer(Modifier.height(8.dp))
    Term("Borrowed", "${l.principal} G")
    Term("Paid so far", "${l.paid} G")
    if (!l.late) Term("Pay by", LocalDate.ofEpochDay(l.dueDay).format(DateTimeFormatter.ofPattern("EEE d MMM")))
    Term("Tomorrow it becomes", "${Devil.grow(l.owed, l.principal)} G")
    Term("App passes bought with it", "${l.passes} / ${Devil.MAX_PASSES}")
    if (l.late) Column(Modifier.fillMaxWidth().padding(top = 8.dp).background(Danger.copy(alpha = .08f)).border(1.dp, Danger.copy(alpha = .4f)).padding(10.dp)) {
        Text("Overdue: half of all gold you earn goes to him until this is paid.", style = MaterialTheme.typography.labelLarge, color = Danger)
        state.army.hostage?.let { h ->
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                ChainedShadow(h.snap, Modifier.size(56.dp, 76.dp))
                Spacer(Modifier.width(10.dp))
                Text("He holds ${h.displayName}.", style = MaterialTheme.typography.labelLarge, color = Ice)
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    val all = gold >= l.owed
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SystemButton("Pay 10 G", { onRepay(10) }, Modifier.weight(1f), enabled = gold > 0, accent = DevilEmber)
        SystemButton(if (all) "Pay all ${l.owed} G" else "Pay $gold G".takeIf { gold > 0 } ?: "No gold", { onRepay(l.owed) }, Modifier.weight(1.4f), enabled = gold > 0, accent = Success)
    }
}

@Composable
private fun Step(sign: String, on: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).border(1.dp, DevilEmber.copy(alpha = if (on) .8f else .2f)).clickable(enabled = on) { SoundFx.play(Sfx.SELECT, gain = .6f); onClick() },
        contentAlignment = Alignment.Center,
    ) { Text(sign, style = MaterialTheme.typography.titleLarge, color = if (on) DevilEmber else Muted) }
}

@Composable
private fun Term(name: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(name, style = MaterialTheme.typography.labelLarge, color = Muted, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.labelLarge, color = Ice)
    }
}

/** The debt, as one line on the Today page. Tap to pay. */
@Composable
internal fun DebtLine(state: GameState, onOpen: () -> Unit) {
    val l = state.loan ?: return
    val c = if (l.late) Danger else DevilEmber
    Row(
        Modifier.fillMaxWidth().heightIn(min = 44.dp).background(c.copy(alpha = .08f)).border(1.dp, c.copy(alpha = .5f))
            .clickable { SoundFx.play(Sfx.CLICK, gain = .5f); onOpen() }.padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("You owe the devil ${l.owed} G", style = MaterialTheme.typography.labelLarge, color = Ice)
            Text(if (l.late) "Overdue: half your gold goes to him" else dueText(state).replaceFirstChar { it.uppercase() } + " · +${Devil.RATE}% at midnight",
                style = MaterialTheme.typography.labelSmall, color = c)
        }
        Text("PAY ▸", style = MaterialTheme.typography.labelLarge, color = c)
    }
}
