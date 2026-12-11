package com.example.producitivityapp.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.producitivityapp.data.Reward
import androidx.compose.ui.graphics.Color
import com.example.producitivityapp.data.GuardedApp
import com.example.producitivityapp.guard.AppGuard
import com.example.producitivityapp.ui.components.SystemButton
import com.example.producitivityapp.ui.components.SystemDialog
import com.example.producitivityapp.ui.components.SystemPanel
import com.example.producitivityapp.ui.components.XpBar
import com.example.producitivityapp.ui.theme.Danger
import com.example.producitivityapp.ui.theme.Gold
import com.example.producitivityapp.ui.theme.Ice
import com.example.producitivityapp.ui.theme.Muted
import com.example.producitivityapp.ui.theme.Success
import kotlinx.coroutines.delay

private fun clock(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s % 3600) / 60, s % 60) else "%02d:%02d".format(s / 60, s % 60)
}

@Composable
private fun MarketRow(name: String, blurb: String, price: String, enabled: Boolean, blocked: String?, onBuy: () -> Unit) {
    Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(name, color = Ice, style = MaterialTheme.typography.bodyLarge)
            Text(blurb, color = Muted, style = MaterialTheme.typography.labelSmall)
            Text(blocked ?: price, color = if (blocked != null) Muted else Gold, style = MaterialTheme.typography.labelSmall)
        }
        Spacer(Modifier.width(8.dp))
        SystemButton("Buy", onBuy, enabled = enabled, accent = com.example.producitivityapp.fx.Void)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ShopScreen(
    gold: Int,
    rewards: List<Reward>,
    onBuy: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    onAdd: () -> Unit,
    onEdit: (Reward) -> Unit,
    modifier: Modifier = Modifier,
    /** Price of the next mana crystal, or null before the shadow army awakens. */
    crystalCost: Int? = null,
    onBuyCrystal: () -> Unit = {},
    /** The army, for the Shadow Market's other goods (null before it awakens). */
    army: com.example.producitivityapp.data.Army? = null,
    onBuyMarket: (com.example.producitivityapp.data.MarketItem) -> Unit = {},
    /** The whole game, for the devil's loan (null hides it). */
    state: com.example.producitivityapp.data.GameState? = null,
    onBorrow: (Int) -> Unit = {},
    onRepay: (Int) -> Unit = {},
) {
    var pendingDelete by remember { mutableStateOf<Reward?>(null) }
    var editing by remember { mutableStateOf<Reward?>(null) }

    Column(
        modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        // A debt comes first, then your own rewards; app time, the Shadow Market and the devil's offer below.
        if (state?.loan != null) DevilPanel(state, onBorrow, onRepay)
        SystemPanel(Modifier.fillMaxWidth(), title = "Shop", accent = Gold) {
            Text("Balance: $gold G", color = Gold, style = MaterialTheme.typography.titleMedium)
            Text("Spend gold on real-life rewards you've earned.", color = Muted, style = MaterialTheme.typography.labelSmall)
            Spacer(Modifier.padding(6.dp))
            if (rewards.isEmpty()) Text("The shop is empty. Stock it with rewards.", color = Muted)
            rewards.forEach { r ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .combinedClickable(onClick = { com.example.producitivityapp.fx.SoundFx.play(com.example.producitivityapp.fx.Sfx.CLICK); editing = r }, onLongClick = { pendingDelete = r })
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(r.title, color = Ice, style = MaterialTheme.typography.bodyLarge)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${r.cost} G", color = Gold, style = MaterialTheme.typography.labelSmall)
                            if (r.isPass) {
                                val c = Color(r.passApp.argb)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "▶ ${r.passMinutes} MIN ${r.passApp.label.uppercase()}",
                                    color = c, style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.border(1.dp, c.copy(alpha = .5f)).padding(horizontal = 4.dp),
                                )
                            }
                        }
                        // Borrowed gold buys only so many passes.
                        if (state?.loan != null && r.isPass && gold >= r.cost && com.example.producitivityapp.data.Devil.usesBorrowed(state, r.cost)) Text(
                            com.example.producitivityapp.data.Devil.passBlock(state, r)
                                ?: "Borrowed gold: pass ${state.loan.passes + 1} of ${com.example.producitivityapp.data.Devil.MAX_PASSES}",
                            color = com.example.producitivityapp.fx.DevilEmber, style = MaterialTheme.typography.labelSmall,
                        )
                        // Minor note: which attribute this treat costs.
                        if (r.hasPenalty) {
                            Text(
                                "▼ ${r.penaltyStat!!.full} −${r.penaltyPoints}",
                                color = Danger.copy(alpha = .75f),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    SystemButton("Buy", { onBuy(r.id) }, enabled = gold >= r.cost && (state == null || com.example.producitivityapp.data.Devil.passBlock(state, r) == null), accent = Gold)
                }
            }
        }
        SystemButton("+ New Reward", onAdd, Modifier.fillMaxWidth(), accent = Gold)
        Text(
            "Tap a reward to edit it · long-press to remove it.",
            style = MaterialTheme.typography.labelSmall,
            color = Muted,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
        AppGatesPanel()

        crystalCost?.let { cost ->
            SystemPanel(Modifier.fillMaxWidth(), title = "Shadow Market", accent = com.example.producitivityapp.fx.Void) {
                army?.let { a -> Text("Mana ${a.mana} / ${a.maxMana}" + if (a.runes > 0) " · ${a.runes} rune${if (a.runes == 1) "" else "s"} held" else "",
                    color = com.example.producitivityapp.fx.Void, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(bottom = 6.dp)) }
                MarketRow(
                    "Mana Crystal",
                    "+${com.example.producitivityapp.data.ShadowLogic.CRYSTAL_MANA} max mana, for good: hold and summon more shadows.",
                    "$cost G · each crystal costs more", gold >= cost, null, onBuyCrystal,
                )
                army?.let { a ->
                    com.example.producitivityapp.data.MarketItem.entries.forEach { item ->
                        val blocked = com.example.producitivityapp.data.ShadowLogic.marketBlock(a, item)
                        MarketRow(item.label, item.blurb, "${item.price} G", gold >= item.price && blocked == null, blocked) { onBuyMarket(item) }
                    }
                }
            }
        }

        if (state != null && state.loan == null) DevilPanel(state, onBorrow, onRepay)
    }

    editing?.let { r ->
        AddRewardDialog(
            onDismiss = { editing = null },
            onCreate = { title, cost, minutes, app, stat, pts ->
                onEdit(r.copy(title = title, cost = cost, passMinutes = minutes, passApp = app, penaltyStat = stat, penaltyPoints = pts))
            },
            initial = r,
        )
    }

    pendingDelete?.let { r ->
        SystemDialog(
            title = "Remove Reward",
            accent = Danger,
            onDismiss = { pendingDelete = null },
            confirmText = "Remove",
            dismissText = "Cancel",
            onConfirm = { onDelete(r.id); pendingDelete = null },
        ) {
            Text("Remove \"${r.title}\" from the shop?", color = Ice)
        }
    }
}

/** Every locked app and its remaining pass time, measured from the phone's own screen-time records. */
@Composable
private fun AppGatesPanel() {
    val context = LocalContext.current
    val version by AppGuard.version.collectAsState()
    val tick by produceState(0L) { while (true) { value = System.currentTimeMillis(); delay(1000) } }
    val shown = remember(version, tick / 5000) {
        GuardedApp.entries.filter { AppGuard.lockEnabled(it) || AppGuard.hasPass(it) }
    }
    val service = remember(tick / 3000) { AppGuard.serviceEnabled(context) }
    val usage = remember(tick / 3000) { AppGuard.hasUsageAccess(context) }
    if (shown.isEmpty()) return

    SystemPanel(Modifier.fillMaxWidth(), title = "App Gates", accent = Danger, animate = false) {
        shown.forEachIndexed { i, a ->
            val c = Color(a.argb)
            val remaining = remember(version, tick) { AppGuard.remainingMs(a) }
            val total = remember(version) { AppGuard.totalMs(a) }
            if (i > 0) Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(a.label.uppercase(), style = MaterialTheme.typography.labelLarge, color = c, modifier = Modifier.weight(1f))
                if (remaining > 0) {
                    Text(clock(remaining), style = MaterialTheme.typography.titleMedium, color = Ice)
                    Spacer(Modifier.width(6.dp))
                    Text("LEFT", style = MaterialTheme.typography.labelSmall, color = c)
                } else {
                    Text("SEALED", style = MaterialTheme.typography.labelLarge, color = Danger)
                }
            }
            Spacer(Modifier.height(4.dp))
            XpBar(if (remaining > 0) remaining / total.coerceAtLeast(1).toFloat() else 0f, accent = c, height = 5.dp)
        }
        Text(
            "Each pass counts down only while its app is on screen. Sealed apps open again when you buy their pass.",
            style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 8.dp),
        )
        if (!service || !usage) {
            Spacer(Modifier.height(10.dp))
            Column(Modifier.fillMaxWidth().background(Gold.copy(alpha = .08f)).border(1.dp, Gold.copy(alpha = .4f)).padding(10.dp)) {
                if (!service) {
                    Text("Lock service is OFF: apps can't be closed.", style = MaterialTheme.typography.labelSmall, color = Gold)
                    SystemButton("Turn on lock service", {
                        runCatching { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                    }, Modifier.fillMaxWidth().padding(top = 6.dp), accent = Gold)
                }
                if (!usage) {
                    if (!service) Spacer(Modifier.height(8.dp))
                    Text("Usage access is OFF: time is estimated by the lock service.", style = MaterialTheme.typography.labelSmall, color = Gold)
                    SystemButton("Allow usage access", {
                        runCatching { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
                    }, Modifier.fillMaxWidth().padding(top = 6.dp), accent = Gold)
                }
            }
        } else {
            Text("● Lock active · tracking phone screen time", style = MaterialTheme.typography.labelSmall, color = Success, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

