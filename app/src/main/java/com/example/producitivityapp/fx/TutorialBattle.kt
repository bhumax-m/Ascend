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
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.producitivityapp.data.Army
import com.example.producitivityapp.data.ShadowForm
import com.example.producitivityapp.data.ShadowGrade
import com.example.producitivityapp.data.ShadowLogic
import com.example.producitivityapp.data.ShadowSnap
import com.example.producitivityapp.data.Stat
import com.example.producitivityapp.ui.theme.Gold
import com.example.producitivityapp.ui.theme.Ice
import com.example.producitivityapp.ui.theme.Muted
import com.example.producitivityapp.ui.theme.Success
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

private val Ember = Color(0xFFFF3B4E)

/** INTRO → (CHOOSE → STRIKE → WINDUP → CLAW) repeated → WON. */
private enum class Turn { INTRO, CHOOSE, STRIKE, WINDUP, CLAW, WON }

private const val FOE_HP = 100
private const val WINDUP_MS = 1700
/** The last part of the wind-up, when a guard is perfect. */
private const val PERFECT_FROM = .55f

/**
 * The player's first fight: three of their shadows (or three lent ones) against one small stray.
 * Tap a shadow to send it in; tap GUARD when the stray strikes back. It can't be lost, and nothing
 * is won or spent.
 */
@Composable
fun TutorialBattle(army: Army, onDone: () -> Unit) {
    val squad = remember {
        ShadowLogic.active(army).sortedByDescending { it.might }.take(3).map { it.snap }.let { own ->
            own + listOf(
                ShadowSnap("Lent Guardian", ShadowForm.GUARDIAN, ShadowGrade.SOLDIER, 21), ShadowSnap("Lent Knight", ShadowForm.KNIGHT, ShadowGrade.SOLDIER, 8),
                ShadowSnap("Lent Mage", ShadowForm.MAGE, ShadowGrade.SOLDIER, 34),
            ).take(3 - own.size)
        }
    }
    val res = LocalContext.current.resources
    val foe = remember { EnemySprites.of(res, Stat.AGI) }
    val weak = ShadowLogic.weaknessOf(Stat.AGI)
    var turn by remember { mutableStateOf(Turn.INTRO) }
    var round by remember { mutableIntStateOf(1) }
    var hp by remember { mutableIntStateOf(FOE_HP) }
    var acting by remember { mutableIntStateOf(-1) }
    var tired by remember { mutableIntStateOf(-1) }
    var hit by remember { mutableIntStateOf(0) }
    var guarded by remember { mutableStateOf<Boolean?>(null) }
    var pop by remember { mutableStateOf("") }
    var popColor by remember { mutableStateOf(Ice) }
    var shownHp by remember { mutableFloatStateOf(1f) }
    val clock = rememberTimeline(600_000)
    val intro = rememberTimeline(1600)
    val move = remember { Animatable(0f) }
    val shake = remember { ShakeState() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        SoundFx.play(Sfx.REALM_GATE, gain = .6f)
        delay(500); SoundFx.play(Sfx.BOSS_ROAR, rate = 1.4f, gain = .6f); Haptics.impact(); launch { shake.shake(.4f, 600) }
        delay(1100)
        turn = Turn.CHOOSE
    }
    LaunchedEffect(hp) { val from = shownHp; val to = hp / FOE_HP.toFloat(); val a = Animatable(from); a.animateTo(to, tween(350)) { shownHp = value } }

    fun strike(i: Int) {
        if (turn != Turn.CHOOSE || i == tired) return
        acting = i; turn = Turn.STRIKE
        val f = squad[i]
        val weakHit = f.form == weak
        scope.launch {
            SoundFx.play(when (f.form) { ShadowForm.MAGE -> Sfx.ORB; ShadowForm.SCOUT -> Sfx.ARROW; ShadowForm.GUARDIAN -> Sfx.SHIELD_BASH; else -> Sfx.SLASH }, gain = .9f)
            move.snapTo(0f)
            launch { move.animateTo(1f, tween(760, easing = LinearEasing)) }
            delay(260)
            val dmg = if (weakHit) 48 else 34
            hp = (hp - dmg).coerceAtLeast(0)
            pop = if (weakHit) "−$dmg  WEAK!" else "−$dmg"; popColor = if (weakHit) Gold else Ice
            Haptics.impact(); launch { shake.shake(if (weakHit) .7f else .4f, 240) }
            if (weakHit) SoundFx.play(Sfx.CRIT)
            delay(650)
            pop = ""; tired = i; acting = -1
            if (hp <= 0) {
                turn = Turn.WON
                SoundFx.play(Sfx.BOSS_SHATTER); Haptics.heavy(); launch { shake.shake(1.2f, 800) }
                move.snapTo(0f); move.animateTo(1f, tween(1700, easing = LinearEasing))
            } else {
                guarded = null; turn = Turn.WINDUP
                SoundFx.play(Sfx.BOSS_ROAR, rate = 1.7f, gain = .4f)
                move.snapTo(0f)
                move.animateTo(1f, tween(WINDUP_MS, easing = LinearEasing))
                if (turn == Turn.WINDUP) {
                    turn = Turn.CLAW
                    hit = (0 until squad.size).filter { it != i }.random()
                    SoundFx.play(Sfx.BOSS_HIT, gain = if (guarded == true) .4f else .9f)
                    if (guarded != null) SoundFx.play(Sfx.SHIELD_BASH, gain = if (guarded == true) 1f else .6f)
                    Haptics.heavy(); launch { shake.shake(if (guarded == true) .2f else .9f, 380) }
                    pop = when (guarded) { true -> "PERFECT GUARD"; false -> "GUARDED"; null -> "HIT!" }
                    popColor = when (guarded) { true -> Gold; false -> Color(0xFF8FD3FF); null -> Ember }
                    move.snapTo(0f); move.animateTo(1f, tween(800, easing = LinearEasing))
                    pop = ""; round++
                    turn = Turn.CHOOSE
                }
            }
        }
    }

    val won = turn == Turn.WON
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = .96f))
            // Nothing behind it can be touched; a tap after the win closes it.
            .clickable(remember { MutableInteractionSource() }, null) { if (won && move.value > .7f) onDone() }
            .shake(shake),
    ) {
        FullScreenCanvas {
            val m = move.value
            val lunge = when (turn) { Turn.WINDUP -> -.25f * easeOut(m); Turn.CLAW -> sin(m * PI).toFloat(); else -> 0f }
            val ground = Offset(center.x, size.height * (.50f + .05f * lunge))
            val core = Offset(center.x - size.width * .02f, size.height * .38f)
            vignette(Ember, .22f + if (turn == Turn.WINDUP) .25f * m else 0f)
            softOval(listOf(Ember.copy(alpha = .5f), Ember.copy(alpha = .18f), Color.Transparent), Offset(center.x, size.height * .25f), size.width * .42f, size.height * .06f)
            val flash = if (turn == Turn.STRIKE && m > .34f) 1 - seg(m, .34f, .35f) else 0f
            drawEnemy(foe, ground, size.height * .25f * (1f + .15f * lunge.coerceAtLeast(0f)), clock, easeOut(seg(intro, 200f, 1000f)), if (won) m else 0f, 7, hurt = flash,
                fury = if (turn == Turn.WINDUP) m else 0f)
            groundFog(clock, .9f)
            if (turn == Turn.STRIKE && acting >= 0)
                drawStrike(squad[acting].form, Offset(size.width * (acting + 1f) / (squad.size + 1f), size.height * .74f), core, m, crit = false, weak = squad[acting].form == weak)
            if (turn == Turn.CLAW) {
                for (c in 0 until 3) {
                    val k = seg(m, c * .07f, .3f)
                    if (k > 0f && k < 1f) drawLine(Ember.copy(alpha = (1 - k) * .9f), Offset(size.width * (.12f + c * .05f), size.height * .66f + c * 24.dp.toPx()),
                        Offset(size.width * (.12f + c * .05f + .72f * easeOut(k)), size.height * .74f + c * 24.dp.toPx()), (6 - c).dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
                }
                if (guarded != null) drawArc((if (guarded == true) Gold else Color(0xFF6FC3FF)).copy(alpha = .7f * (1 - m)), 180f, 180f, false,
                    topLeft = Offset(size.width * .08f, size.height * .60f), size = androidx.compose.ui.geometry.Size(size.width * .84f, size.height * .34f), style = Stroke(5.dp.toPx()))
            }
            if (won) { shockwave(seg(m, 0f, .6f), Ember, center = core); if (m < .12f) drawRect(Color.White.copy(alpha = 1 - m / .12f)) }
        }
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("[ TRAINING ]", style = label, color = Ember, modifier = Modifier.weight(1f))
                if (!won) Text("SKIP FIGHT", style = label.copy(fontSize = 11.sp), color = Muted, modifier = Modifier.clickable { SoundFx.play(Sfx.PANEL_CLOSE); onDone() }.padding(10.dp))
            }
            Text("STRAY HOUND", style = big(20.sp, Ember).copy(letterSpacing = 3.sp), color = Ice)
            Text("WEAK TO ${weak.label.uppercase()}S", style = label.copy(fontSize = 11.sp), color = Void, modifier = Modifier.padding(top = 2.dp))
            Box(Modifier.padding(top = 8.dp).fillMaxWidth(.8f).height(7.dp).background(Ember.copy(alpha = .15f)).border(1.dp, Ember.copy(alpha = .5f))) {
                Box(Modifier.fillMaxWidth(shownHp.coerceIn(0f, 1f)).height(7.dp).background(Ember))
            }
            Text("${(shownHp * FOE_HP).roundToInt()} / $FOE_HP", style = label.copy(fontSize = 10.sp), color = Muted, modifier = Modifier.padding(top = 2.dp))
            Spacer(Modifier.weight(1f))
            Text(pop, style = big(24.sp, popColor).copy(letterSpacing = 2.sp), color = popColor)
            Spacer(Modifier.height(10.dp))
            // ---- your line
            Row(Modifier.fillMaxWidth().alpha(seg(intro, 600f, 600f)), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.Bottom) {
                squad.forEachIndexed { i, s ->
                    val ready = turn == Turn.CHOOSE && i != tired
                    val lunge = if (turn == Turn.STRIKE && acting == i) sin(move.value * PI).toFloat() else 0f
                    val stagger = if (turn == Turn.CLAW && hit == i && guarded != true) sin(move.value * PI).toFloat() else 0f
                    Column(
                        Modifier.width(104.dp).clickable(enabled = ready) { strike(i) }.semantics { contentDescription = "Send ${s.name}" },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(Modifier.size(100.dp, 140.dp).border(1.dp, if (ready) Gold.copy(alpha = .45f + .4f * sin(clock * .006f).coerceIn(0f, 1f)) else Color.Transparent)) {
                            ShadowFigure(s.form, s.grade, s.seed, Modifier.fillMaxSize().graphicsLayer {
                                translationY = -lunge * 80.dp.toPx() + stagger * 10.dp.toPx()
                                translationX = stagger * 10.dp.toPx()
                                val z = 1f + .2f * lunge
                                scaleX = z; scaleY = z
                                alpha = if (turn == Turn.CHOOSE && i == tired) .45f else 1f
                            }, rise = easeOut(seg(intro, 500f, 900f)), injured = stagger > .2f)
                        }
                        Text(s.form.label.uppercase(), style = label.copy(fontSize = 11.sp, letterSpacing = 1.sp), color = if (s.form == weak) Gold else Ice)
                        Text(s.name, style = body.copy(fontSize = 10.sp), color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            // ---- what to do
            Box(Modifier.fillMaxWidth().height(112.dp), contentAlignment = Alignment.Center) {
                when (turn) {
                    Turn.INTRO -> Text("A stray crawls out of the rift.", style = body, color = Ice)
                    Turn.CHOOSE -> Text(
                        when (round) {
                            1 -> "Tap a shadow to send it in."
                            2 -> "The one that struck must rest. Send another.\nShadows it is weak to hit harder."
                            else -> "Finish it."
                        }, style = body, color = Gold,
                    )
                    Turn.WINDUP -> {
                        val m = move.value
                        val perfect = m >= PERFECT_FROM
                        Box(
                            Modifier.size(108.dp).clickable(remember { MutableInteractionSource() }, null, enabled = guarded == null) {
                                guarded = perfect
                                SoundFx.play(if (perfect) Sfx.RESONANCE else Sfx.TOGGLE_ON); Haptics.tick()
                            },
                            contentAlignment = Alignment.Center,
                        ) {
                            FullScreenCanvas {
                                val r = size.minDimension / 2 - 5.dp.toPx()
                                val c = if (guarded != null) Success else if (perfect) Gold else Color(0xFF6FC3FF)
                                drawCircle(c.copy(alpha = .16f), r)
                                drawCircle(c, r * .62f, style = Stroke(2.dp.toPx()))
                                if (guarded == null) drawCircle(c, r * (1f - .38f * m / .9f).coerceAtLeast(.5f), style = Stroke(4.dp.toPx()))
                            }
                            Text(if (guarded != null) "✓" else "GUARD", style = label.copy(fontSize = 13.sp, letterSpacing = 1.sp), color = Ice)
                        }
                    }
                    Turn.WON -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("VICTORY", style = big(30.sp, Void).copy(letterSpacing = 6.sp), color = Ice, modifier = Modifier.slam(seg(move.value, .1f, .2f), 2f))
                        Text("In real battles your army fights on its own.", style = body.copy(fontSize = 12.sp), color = Muted, modifier = Modifier.padding(top = 6.dp).alpha(seg(move.value, .5f, .2f)))
                    }
                    Turn.STRIKE, Turn.CLAW -> {}
                }
            }
            if (turn == Turn.WINDUP) Text("It's about to strike. Tap GUARD as the rings meet.", style = body.copy(fontSize = 12.sp), color = Muted)
            else Spacer(Modifier.height(18.dp))
            TapHint(won && move.value > .7f, "TAP TO CONTINUE")
        }
    }
}
