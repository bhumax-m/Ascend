package com.example.producitivityapp.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import com.example.producitivityapp.fx.shake
import com.example.producitivityapp.fx.shockwave
import kotlinx.coroutines.delay
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow as TextShadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.producitivityapp.data.Army
import com.example.producitivityapp.data.ExtractionOffer
import com.example.producitivityapp.data.Habit
import com.example.producitivityapp.data.Player
import com.example.producitivityapp.data.Shadow
import com.example.producitivityapp.data.ShadowForm
import com.example.producitivityapp.data.ShadowGrade
import com.example.producitivityapp.data.ShadowLogic
import com.example.producitivityapp.data.Stat
import com.example.producitivityapp.fx.FullScreenCanvas
import com.example.producitivityapp.fx.Haptics
import com.example.producitivityapp.fx.ShadowFigure
import com.example.producitivityapp.fx.ShadowSound
import com.example.producitivityapp.fx.Sfx
import com.example.producitivityapp.fx.SoundFx
import com.example.producitivityapp.fx.Void
import com.example.producitivityapp.fx.easeOut
import com.example.producitivityapp.fx.gradeTint
import com.example.producitivityapp.fx.groundFog
import com.example.producitivityapp.fx.seg
import com.example.producitivityapp.fx.smokeColumns
import com.example.producitivityapp.ui.components.SystemButton
import com.example.producitivityapp.ui.theme.Danger
import com.example.producitivityapp.ui.theme.Gold
import com.example.producitivityapp.ui.theme.Ice
import com.example.producitivityapp.ui.theme.Muted
import com.example.producitivityapp.ui.theme.Success
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

private enum class RealmTab(val label: String) { ARMY("ARMY"), AWAITING("AWAITING"), FALLEN("FALLEN") }

/**
 * The Shadow Realm: the army standing in formation on a dark field. Opened by swiping up on the
 * bottom bar, or by typing ARISE in Quick Gate.
 */
@Composable
fun ShadowRealm(
    army: Army,
    player: Player,
    habits: List<Habit>,
    today: Long,
    onClose: () -> Unit,
    onExtract: (Long) -> Unit,
    onDismissOffer: (Long) -> Unit,
    onHeal: (Long) -> Unit,
    onRelease: (Long) -> Unit,
    onRename: (Long, String) -> Unit,
    onRevive: (Int) -> Unit,
) {
    BackHandler { SoundFx.play(Sfx.PANEL_CLOSE); onClose() }
    val open = remember { Animatable(0f) }
    val clock = remember { Animatable(0f) }
    val shake = remember { com.example.producitivityapp.fx.ShakeState() }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // ---- the opening: the ground groans, a rift of violet light tears the dark in two, the army rises.
    LaunchedEffect(Unit) {
        SoundFx.play(Sfx.REALM_RUMBLE)
        Haptics.heartbeat()
        launch { shake.shake(.12f, 1100) }
        launch {
            delay(300); SoundFx.play(Sfx.REALM_GATE)
            delay(880); Haptics.heavy(); launch { shake.shake(1.1f, 700) }
            SoundFx.play(Sfx.REALM_OPEN, gain = .7f)
            delay(250); SoundFx.play(Sfx.SHADOW_WHISPER)
            launch { ShadowSound.marching(.9f) }
            // The eyes light, rank by rank.
            val rows = if (army.unlocked) (1 + army.shadows.size / 4).coerceIn(1, 3) else 0
            delay(450)
            repeat(rows) { SoundFx.play(Sfx.EYES_IGNITE, rate = 1f + it * .08f, gain = .7f); delay(240) }
        }
        open.animateTo(OPENING_MS, tween(OPENING_MS.toInt(), easing = LinearEasing))
    }
    LaunchedEffect(Unit) { clock.animateTo(600_000f, tween(600_000, easing = LinearEasing)) }
    val t = open.value
    var tab by rememberSaveable { mutableStateOf(RealmTab.ARMY) }
    // The open deck: the tapped shadow, or the tapped place on the Fallen Wall.
    var selected by remember { mutableStateOf<Long?>(null) }
    var selectedFallen by remember { mutableStateOf<Int?>(null) }
    // First visit after awakening: the Shadow Army guide.
    var guide by remember { mutableIntStateOf(if (army.unlocked && !com.example.producitivityapp.prefs.UserPrefs.armyGuideSeen) 0 else -1) }
    var guideDid by remember { mutableStateOf(false) }
    var fighting by remember { mutableStateOf(false) }
    fun endGuide() { guide = -1; guideDid = false; com.example.producitivityapp.prefs.UserPrefs.armyGuideSeen = true; tab = RealmTab.ARMY }
    fun nextStep() { guideDid = false; if (guide >= ARMY_GUIDE.lastIndex) endGuide() else guide++ }
    /** Something the guide may be waiting for has happened. */
    fun did(action: String) { if (ARMY_GUIDE.getOrNull(guide)?.action == action) guideDid = true }
    LaunchedEffect(guide) { ARMY_GUIDE.getOrNull(guide)?.let { st -> RealmTab.entries.find { it.name == st.tab }?.let { tab = it } } }
    LaunchedEffect(guideDid) { if (guideDid) { SoundFx.play(Sfx.STAT_UP, gain = .5f); delay(700); nextStep() } }
    val asking = ARMY_GUIDE.getOrNull(guide)?.action.takeIf { !guideDid }

    Box(
        Modifier.fillMaxSize().background(Color.Black).shake(shake)
            // Tap during the opening to skip it.
            .pointerInput(Unit) { detectTapGestures { if (open.value < OPENING_MS - 400f) scope.launch { open.snapTo(OPENING_MS - 400f) } } },
    ) {
        FullScreenCanvas {
            groundFog(clock.value, .8f * seg(t, 1100f, 600f))
            smokeColumns(.18f + .6f * (1 - seg(t, 1400f, 1600f)), clock.value, seed = 13, count = 16, alpha = .9f * seg(t, 1100f, 300f))
            drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, Void.copy(alpha = .08f))))
        }
        if (!army.unlocked) {
            LockedRealm(army, player, (t - 1200f).coerceAtLeast(0f), onClose)
            RealmGate(t)
            return@Box
        }
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            // ---- header
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("✕", style = MaterialTheme.typography.titleMedium, color = Muted,
                    modifier = Modifier.clickable { SoundFx.play(Sfx.PANEL_CLOSE); onClose() }.padding(10.dp))
                Spacer(Modifier.weight(1f))
                Text("SHADOW REALM", style = MaterialTheme.typography.headlineMedium.copy(shadow = TextShadow(Void, blurRadius = 24f)), color = Ice,
                    modifier = Modifier.alpha(seg(t, 1300f, 500f)))
                Spacer(Modifier.weight(1f))
                Text("?", style = MaterialTheme.typography.titleMedium, color = Muted,
                    modifier = Modifier.clickable { SoundFx.play(Sfx.CLICK, gain = .6f); guide = 0 }.padding(horizontal = 14.dp, vertical = 10.dp))
            }
            ManaHeader(army, Modifier.padding(horizontal = 16.dp).alpha(seg(t, 1450f, 500f)))
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).alpha(seg(t, 1550f, 400f)), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                RealmTab.entries.forEach { tb ->
                    val count = when (tb) { RealmTab.ARMY -> army.shadows.size; RealmTab.AWAITING -> army.offers.size; RealmTab.FALLEN -> army.fallen.size }
                    val on = tb == tab
                    Text(
                        "${tb.label} $count", style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
                        color = if (on) Ice else Muted,
                        modifier = Modifier.weight(1f).border(1.dp, if (on) Void else Muted.copy(alpha = .25f))
                            .background(if (on) Void.copy(alpha = .18f) else Color.Transparent)
                            .tourTarget(asking == "tab:${tb.name}")
                            .clickable { SoundFx.play(Sfx.CLICK, gain = .6f); tab = tb; did("tab:${tb.name}") }.padding(vertical = 8.dp),
                    )
                }
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                when (tab) {
                    RealmTab.ARMY -> Formation(army, (t - 1100f).coerceAtLeast(0f)) { selected = it }
                    RealmTab.AWAITING -> Awaiting(army, player, today, onExtract, onDismissOffer)
                    RealmTab.FALLEN -> FallenWall(army) { selectedFallen = it }
                }
                Spacer(Modifier.height(30.dp))
            }
        }
        RealmGate(t)
        if (guide >= 0 && t >= OPENING_MS - 400f && !fighting) TourOverlay(
            guide, onNext = ::nextStep, onBack = { guideDid = false; guide-- }, onSkip = ::endGuide,
            steps = ARMY_GUIDE, accent = Void, did = guideDid,
            practice = { st ->
                if (st.action == "fight") SystemButton("⚔ Fight", { SoundFx.play(Sfx.RAID_ENTER, gain = .7f); fighting = true },
                    Modifier.fillMaxWidth().padding(top = 10.dp).tourTarget(asking == "fight"), accent = Danger, playSound = false)
                if (st.action == "bar") RealmBarPicture(army.offers.size)
            },
        )
        if (fighting) {
            BackHandler { fighting = false }
            com.example.producitivityapp.fx.TutorialBattle(army) { fighting = false; did("fight") }
        }
    }

    selected?.let { id ->
        val deck = formationOrder(army).map { DeckCard(it) }
        ShadowDeckDialog(
            deck, deck.indexOfFirst { it.shadow.id == id }.coerceAtLeast(0), army, habits, onDismiss = { selected = null; did("card") }, onHeal = onHeal,
            onRelease = { onRelease(it); selected = null }, onRename = onRename,
        )
    }
    selectedFallen?.let { at ->
        val deck = wallOrder(army).map { (i, f) -> DeckCard(f.shadow, f, i) }
        ShadowDeckDialog(
            deck, deck.indexOfFirst { it.index == at }.coerceAtLeast(0), army, habits, onDismiss = { selectedFallen = null },
            onRevive = { onRevive(it); selectedFallen = null },
        )
    }
}

private const val OPENING_MS = 3000f

/** For the guide: the bottom of any page, with the Shadow Realm bar above the tabs and a tap on it. */
@Composable
private fun RealmBarPicture(awaiting: Int) {
    val p by rememberInfiniteTransition(label = "bar").animateFloat(0f, 1f, infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "p")
    Column(Modifier.fillMaxWidth().padding(top = 10.dp).border(1.dp, Muted.copy(alpha = .3f)).background(Color(0xFF070B16))) {
        Text("ANY PAGE", style = MaterialTheme.typography.labelSmall, color = Muted.copy(alpha = .6f), textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp))
        // The bottom tabs, with HUNTER pointed out and tapped; awaiting remains put a gold dot on it.
        Row(Modifier.fillMaxWidth().border(1.dp, Muted.copy(alpha = .2f)).padding(vertical = 8.dp)) {
            listOf("QUESTS", "FOCUS", "TODAY", "PLAN", "HUNTER").forEach { t ->
                val on = t == "HUNTER"
                Box(Modifier.weight(1f).then(if (on) Modifier.tourTarget(true, Void) else Modifier).padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
                    Text(t, style = MaterialTheme.typography.labelSmall, color = if (on) Ice else Muted.copy(alpha = .6f))
                    if (on) {
                        if (awaiting > 0) Box(Modifier.align(Alignment.TopEnd).padding(end = 6.dp).size(7.dp).background(Gold, androidx.compose.foundation.shape.CircleShape))
                        val press = if (p < .5f) p * 2 else 1f
                        Box(Modifier.size(26.dp).graphicsLayer { scaleX = 1.3f - .3f * press; scaleY = scaleX; alpha = 1f - .6f * (p - .5f).coerceAtLeast(0f) * 2 }
                            .border(2.dp, Ice.copy(alpha = .9f), androidx.compose.foundation.shape.CircleShape).background(Ice.copy(alpha = .25f * press), androidx.compose.foundation.shape.CircleShape))
                    }
                }
            }
        }
        Text("then ARMY", style = MaterialTheme.typography.labelSmall, color = Muted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
    }
}

/** How the army stands: highest grade first, then strongest. The cards follow the same order. */
internal fun formationOrder(army: Army) = army.shadows.sortedWith(compareByDescending<Shadow> { it.grade.ordinal }.thenByDescending { it.power })

/** The Fallen Wall, newest first. */
private fun wallOrder(army: Army) = army.fallen.withIndex().reversed()

/**
 * The opening of the realm, drawn over everything: darkness, a hairline of violet light that grows
 * into a rift, then the two halves of the dark tear apart with a flash.
 */
@Composable
private fun RealmGate(t: Float) {
    if (t >= OPENING_MS) return
    val split = easeOut(seg(t, 1180f, 900f))
    FullScreenCanvas {
        val cx = center.x
        val half = size.width / 2 * split
        val black = Color.Black
        // The two halves of the dark, pulled apart.
        drawRect(black, topLeft = Offset(0f, 0f), size = androidx.compose.ui.geometry.Size((cx - half).coerceAtLeast(0f), size.height))
        drawRect(black, topLeft = Offset(cx + half, 0f), size = androidx.compose.ui.geometry.Size((size.width - cx - half).coerceAtLeast(0f), size.height))
        // The rift: a line of light that grows tall, flickers, then flares as it opens.
        val grow = easeOut(seg(t, 150f, 900f))
        val flicker = 0.75f + 0.25f * kotlin.math.sin(t * .05f)
        val len = size.height * .5f * grow
        val glowW = (6.dp.toPx() + 40.dp.toPx() * seg(t, 900f, 300f)) * (1 - seg(t, 1500f, 700f))
        if (grow > 0f && glowW > 0f) {
            listOf(cx - half, cx + half).distinct().forEach { x ->
                drawRect(
                    androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color.Transparent, Void.copy(alpha = .55f * flicker), Color.Transparent), x - glowW, x + glowW),
                    topLeft = Offset(x - glowW, center.y - len), size = androidx.compose.ui.geometry.Size(glowW * 2, len * 2),
                )
                drawLine(Color.White.copy(alpha = flicker * (1 - seg(t, 1400f, 600f))), Offset(x, center.y - len), Offset(x, center.y + len), 1.5.dp.toPx())
            }
            // Sparks leaking from the crack.
            val r = kotlin.random.Random((t / 60).toInt())
            repeat(10) {
                val y = center.y + (r.nextFloat() - .5f) * len * 2
                drawCircle(Void.copy(alpha = .8f * (1 - split)), (1 + r.nextFloat() * 2.5f).dp.toPx(), Offset(cx + (r.nextFloat() - .5f) * 30.dp.toPx(), y))
            }
        }
        // The flash and the wave as it tears open.
        if (t in 1180f..1500f) drawRect(Color(0xFFD9CCFF).copy(alpha = .8f * (1 - (t - 1180f) / 320f)))
        shockwave(seg(t, 1180f, 900f), Void)
    }
}

@Composable
private fun ManaHeader(army: Army, modifier: Modifier = Modifier) {
    val active = ShadowLogic.active(army)
    Column(modifier) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            RealmStat("POWER", "${ShadowLogic.armyPower(army)}", Void)
            RealmStat("SUMMONED", "${active.size} / ${army.shadows.size}", Ice)
            RealmStat("ARMY", "${ShadowLogic.size(army)} / ${ShadowLogic.MAX_ARMY}", if (ShadowLogic.atFullSize(army)) Gold else Ice)
            RealmStat("UPKEEP", "−${ShadowLogic.upkeep(army)}/day", Muted)
        }
        Spacer(Modifier.height(10.dp))
        Row {
            Text("MANA", style = MaterialTheme.typography.labelSmall, color = Void)
            Spacer(Modifier.weight(1f))
            Text("${army.mana} / ${army.maxMana}", style = MaterialTheme.typography.labelSmall, color = Ice)
        }
        Bar(army.mana / army.maxMana.coerceAtLeast(1).toFloat(), Void, Modifier.padding(top = 3.dp))
        Text(
            "Holding ${ShadowLogic.held(army)} of ${army.maxMana} max mana. Current mana keeps your strongest shadows summoned; the rest lie dormant and fade if left too long.",
            style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun RealmStat(label: String, value: String, color: Color) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = Muted)
        Text(value, style = MaterialTheme.typography.titleMedium, color = color)
    }
}

@Composable
private fun Bar(fill: Float, color: Color, modifier: Modifier = Modifier, height: Int = 6) {
    Box(modifier.fillMaxWidth().height(height.dp).background(color.copy(alpha = .14f)).border(1.dp, color.copy(alpha = .35f))) {
        Box(Modifier.fillMaxWidth(fill.coerceIn(0f, 1f)).height(height.dp).background(color))
    }
}

// ---------------------------------------------------------------- formation

@Composable
private fun Formation(army: Army, t: Float, onSelect: (Long) -> Unit) {
    army.hostage?.let { HostageRow(it) }
    if (army.shadows.isEmpty()) {
        Text(
            "No shadows yet.\n\nClear a B-rank or harder dungeon, keep a habit for ${ShadowLogic.HABIT_THRESHOLD_DAYS} days, finish a perfect week or defeat a weekly boss, then ARISE.",
            style = MaterialTheme.typography.bodyLarge, color = Muted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp),
        )
        return
    }
    val awake = ShadowLogic.active(army).map { it.id }.toSet()
    val sorted = formationOrder(army)
    val leaders = sorted.filter { it.grade >= ShadowGrade.COMMANDER }
    val ranks = sorted.filter { it.grade < ShadowGrade.COMMANDER }
    var row = 0
    if (leaders.isNotEmpty()) {
        Text("COMMANDERS", style = MaterialTheme.typography.labelSmall, color = Gold, modifier = Modifier.padding(bottom = 4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            leaders.forEach { s -> Soldier(s, s.id in awake, big = true, rise = easeOut(seg(t, 500f, 900f)), onClick = { onSelect(s.id) }) }
        }
        row++
        Spacer(Modifier.height(10.dp))
    }
    if (ranks.isNotEmpty()) Text("THE RANKS", style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(bottom = 4.dp))
    ranks.chunked(4).forEach { line ->
        val start = 600f + row * 160f
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            line.forEach { s -> Soldier(s, s.id in awake, big = false, rise = easeOut(seg(t, start, 800f)), onClick = { onSelect(s.id) }) }
            repeat(4 - line.size) { Spacer(Modifier.width(72.dp)) }
        }
        row++
    }
    Spacer(Modifier.height(18.dp))
    Bonuses(army)
}

/** The shadow the devil holds: chained, out of every battle until the debt is paid. */
@Composable
private fun HostageRow(s: Shadow) {
    val ember = com.example.producitivityapp.fx.DevilEmber
    Row(
        Modifier.fillMaxWidth().padding(bottom = 12.dp).border(1.dp, ember.copy(alpha = .5f)).background(ember.copy(alpha = .07f)).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        com.example.producitivityapp.fx.ChainedShadow(s.snap, Modifier.size(64.dp, 88.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("HELD BY THE DEVIL", style = MaterialTheme.typography.labelSmall, color = ember)
            Text(s.displayName, style = MaterialTheme.typography.labelLarge, color = Ice, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("Pay your debt in the Shop and it returns.", style = MaterialTheme.typography.labelSmall, color = Muted)
        }
    }
}

@Composable
private fun Soldier(s: Shadow, awake: Boolean, big: Boolean, rise: Float, onClick: () -> Unit) {
    val low = s.loyalty < 40
    val flicker = if (low) {
        val inf = rememberInfiniteTransition(label = "flicker")
        val v by inf.animateFloat(.35f, 1f, infiniteRepeatable(tween(700, easing = LinearEasing), RepeatMode.Reverse), label = "f")
        v
    } else 1f
    Column(
        Modifier.width(if (big) 104.dp else 72.dp).clickable { SoundFx.play(Sfx.SELECT, gain = .5f); onClick() }.padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ShadowFigure(
            s.form, s.grade, s.seed,
            Modifier.size(if (big) 100.dp else 68.dp, if (big) 140.dp else 96.dp).alpha(flicker),
            rise = rise, eyes = seg(rise, .85f, .15f), dim = !awake && !s.injured, injured = s.injured,
        )
        Text(s.displayName, style = MaterialTheme.typography.labelSmall, color = if (awake) Ice else Muted, maxLines = 1,
            overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        Text(
            when {
                s.injured -> "INJURED"
                !awake -> "DORMANT"
                else -> s.grade.label.uppercase()
            },
            style = MaterialTheme.typography.labelSmall,
            color = when { s.injured -> Danger; !awake -> Muted; else -> gradeTint(s.grade) },
        )
    }
}

@Composable
private fun Bonuses(army: Army) {
    fun pct(f: Float) = "+${(f * 100).roundToInt()}%"
    Column(Modifier.fillMaxWidth().border(1.dp, Void.copy(alpha = .3f)).background(Void.copy(alpha = .05f)).padding(12.dp)) {
        Text("ARMY BONUSES (summoned shadows)", style = MaterialTheme.typography.labelSmall, color = Void)
        Spacer(Modifier.height(6.dp))
        Stat.entries.forEach { st ->
            val b = ShadowLogic.xpBonus(army, st)
            if (b > 0f) BonusLine("EXP on ${st.label} dungeons", pct(b))
        }
        ShadowLogic.goldBonus(army).takeIf { it > 0f }?.let { BonusLine("Gold from dungeons", pct(it)) }
        ShadowLogic.focusBonus(army).takeIf { it > 0f }?.let { BonusLine("Focus-session EXP", pct(it)) }
        ShadowLogic.manaBonus(army).takeIf { it > 0f }?.let { BonusLine("Mana gained", pct(it)) }
        ShadowLogic.penaltyShield(army).takeIf { it > 0f }?.let { BonusLine("Penalties softened", "−${(it * 100).roundToInt()}%") }
        ShadowLogic.attackBonus(army).takeIf { it > 0f }?.let { BonusLine("Battle attack", pct(it)) }
        if (ShadowLogic.active(army).isEmpty()) Text("None: no shadow is summoned. Earn mana to wake them.", style = MaterialTheme.typography.labelSmall, color = Muted)
    }
}

@Composable
private fun BonusLine(name: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(name, style = MaterialTheme.typography.labelSmall, color = Ice, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.labelLarge, color = Success)
    }
}

// ---------------------------------------------------------------- awaiting extraction

@Composable
private fun Awaiting(army: Army, player: Player, today: Long, onExtract: (Long) -> Unit, onDismiss: (Long) -> Unit) {
    if (army.offers.isEmpty()) {
        Text("No remains await extraction. Defeated foes wait here for ${ShadowLogic.OFFER_DAYS} days if you choose LATER.",
            style = MaterialTheme.typography.bodyLarge, color = Muted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp))
        return
    }
    if (army.runes > 0) Text("${army.runes} binding rune${if (army.runes == 1) "" else "s"} held: your next ARISE is +${ShadowLogic.RUNE_BONUS}%.",
        style = MaterialTheme.typography.labelSmall, color = Gold, modifier = Modifier.padding(bottom = 6.dp))
    val left = ShadowLogic.ariseLeft(army, today)
    Text(
        if (left > 0) "$left of ${ShadowLogic.ARISE_PER_DAY} extractions left today." else "You have raised ${ShadowLogic.ARISE_PER_DAY} shadows today. The rest wait for tomorrow.",
        style = MaterialTheme.typography.labelLarge, color = if (left > 0) Ice else Gold, modifier = Modifier.padding(bottom = 4.dp),
    )
    if (ShadowLogic.atFullSize(army)) Text("Your army is at full size (${ShadowLogic.MAX_ARMY}). Remains now strengthen a shadow you already have.",
        style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(bottom = 6.dp))
    army.offers.forEach { o -> OfferCard(o, player, today, ShadowLogic.noManaToRaise(army), left <= 0, army.runes, onExtract, onDismiss) }
}

@Composable
private fun OfferCard(o: ExtractionOffer, player: Player, today: Long, noMana: Boolean, spent: Boolean, runes: Int, onExtract: (Long) -> Unit, onDismiss: (Long) -> Unit) {
    val daysLeft = (o.day + ShadowLogic.OFFER_DAYS - today).toInt()
    val full = noMana || spent
    Row(
        Modifier.fillMaxWidth().padding(vertical = 5.dp).border(1.dp, Void.copy(alpha = .4f)).background(Void.copy(alpha = .06f)).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ShadowFigure(ShadowForm.of(o.stat), ShadowGrade.SOLDIER, o.id.toInt(), Modifier.size(52.dp, 72.dp), rise = .3f, eyes = 0f)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(o.name, style = MaterialTheme.typography.labelLarge, color = Ice, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(o.origin, style = MaterialTheme.typography.labelSmall, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                "${ShadowLogic.chance(o, player.streak, runes)}% · ${ShadowLogic.MAX_ATTEMPTS - o.attempts} tries · " +
                    if (daysLeft <= 1) "crumbles tonight" else "crumbles in $daysLeft days",
                style = MaterialTheme.typography.labelSmall, color = Void,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                if (spent) "TOMORROW" else "ARISE", style = MaterialTheme.typography.labelLarge, color = if (full) Muted else Ice,
                modifier = Modifier.border(1.dp, if (full) Muted.copy(alpha = .3f) else Void).background(Void.copy(alpha = if (full) 0f else .25f))
                    .clickable(enabled = !spent) { onExtract(o.id) }.padding(horizontal = 12.dp, vertical = 8.dp),
            )
            Text("let rest", style = MaterialTheme.typography.labelSmall, color = Muted,
                modifier = Modifier.clickable { SoundFx.play(Sfx.PANEL_CLOSE); onDismiss(o.id) }.padding(top = 6.dp, end = 4.dp))
        }
    }
}

// ---------------------------------------------------------------- the fallen

@Composable
private fun FallenWall(army: Army, onOpen: (Int) -> Unit) {
    if (army.fallen.isEmpty()) {
        Text("The wall is empty. Keep it that way.", style = MaterialTheme.typography.bodyLarge, color = Muted,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp))
        return
    }
    Text(
        "Shadows lost to neglect or battle. Tap one to see its card. A fallen shadow can return as a Soldier for ${ShadowLogic.REVIVE_COST} mana: its name and story come back, its power doesn't. Shadows laid to rest with their habit stay at peace.",
        style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(bottom = 10.dp),
    )
    // Newest first, three to a row.
    wallOrder(army).chunked(3).forEach { row ->
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { (i, f) -> FallenMiniCard(f, Modifier.weight(1f)) { onOpen(i) } }
            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

// ---------------------------------------------------------------- before awakening

@Composable
private fun LockedRealm(army: Army, player: Player, t: Float, onClose: () -> Unit) {
    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
            listOf(ShadowForm.SCOUT to 5, ShadowForm.KNIGHT to 9, ShadowForm.MAGE to 2).forEach { (f, sd) ->
                ShadowFigure(f, ShadowGrade.SOLDIER, sd, Modifier.size(70.dp, 100.dp), rise = .35f * easeOut(seg(t, 400f, 1200f)), eyes = 0f, dim = true)
            }
        }
        Spacer(Modifier.height(24.dp))
        Text("[ SYSTEM ]", style = MaterialTheme.typography.labelLarge, color = Void, modifier = Modifier.alpha(seg(t, 600f, 400f)))
        Spacer(Modifier.height(8.dp))
        Text("The shadows do not answer you… yet.", style = MaterialTheme.typography.titleMedium, color = Ice, textAlign = TextAlign.Center,
            modifier = Modifier.alpha(seg(t, 800f, 500f)))
        Spacer(Modifier.height(20.dp))
        Column(Modifier.fillMaxWidth().alpha(seg(t, 1100f, 500f))) {
            Req("Reach level ${ShadowLogic.UNLOCK_LEVEL}", player.level, ShadowLogic.UNLOCK_LEVEL)
            Req("Clear B, A or S rank dungeons", army.hardClears, ShadowLogic.UNLOCK_HARD_CLEARS)
        }
        Spacer(Modifier.height(24.dp))
        Text("CLOSE", style = MaterialTheme.typography.labelLarge, color = Muted, modifier = Modifier.clickable { onClose() }.padding(12.dp))
    }
}

@Composable
private fun Req(label: String, have: Int, need: Int) {
    val done = have >= need
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row {
            Text((if (done) "✓ " else "") + label.uppercase(), style = MaterialTheme.typography.labelLarge, color = if (done) Success else Ice, modifier = Modifier.weight(1f))
            Text("${minOf(have, need)} / $need", style = MaterialTheme.typography.labelLarge, color = if (done) Success else Muted)
        }
        Bar(have / need.toFloat(), if (done) Success else Void, Modifier.padding(top = 4.dp))
    }
}
