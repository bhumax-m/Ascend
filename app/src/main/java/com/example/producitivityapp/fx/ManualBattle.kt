package com.example.producitivityapp.fx

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.producitivityapp.data.BattleBeat
import com.example.producitivityapp.data.ShadowForm
import com.example.producitivityapp.data.ShadowLogic
import com.example.producitivityapp.data.SystemMessage
import com.example.producitivityapp.ui.theme.Gold
import com.example.producitivityapp.ui.theme.Ice
import com.example.producitivityapp.ui.theme.Muted
import com.example.producitivityapp.ui.theme.Success
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

/** Set by the app: a battle the player fought themselves, and how well they guarded. */
object BattleCommand {
    var report: ((SystemMessage.ShadowBattle, Int, Int) -> Unit)? = null
}

private val Ember = Color(0xFFFF3B4E)
private enum class Phase { CHOOSE, STRIKE, WINDUP, CLAW, END }
private const val WINDUP_MS = 1500
private const val PERFECT_FROM = .55f

/**
 * A real battle, fought by hand from beat [from] on, the way the training fight works: tap a shadow
 * to send it in (any order within a round), and tap GUARD as the boss winds up. The blows were
 * decided when the battle happened; the guards decide who pays for them ([ShadowLogic.spared]).
 * [onDone] gets the perfect guards and the boss strikes faced.
 */
@Composable
internal fun ManualBattle(m: SystemMessage.ShadowBattle, from: Int, onDone: (Int, Int) -> Unit) {
    val (beats0, bossMax, armyMax) = remember { if (m.beats.isNotEmpty()) Triple(m.beats, m.bossMaxHp.coerceAtLeast(1), m.armyMaxHp.coerceAtLeast(1)) else improvise(m) }
    // Beats still to play; the player reorders the attacks within a round by choosing who goes.
    val queue = remember { beats0.drop(from.coerceIn(0, beats0.size)).toMutableList() }
    val startBoss = remember { beats0.getOrNull(from - 1)?.bossHp ?: bossMax }
    val startArmy = remember { beats0.getOrNull(from - 1)?.armyHp ?: armyMax }
    var idx by remember { mutableIntStateOf(0) }
    var phase by remember { mutableStateOf(if (queue.isEmpty()) Phase.END else Phase.CHOOSE) }
    var acting by remember { mutableStateOf<BattleBeat?>(null) }
    var guarded by remember { mutableStateOf<Boolean?>(null) }
    var perfect by remember { mutableIntStateOf(0) }
    var strikes by remember { mutableIntStateOf(0) }
    var pop by remember { mutableStateOf("") }
    var popColor by remember { mutableStateOf(Ice) }
    val move = remember { Animatable(0f) }
    val clock = rememberTimeline(600_000)
    val shake = remember { ShakeState() }
    val scope = rememberCoroutineScope()
    val res = LocalContext.current.resources
    val foe = remember { EnemySprites.of(res, m.bossStat) }
    val fighters = m.fighters

    val last = queue.getOrNull(idx - 1)
    val bossHp = last?.bossHp ?: startBoss
    val armyHp = last?.armyHp ?: startArmy
    // The shadows still to act this round.
    val ready: Set<Int> = if (phase != Phase.CHOOSE) emptySet() else {
        val r = queue.getOrNull(idx)?.round
        queue.drop(idx).takeWhile { it.actor >= 0 && it.round == r }.map { it.actor }.toSet()
    }

    suspend fun bossTurn() {
        val b = queue[idx]
        guarded = null; phase = Phase.WINDUP
        SoundFx.play(Sfx.BOSS_ROAR, rate = 1.5f, gain = .45f)
        move.snapTo(0f); move.animateTo(1f, tween(WINDUP_MS, easing = LinearEasing))
        phase = Phase.CLAW
        strikes++
        if (guarded == true) perfect++
        SoundFx.play(Sfx.BOSS_HIT, gain = if (guarded == true) .4f else .9f)
        if (guarded != null) SoundFx.play(Sfx.SHIELD_BASH, gain = if (guarded == true) 1f else .6f)
        Haptics.heavy(); scope.launch { shake.shake(if (guarded == true) .2f else .9f, 380) }
        pop = when (guarded) { true -> "PERFECT GUARD  −${b.damage}"; false -> "GUARDED  −${b.damage}"; null -> "HIT!  −${b.damage}" }
        popColor = when (guarded) { true -> Gold; false -> Color(0xFF8FD3FF); null -> Ember }
        idx++
        move.snapTo(0f); move.animateTo(1f, tween(750, easing = LinearEasing))
        pop = ""
    }

    suspend fun next() {
        while (idx < queue.size && queue[idx].actor < 0) bossTurn()
        phase = if (idx >= queue.size) Phase.END else Phase.CHOOSE
        if (phase == Phase.END) {
            if (m.won) { SoundFx.play(Sfx.BOSS_SHATTER); Haptics.heavy(); scope.launch { shake.shake(1.2f, 800) } } else { SoundFx.play(Sfx.SHADOW_FALL); Haptics.fade() }
            move.snapTo(0f); move.animateTo(1f, tween(1400, easing = LinearEasing))
        }
    }

    fun strike(i: Int) {
        if (phase != Phase.CHOOSE || i !in ready) return
        val j = (idx until queue.size).first { queue[it].actor == i }
        val b = queue.removeAt(j); queue.add(idx, b)
        acting = b; phase = Phase.STRIKE
        scope.launch {
            val f = fighters.getOrNull(i)?.form ?: ShadowForm.KNIGHT
            SoundFx.play(when (f) { ShadowForm.MAGE -> Sfx.ORB; ShadowForm.SCOUT -> Sfx.ARROW; ShadowForm.GUARDIAN -> Sfx.SHIELD_BASH; else -> Sfx.SLASH }, gain = .9f)
            move.snapTo(0f)
            launch { move.animateTo(1f, tween(700, easing = LinearEasing)) }
            delay(240)
            idx++
            pop = (if (b.crit) "CRIT " else "") + "−${b.damage}" + if (b.weak) "  WEAK!" else ""
            popColor = when { b.weak -> Void; b.crit -> Gold; else -> Ice }
            Haptics.impact(); launch { shake.shake(if (b.crit || b.weak) .7f else .4f, 240) }
            if (b.crit) SoundFx.play(Sfx.CRIT)
            delay(560)
            pop = ""; acting = null
            next()
        }
    }

    LaunchedEffect(Unit) {
        SoundFx.play(Sfx.RAID_ENTER, gain = .6f)
        if (queue.firstOrNull()?.actor?.let { it < 0 } == true) next()
    }

    val end = phase == Phase.END
    val spared = if (end) ShadowLogic.spared(m, perfect, strikes) else null
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = .97f))
            .clickable(remember { MutableInteractionSource() }, null) { if (end && move.value > .6f) onDone(perfect, strikes) }
            .shake(shake),
    ) {
        FullScreenCanvas {
            val k = move.value
            val lunge = when (phase) { Phase.WINDUP -> -.25f * easeOut(k); Phase.CLAW -> sin(k * PI).toFloat(); else -> 0f }
            val ground = Offset(center.x, size.height * (.47f + .05f * lunge))
            val core = Offset(center.x, size.height * .33f)
            vignette(Ember, .22f + if (phase == Phase.WINDUP) .25f * k else 0f)
            val flash = if (phase == Phase.STRIKE && k > .34f) 1 - seg(k, .34f, .35f) else 0f
            drawEnemy(foe, ground, size.height * (if (m.weekly) .30f else .26f) * (1f + .12f * lunge.coerceAtLeast(0f)), clock, 1f,
                if (end && m.won) k else 0f, m.bossName.hashCode(), hurt = flash, fury = if (phase == Phase.WINDUP) k else 0f)
            groundFog(clock, .9f)
            val a = acting
            if (phase == Phase.STRIKE && a != null && a.actor >= 0) {
                val n = fighters.size.coerceAtLeast(1)
                drawStrike(fighters.getOrNull(a.actor)?.form ?: ShadowForm.KNIGHT, Offset(size.width * (a.actor + 1f) / (n + 1f), size.height * .78f), core, k, a.crit, a.weak)
            }
            if (phase == Phase.CLAW) {
                for (c in 0 until 3) {
                    val kk = seg(k, c * .07f, .3f)
                    if (kk > 0f && kk < 1f) drawLine(Ember.copy(alpha = (1 - kk) * .9f), Offset(size.width * (.10f + c * .05f), size.height * .70f + c * 22.dp.toPx()),
                        Offset(size.width * (.10f + c * .05f + .76f * easeOut(kk)), size.height * .78f + c * 22.dp.toPx()), (6 - c).dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
                }
                if (guarded != null) drawArc((if (guarded == true) Gold else Color(0xFF6FC3FF)).copy(alpha = .7f * (1 - k)), 180f, 180f, false,
                    topLeft = Offset(size.width * .06f, size.height * .62f), size = androidx.compose.ui.geometry.Size(size.width * .88f, size.height * .32f), style = Stroke(5.dp.toPx()))
            }
            if (end && m.won) shockwave(seg(k, 0f, .6f), Ember, center = core)
        }
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(if (m.weekly) "[ WEEKLY BOSS · YOUR COMMAND ]" else "[ PENALTY RAID · YOUR COMMAND ]", style = label.copy(fontSize = 11.sp), color = Ember, modifier = Modifier.weight(1f))
                if (!end) Text("AUTO ▸▸", style = label.copy(fontSize = 11.sp), color = Muted, modifier = Modifier.clickable {
                    // Hand it back: the rest plays out with no more guards.
                    if (phase == Phase.CHOOSE) scope.launch {
                        strikes += queue.drop(idx).count { it.actor < 0 }
                        idx = queue.size; next()
                    }
                }.padding(8.dp))
            }
            Text(m.bossName.removePrefix("Weekly Boss: ").uppercase(), style = big(18.sp, Ember).copy(letterSpacing = 2.sp), color = Ice, textAlign = TextAlign.Center)
            m.weakness?.let { Text("WEAK TO ${it.label.uppercase()}S", style = label.copy(fontSize = 11.sp), color = Void) }
            Bar("BOSS", bossHp, bossMax, Ember)
            Spacer(Modifier.weight(1f))
            Text(pop, style = big(22.sp, popColor).copy(letterSpacing = 1.sp), color = popColor)
            Spacer(Modifier.height(6.dp))
            Bar("YOUR ARMY", armyHp, armyMax, Void)
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth().height(132.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.Bottom) {
                fighters.forEachIndexed { i, s ->
                    val on = i in ready
                    val lunge = if (phase == Phase.STRIKE && acting?.actor == i) sin(move.value * PI).toFloat() else 0f
                    val fallen = end && !m.won && s.name in m.fallen && s.name != spared?.saved
                    Column(
                        Modifier.weight(1f).clickable(enabled = on) { strike(i) }.semantics { contentDescription = "Send ${s.name}" },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(Modifier.fillMaxWidth().height(112.dp).border(1.dp, if (on) Gold.copy(alpha = .45f + .4f * sin(clock * .006f).coerceIn(0f, 1f)) else Color.Transparent)) {
                            ShadowFigure(s.form, s.grade, s.seed, Modifier.fillMaxSize().graphicsLayer {
                                translationY = -lunge * 70.dp.toPx()
                                val z = 1f + .18f * lunge; scaleX = z; scaleY = z
                                alpha = when { fallen -> .25f; phase == Phase.CHOOSE && !on -> .45f; else -> 1f }
                            })
                        }
                        Text(s.form.label.uppercase(), style = label.copy(fontSize = 9.sp, letterSpacing = .5.sp), color = if (s.form == m.weakness) Gold else Ice, maxLines = 1, overflow = TextOverflow.Clip)
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(112.dp), contentAlignment = Alignment.Center) {
                when (phase) {
                    Phase.CHOOSE -> Text("Tap a glowing shadow to send it in.", style = body, color = Gold)
                    Phase.WINDUP -> {
                        val k = move.value
                        val good = k >= PERFECT_FROM
                        Box(
                            Modifier.size(104.dp).clickable(remember { MutableInteractionSource() }, null, enabled = guarded == null) {
                                guarded = good; SoundFx.play(if (good) Sfx.RESONANCE else Sfx.TOGGLE_ON); Haptics.tick()
                            },
                            contentAlignment = Alignment.Center,
                        ) {
                            FullScreenCanvas {
                                val r = size.minDimension / 2 - 5.dp.toPx()
                                val c = if (guarded != null) Success else if (good) Gold else Color(0xFF6FC3FF)
                                drawCircle(c.copy(alpha = .16f), r)
                                drawCircle(c, r * .62f, style = Stroke(2.dp.toPx()))
                                if (guarded == null) drawCircle(c, r * (1f - .38f * k / .9f).coerceAtLeast(.5f), style = Stroke(4.dp.toPx()))
                            }
                            Text(if (guarded != null) "✓" else "GUARD", style = label.copy(fontSize = 13.sp), color = Ice)
                        }
                    }
                    Phase.END -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(if (m.won) "VICTORY" else "DEFEAT", style = big(30.sp, if (m.won) Void else Ember).copy(letterSpacing = 6.sp), color = Ice,
                            modifier = Modifier.slam(seg(move.value, .05f, .2f), 2f))
                        val s = spared
                        val line = when {
                            s == null -> ""
                            m.won && s.healed.isNotEmpty() && strikes == 0 -> "It never struck back. No one is hurt."
                            m.won && s.healed.isNotEmpty() -> "Your guards spared ${s.healed.joinToString()} from injury."
                            m.won && m.injured.isNotEmpty() -> "Perfect guards spare shadows from injury. Injured: ${m.injured.joinToString()}."
                            !m.won && s.saved != null -> "Every blow guarded: ${s.saved} lives."
                            !m.won -> "Guard every strike perfectly to save a shadow from falling."
                            else -> "No one was hurt."
                        }
                        Text(line, style = body.copy(fontSize = 12.sp), color = Muted, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
                        Text("Perfect guards: $perfect of $strikes", style = label.copy(fontSize = 11.sp), color = Gold, modifier = Modifier.padding(top = 4.dp))
                    }
                    Phase.STRIKE, Phase.CLAW -> {}
                }
            }
            if (phase == Phase.WINDUP) Text("Tap GUARD as the rings meet.", style = body.copy(fontSize = 12.sp), color = Muted)
            else Spacer(Modifier.height(18.dp))
            TapHint(end && move.value > .6f, "TAP TO CONTINUE")
        }
    }
}

@Composable
private fun Bar(name: String, hp: Int, max: Int, color: Color) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp)) {
        Row {
            Text(name, style = label.copy(fontSize = 10.sp), color = color)
            Spacer(Modifier.weight(1f))
            Text("$hp / $max", style = label.copy(fontSize = 10.sp), color = Muted)
        }
        Box(Modifier.padding(top = 3.dp).fillMaxWidth().height(6.dp).background(color.copy(alpha = .15f)).border(1.dp, color.copy(alpha = .4f))) {
            Box(Modifier.fillMaxWidth((hp / max.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)).height(6.dp).background(color))
        }
    }
}
