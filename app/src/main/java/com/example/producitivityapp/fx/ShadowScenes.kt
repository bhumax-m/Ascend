package com.example.producitivityapp.fx

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.producitivityapp.data.BattleBeat
import com.example.producitivityapp.data.ExtractResult
import kotlin.math.roundToInt
import com.example.producitivityapp.data.ExtractionOffer
import com.example.producitivityapp.data.Shadow as ArmyShadow
import com.example.producitivityapp.data.ShadowForm
import com.example.producitivityapp.data.ShadowGrade
import com.example.producitivityapp.data.ShadowLogic
import com.example.producitivityapp.data.SystemMessage
import com.example.producitivityapp.ui.theme.Danger
import com.example.producitivityapp.ui.theme.Gold
import com.example.producitivityapp.ui.theme.Ice
import com.example.producitivityapp.ui.theme.Muted
import com.example.producitivityapp.ui.theme.Success
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/** The shadow army's own colours: void purple and cold violet. */
val Void = Color(0xFF7B5CFF)
val VoidDeep = Color(0xFF2A1858)
private val Ember = Color(0xFFFF3B4E)

fun gradeTint(g: ShadowGrade): Color = when (g) {
    ShadowGrade.SOLDIER -> Color(0xFF9AA6FF)
    ShadowGrade.ELITE -> Color(0xFF8F7BFF)
    ShadowGrade.KNIGHT -> Color(0xFFB07BFF)
    ShadowGrade.COMMANDER -> Color(0xFFD08BFF)
    ShadowGrade.MARSHAL -> Gold
}

// ==================================================================== shared effects

/** Black-violet smoke rising in columns from the ground. [height] 0..1 of the screen. */
fun DrawScope.smokeColumns(height: Float, t: Float, seed: Int = 5, count: Int = 22, alpha: Float = 1f) {
    if (height <= 0f || alpha <= 0f) return
    val r = Random(seed)
    repeat(count) { i ->
        val x = r.nextFloat() * size.width
        val tall = (.35f + r.nextFloat() * .65f) * height * size.height
        val width = (14 + r.nextFloat() * 26).dp.toPx()
        val ph = r.nextFloat() * 6.28f
        var y = size.height
        var k = 0
        while (y > size.height - tall && k < 18) {
            val f = (size.height - y) / tall.coerceAtLeast(1f)
            val wob = sin(t * .004f + ph + f * 4f) * width * .8f
            val rad = width * (1.1f - f * .6f)
            drawCircle(
                Brush.radialGradient(listOf(Color(0xFF2B1A55).copy(alpha = .55f * (1 - f) * alpha), Color(0xFF0C0718).copy(alpha = .3f * (1 - f) * alpha), Color.Transparent), Offset(x + wob, y), rad),
                rad, Offset(x + wob, y),
            )
            y -= rad * .8f
            k++
        }
        if (i % 3 == 0) drawCircle(Void.copy(alpha = .12f * alpha), 2.dp.toPx(), Offset(x + sin(t * .003f + ph) * 20f, size.height - tall))
    }
}

/** Fog lying on the ground. */
fun DrawScope.groundFog(t: Float, alpha: Float, color: Color = VoidDeep) {
    if (alpha <= 0f) return
    for (i in 0 until 3) {
        val y = size.height * (.78f + i * .07f)
        val drift = sin(t * .0007f + i * 2f) * size.width * .08f
        drawOval(
            Brush.radialGradient(listOf(color.copy(alpha = .45f * alpha), Color.Transparent), Offset(size.width / 2 + drift, y), size.width * .7f),
            topLeft = Offset(-size.width * .2f + drift, y - size.height * .06f),
            size = androidx.compose.ui.geometry.Size(size.width * 1.4f, size.height * .12f),
        )
    }
}

// ==================================================================== ARISE

private enum class Arise { INTRO, READY, BIND, FAILED, SUCCESS, LOST, FULL, SPENT }

/** Resonance: releasing ARISE inside the gold arc. */
private const val RESONANCE_BONUS = 15
/** Binding: each tap while the shadow struggles adds 1%, up to this. */
private const val BIND_MAX = 10
private const val BIND_MS = 1700L

/**
 * The extraction ritual.
 *
 * 1. Hold ARISE: a dark pool spreads and tendrils climb toward the remains. A gold arc marks the
 *    resonance zone. Let go inside it for +15%; hold to the end for a plain try; let go too early
 *    and the charge drains.
 * 2. Bind: the shadow struggles half-risen. Tap as fast as you can; each tap pulls it up (+1%, up to +10%).
 * 3. The System rolls. Success: a pillar of light, ARISE, the shadow rises and its eyes ignite.
 *    Failure: the tendrils snap and the smoke collapses; the next try is easier. Three tries.
 */
@Composable
fun ExtractionScene(
    offer: ExtractionOffer,
    startChance: Int,
    armyFull: Boolean,
    onAttempt: (bonus: Int) -> ExtractResult,
    onRest: () -> Unit,
    onDone: () -> Unit,
) {
    var phase by remember { mutableStateOf(Arise.INTRO) }
    var phaseKey by remember { mutableIntStateOf(0) }
    fun go(p: Arise) { phase = p; phaseKey++ }
    var chance by remember { mutableIntStateOf(startChance) }
    var left by remember { mutableIntStateOf(ShadowLogic.MAX_ATTEMPTS - offer.attempts) }
    var shadow by remember { mutableStateOf<ArmyShadow?>(null) }
    var absorbed by remember { mutableIntStateOf(0) }
    val charge = remember { Animatable(0f) }
    var charging by remember { mutableStateOf(false) }
    // Where the resonance arc sits this try (fraction of the ring).
    var zone by remember { mutableStateOf(.62f + Random.nextFloat() * .16f) }
    var resonance by remember { mutableIntStateOf(0) }
    var taps by remember { mutableIntStateOf(0) }
    var verdict by remember { mutableStateOf("") }
    val shake = remember { ShakeState() }
    val scope = rememberCoroutineScope()
    var finished by remember { mutableStateOf(false) }
    fun finish() { if (!finished) { finished = true; SoundFx.stop(Sfx.ARISE_CHARGE); onDone() } }
    val zoneEnd = zone + .14f

    val t = rememberTimeline(6000, phaseKey)
    val clock = rememberTimeline(600_000)

    fun resolve() {
        charging = false
        val bonus = resonance + taps.coerceAtMost(BIND_MAX)
        when (val r = onAttempt(bonus)) {
            is ExtractResult.Success -> { shadow = r.shadow; absorbed = r.absorbed; go(Arise.SUCCESS) }
            is ExtractResult.Failed -> { left = r.attemptsLeft; chance = r.nextChance; go(Arise.FAILED) }
            ExtractResult.Lost -> go(Arise.LOST)
            ExtractResult.NoRoom -> go(Arise.FULL)
            ExtractResult.Spent -> go(Arise.SPENT)
        }
    }

    LaunchedEffect(phaseKey) {
        when (phase) {
            Arise.INTRO -> {
                SoundFx.play(Sfx.HEARTBEAT, gain = .8f); Haptics.heartbeat()
                delay(700); SoundFx.play(Sfx.SHADOW_WHISPER, gain = .7f)
                delay(800)
                go(if (armyFull) Arise.FULL else Arise.READY)
            }
            Arise.BIND -> {
                SoundFx.play(Sfx.ARISE_CHARGE, rate = 1.2f, gain = .6f)
                delay(BIND_MS)
                SoundFx.stop(Sfx.ARISE_CHARGE)
                resolve()
            }
            Arise.SUCCESS -> {
                SoundFx.play(Sfx.ARISE); Haptics.heavy()
                launch { shake.shake(1.8f, 1000) }
                launch { ShadowSound.layer(1500, .8f) }
                delay(1700)
                SoundFx.play(Sfx.EYES_IGNITE); Haptics.impact()
                delay(150); SoundFx.play(Sfx.SHING, gain = .45f)
            }
            Arise.FAILED -> {
                SoundFx.play(Sfx.ARISE_FAIL); Haptics.fade()
                launch { shake.shake(.7f, 500) }
                delay(2100)
                if (phase == Arise.FAILED) go(Arise.READY)
            }
            Arise.LOST -> { SoundFx.play(Sfx.SHADOW_FALL); Haptics.fade() }
            Arise.FULL, Arise.SPENT -> SoundFx.play(Sfx.DENY)
            Arise.READY -> { resonance = 0; taps = 0; verdict = ""; zone = .62f + Random.nextFloat() * .16f }
        }
    }
    // Rising haptics while charging; a pulse as the charge enters the resonance zone.
    LaunchedEffect(charging) {
        var inZoneBuzzed = false
        while (charging) {
            val c = charge.value
            if (!inZoneBuzzed && c >= zone) { inZoneBuzzed = true; Haptics.impact() }
            Haptics.tick(); delay((220 - 150 * c).toLong().coerceAtLeast(60))
        }
    }

    BackHandler { if (phase != Arise.SUCCESS || t > 2600) finish() }
    val c = charge.value
    val canTapClose = (phase == Arise.SUCCESS && t > 2600) || phase == Arise.LOST || phase == Arise.FULL || phase == Arise.SPENT
    val bindPull = if (phase == Arise.BIND) taps.coerceAtMost(BIND_MAX) / BIND_MAX.toFloat() else 0f
    // The camera pushes in on the ritual and kicks back as the shadow rises.
    val zoom = when (phase) {
        Arise.READY -> 1f + .06f * c
        Arise.BIND -> 1.06f + .04f * bindPull + .01f * sin(t * .05f)
        Arise.SUCCESS -> 1f + .12f * (1 - easeOut(seg(t, 0f, 900f)))
        else -> 1f
    }
    val fig = shadow
    Box(
        Modifier.fillMaxSize()
            .background(Color.Black.copy(alpha = .95f * seg(t + if (phase == Arise.INTRO) 0f else 1000f, 0f, 400f)))
            .pointerInput(phase, canTapClose) {
                detectTapGestures {
                    when {
                        canTapClose -> finish()
                        phase == Arise.FAILED -> go(Arise.READY)
                        phase == Arise.BIND -> {
                            taps++
                            SoundFx.play(Sfx.BIND_TAP, rate = 1f + taps.coerceAtMost(BIND_MAX) * .04f)
                            Haptics.tick()
                            scope.launch { shake.shake(.25f, 120) }
                        }
                    }
                }
            }
            .shake(shake),
        contentAlignment = Alignment.Center,
    ) {
        // ---- the world
        Box(Modifier.fillMaxSize().graphicsLayer { scaleX = zoom; scaleY = zoom }) {
            FullScreenCanvas {
                vignette(Void, .25f + .45f * c + .3f * bindPull + if (phase == Arise.SUCCESS) .3f * (1 - seg(t, 0f, 2500f)) else 0f)
                groundFog(clock, 1f)
                val smoke = when (phase) {
                    Arise.READY -> .12f + .75f * c
                    Arise.BIND -> .85f + .1f * bindPull
                    Arise.SUCCESS -> 1f - seg(t, 600f, 2400f) * .7f
                    Arise.FAILED -> (.8f * (1 - easeOut(seg(t, 0f, 900f))))
                    else -> .1f
                }
                smokeColumns(smoke, clock, seed = offer.id.toInt())
                val ground = Offset(center.x, size.height * .66f)
                // The pool of darkness the shadow is pulled from, and its tendrils.
                val pool = when (phase) {
                    Arise.READY -> .3f + .7f * c
                    Arise.BIND -> 1f
                    Arise.SUCCESS -> 1f - seg(t, 1200f, 1200f)
                    Arise.FAILED -> 1f - easeOut(seg(t, 0f, 800f))
                    Arise.INTRO -> .3f * seg(t, 300f, 900f)
                    else -> .2f
                }
                drawShadowPool(ground, size.width * .42f * pool, pool, clock)
                val reach = when (phase) {
                    Arise.READY -> c
                    Arise.BIND -> .9f + .1f * sin(t * .02f)
                    Arise.FAILED -> 1f - seg(t, 0f, 300f)
                    else -> 0f
                }
                drawTendrils(ground, size.height * .32f * reach, reach, clock, snap = if (phase == Arise.FAILED) seg(t, 0f, 500f) else 0f, seed = offer.id.toInt())
                if (phase == Arise.SUCCESS) {
                    if (t < 240f) drawRect(Color(0xFFD9CCFF).copy(alpha = 1f - t / 240f))
                    // A pillar of violet light where it rises.
                    val beam = seg(t, 0f, 300f) * (1 - seg(t, 1600f, 1400f))
                    drawRect(
                        Brush.horizontalGradient(listOf(Color.Transparent, Void.copy(alpha = .5f * beam), Color.White.copy(alpha = .35f * beam), Void.copy(alpha = .5f * beam), Color.Transparent),
                            center.x - size.width * .2f, center.x + size.width * .2f),
                        topLeft = Offset(center.x - size.width * .2f, 0f), size = androidx.compose.ui.geometry.Size(size.width * .4f, ground.y),
                    )
                    shockwave(seg(t, 0f, 900f), Void)
                    shockwave(seg(t, 1650f, 900f), Color.White.copy(alpha = .6f))
                    magicCircle(size.minDimension * .42f, clock * .02f, Void, .35f * (1 - seg(t, 2400f, 1500f)), center = Offset(center.x, size.height * .62f))
                }
                if (phase == Arise.BIND && resonance > 0) magicCircle(size.minDimension * .38f, clock * .05f, Gold, .3f, center = ground)
            }
            if (phase == Arise.SUCCESS) RisingMotes(Void, Modifier.alpha(seg(t, 200f, 600f)), count = 70, seed = 77, speed = 6000)

            // ---- the shadow (or the stirring remains)
            val rise = when (phase) {
                Arise.SUCCESS -> easeOut(seg(t, 250f, 1500f))
                Arise.READY -> .04f + .2f * c
                Arise.BIND -> .24f + .36f * bindPull + .02f * sin(t * .04f)
                Arise.FAILED -> .3f * (1 - seg(t, 0f, 700f))
                else -> .04f
            }
            Box(Modifier.fillMaxSize().padding(bottom = 120.dp), contentAlignment = Alignment.Center) {
                ShadowFigure(
                    fig?.form ?: ShadowForm.of(offer.stat), fig?.grade ?: ShadowGrade.SOLDIER, fig?.seed ?: offer.id.toInt(),
                    Modifier.size(240.dp, 320.dp).graphicsLayer {
                        translationY = 40.dp.toPx()
                        // The shadow fights the pull while you bind it.
                        translationX = if (phase == Arise.BIND) sin(t * .06f) * 6.dp.toPx() * (1 - bindPull) else 0f
                    },
                    rise = rise, eyes = if (phase == Arise.SUCCESS) seg(t, 1700f, 300f) else if (phase == Arise.BIND) .25f * bindPull else 0f,
                )
            }
        }

        // ---- words
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 28.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val top = if (phase == Arise.SUCCESS) 1f - seg(t, 1900f, 300f) else if (phase == Arise.BIND) .35f else 1f
            Column(Modifier.alpha(top), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("[ SYSTEM ]", style = label, color = Void, modifier = Modifier.rise(seg(t + 1000f * (phase != Arise.INTRO).toInt(), 0f, 400f)))
                Spacer(Modifier.height(8.dp))
                GlitchText("EXTRACTION AVAILABLE", label.copy(fontSize = 17.sp, letterSpacing = 4.sp), Ice, if (phase == Arise.INTRO) 1f - seg(t, 200f, 900f) else 0f, glow = Void)
                Spacer(Modifier.height(10.dp))
                Text(offer.name.uppercase(), style = body.copy(fontSize = 17.sp, shadow = Shadow(Void, blurRadius = 16f)), color = Ice)
                Text(offer.origin, style = body.copy(fontSize = 12.sp), color = Muted, modifier = Modifier.padding(top = 4.dp))
                Text(
                    "${ShadowForm.of(offer.stat).label.uppercase()} · ${offer.source.label.uppercase()}",
                    style = label.copy(fontSize = 11.sp), color = Void, modifier = Modifier.padding(top = 6.dp),
                )
            }
            Spacer(Modifier.weight(1f))
            when (phase) {
                Arise.INTRO -> {}
                Arise.READY -> AriseButton(chance, left, c, zone, zoneEnd, verdict, onPress = {
                    if (!charging) {
                        charging = true
                        verdict = ""
                        SoundFx.play(Sfx.ARISE_CHARGE)
                        scope.launch { shake.shake(.15f, 300) }
                        scope.launch {
                            charge.snapTo(0f)
                            charge.animateTo(1f, tween(1700, easing = LinearEasing))
                            // Held all the way: a plain try.
                            SoundFx.stop(Sfx.ARISE_CHARGE)
                            charge.snapTo(0f)
                            charging = false
                            resonance = 0
                            go(Arise.BIND)
                        }
                    } else null
                }, onRelease = { job ->
                    if (job?.isActive == true) {
                        job.cancel()
                        charging = false
                        SoundFx.stop(Sfx.ARISE_CHARGE)
                        val at = charge.value
                        when {
                            at < zone - .02f -> {
                                // Too soon: the pull breaks and drains away.
                                verdict = "TOO SOON"
                                SoundFx.play(Sfx.DENY, gain = .5f)
                                scope.launch { charge.animateTo(0f, tween(250)) }
                            }
                            at <= zoneEnd -> {
                                resonance = RESONANCE_BONUS
                                SoundFx.play(Sfx.RESONANCE); Haptics.heavy()
                                scope.launch { shake.shake(.6f, 300); charge.snapTo(0f) }
                                go(Arise.BIND)
                            }
                            else -> {
                                resonance = 0
                                scope.launch { charge.snapTo(0f) }
                                go(Arise.BIND)
                            }
                        }
                    }
                }, onLater = { finish() }, onRest = { onRest(); finish() })
                Arise.BIND -> Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(bottom = 60.dp)) {
                    if (resonance > 0) Text("RESONANCE +$resonance%", style = label.copy(fontSize = 14.sp, shadow = Shadow(Gold, blurRadius = 16f)), color = Gold,
                        modifier = Modifier.slam(seg(t, 0f, 200f), 1.8f))
                    Spacer(Modifier.height(10.dp))
                    val pulse = .85f + .15f * sin(t * .03f)
                    Text("TAP TO BIND", style = big(30.sp, Void).copy(letterSpacing = 4.sp), color = Ice,
                        modifier = Modifier.graphicsLayer { scaleX = pulse; scaleY = pulse })
                    Text("+${taps.coerceAtMost(BIND_MAX)}%", style = big(22.sp, Void), color = if (taps >= BIND_MAX) Gold else Ice,
                        modifier = Modifier.padding(top = 6.dp))
                    Box(Modifier.padding(top = 10.dp).width(200.dp).height(5.dp).background(Void.copy(alpha = .2f))) {
                        Box(Modifier.fillMaxWidth(1f - seg(t, 0f, BIND_MS.toFloat())).height(5.dp).background(Void))
                    }
                }
                Arise.FAILED -> Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(bottom = 40.dp)) {
                    GlitchText("EXTRACTION FAILED", big(26.sp, Ember).copy(letterSpacing = 3.sp), Ice, 1f - seg(t, 0f, 900f), glow = Ember, modifier = Modifier.slam(seg(t, 0f, 220f), 1.6f))
                    Spacer(Modifier.height(10.dp))
                    Text("The shadow resists.", style = body, color = Ice, modifier = Modifier.rise(seg(t, 300f, 300f)))
                    Text("$left attempt${if (left == 1) "" else "s"} left · next extraction rate $chance%", style = body.copy(fontSize = 12.sp), color = Muted,
                        modifier = Modifier.padding(top = 4.dp).rise(seg(t, 500f, 300f)))
                }
                Arise.SUCCESS -> fig?.let { s ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(bottom = 64.dp)) {
                        Text(if (absorbed > 0) "REMAINS ABSORBED" else "SHADOW EXTRACTED", style = label, color = gradeTint(s.grade), modifier = Modifier.rise(seg(t, 2050f, 300f)))
                        Spacer(Modifier.height(6.dp))
                        Text(s.displayName.uppercase(), style = big(22.sp, Void).copy(letterSpacing = 2.sp), color = Ice, modifier = Modifier.slam(seg(t, 2150f, 220f), 1.5f))
                        Spacer(Modifier.height(6.dp))
                        Text("${s.form.label.uppercase()} · ${s.grade.label.uppercase()} · POWER ${s.might}", style = label.copy(fontSize = 12.sp), color = gradeTint(s.grade),
                            modifier = Modifier.rise(seg(t, 2300f, 300f)))
                        Text(if (absorbed > 0) "Your army stands at ${ShadowLogic.MAX_ARMY}: it takes them in and gains $absorbed power." else "has joined your army.", style = body.copy(fontSize = 13.sp), color = Muted, modifier = Modifier.padding(top = 6.dp).rise(seg(t, 2450f, 300f)))
                    }
                }
                Arise.LOST -> Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(bottom = 64.dp)) {
                    Text("THE REMAINS CRUMBLE", style = big(24.sp, Muted).copy(letterSpacing = 3.sp), color = Muted, modifier = Modifier.rise(seg(t, 0f, 400f)))
                    Text("Three times it refused you. This shadow is gone.", style = body.copy(fontSize = 13.sp), color = Muted,
                        modifier = Modifier.padding(top = 8.dp).rise(seg(t, 300f, 400f)))
                }
                Arise.SPENT -> Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(bottom = 64.dp)) {
                    Text("ENOUGH FOR TODAY", style = big(24.sp, Void).copy(letterSpacing = 3.sp), color = Ice, modifier = Modifier.rise(seg(t, 0f, 400f)))
                    Text("You have raised ${ShadowLogic.ARISE_PER_DAY} shadows today. These remains wait in the Shadow Realm.", style = body.copy(fontSize = 13.sp), color = Muted,
                        modifier = Modifier.padding(top = 8.dp).rise(seg(t, 300f, 400f)))
                }
                Arise.FULL -> Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(bottom = 64.dp)) {
                    Text("NOT ENOUGH MANA", style = big(24.sp, Danger).copy(letterSpacing = 3.sp), color = Ice, modifier = Modifier.rise(seg(t, 0f, 400f)))
                    Text(
                        "You can't hold another shadow. Raise your max mana (level up, perfect weeks, weekly bosses, mana crystals) " +
                            "or release a shadow in the Shadow Realm. This one waits there for ${ShadowLogic.OFFER_DAYS} days.",
                        style = body.copy(fontSize = 13.sp), color = Muted, modifier = Modifier.padding(top = 8.dp).rise(seg(t, 300f, 400f)),
                    )
                }
            }
        }
        if (canTapClose) TapHint(true, "TAP TO CONTINUE", Modifier.align(Alignment.BottomCenter))

        // The word itself.
        if (phase == Arise.SUCCESS && t < 1700f) {
            GlitchText(
                "ARISE", big(76.sp, Void).copy(letterSpacing = 12.sp), Color.White, 1f - seg(t, 100f, 700f), glow = Void,
                modifier = Modifier.slam(seg(t, 0f, 240f), 2.8f).alpha(1f - seg(t, 1100f, 600f)).graphicsLayer { translationY = -seg(t, 900f, 800f) * 120f },
            )
        } else if (phase == Arise.READY && c > 0f) {
            Text("ARISE", style = big((40 + 30 * c).sp, Void).copy(letterSpacing = (6 + 8 * c).sp), color = Color.White.copy(alpha = .15f + .5f * c))
        }
    }
}

private fun Boolean.toInt() = if (this) 1 else 0

/** The black pool in the ground, rippling. */
private fun DrawScope.drawShadowPool(at: Offset, radius: Float, strength: Float, t: Float) {
    if (radius <= 0f || strength <= 0f) return
    val h = radius * .22f
    drawOval(
        Brush.radialGradient(listOf(Color.Black.copy(alpha = .95f * strength), VoidDeep.copy(alpha = .6f * strength), Color.Transparent), at, radius),
        topLeft = Offset(at.x - radius, at.y - h), size = androidx.compose.ui.geometry.Size(radius * 2, h * 2),
    )
    for (i in 0 until 3) {
        val k = ((t * .0006f + i / 3f) % 1f)
        val r = radius * (.3f + .7f * k)
        drawOval(Void.copy(alpha = .35f * (1 - k) * strength), topLeft = Offset(at.x - r, at.y - r * .22f),
            size = androidx.compose.ui.geometry.Size(r * 2, r * .44f), style = Stroke(1.5.dp.toPx()))
    }
}

/** Tendrils of shadow climbing from the pool. [snap] 0..1 breaks them apart. */
private fun DrawScope.drawTendrils(at: Offset, length: Float, strength: Float, t: Float, snap: Float, seed: Int) {
    if (length <= 0f || strength <= 0f) return
    val r = Random(seed)
    repeat(7) { i ->
        val base = Offset(at.x + (r.nextFloat() - .5f) * size.width * .5f, at.y + (r.nextFloat() - .5f) * 10.dp.toPx())
        val ph = r.nextFloat() * 6.28f
        val len = length * (.6f + r.nextFloat() * .5f) * (1 - snap * .7f)
        val path = Path()
        path.moveTo(base.x, base.y)
        val steps = 12
        for (k in 1..steps) {
            val f = k / steps.toFloat()
            // Curling toward the middle as they rise.
            val x = base.x + (at.x - base.x) * f * .6f + sin(t * .006f + ph + f * 5f) * 14.dp.toPx() * f
            val y = base.y - len * f
            path.lineTo(x, y)
        }
        val a = strength * (1 - snap)
        drawPath(path, Color.Black.copy(alpha = .85f * a), style = Stroke((7 - i % 3).dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round))
        drawPath(path, Void.copy(alpha = .35f * a), style = Stroke(1.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round))
    }
}

/**
 * The hold-to-arise ring: the extraction rate, attempts left, and the gold resonance arc
 * ([zoneStart]..[zoneEnd] of the ring).
 */
@Composable
private fun AriseButton(
    chance: Int, left: Int, charge: Float, zoneStart: Float, zoneEnd: Float, verdict: String,
    onPress: () -> Job?, onRelease: (Job?) -> Unit, onLater: () -> Unit, onRest: () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("EXTRACTION RATE", style = label.copy(fontSize = 11.sp), color = Muted)
        Text("$chance%", style = big(30.sp, Void), color = Ice)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp, bottom = 6.dp)) {
            repeat(ShadowLogic.MAX_ATTEMPTS) { i ->
                Box(Modifier.size(8.dp).background(if (i < left) Void else Muted.copy(alpha = .3f)))
            }
        }
        Text(
            verdict.ifBlank { "Hold, and let go in the gold arc: +$RESONANCE_BONUS%" },
            style = label.copy(fontSize = 10.sp, letterSpacing = 1.sp), color = if (verdict.isBlank()) Gold.copy(alpha = .8f) else Danger,
            modifier = Modifier.padding(bottom = 10.dp),
        )
        val inZone = charge in zoneStart..zoneEnd
        Box(
            Modifier.size(140.dp).pointerInput(Unit) {
                detectTapGestures(onPress = {
                    val job = onPress()
                    tryAwaitRelease()
                    onRelease(job)
                })
            },
            contentAlignment = Alignment.Center,
        ) {
            FullScreenCanvas {
                val r = size.minDimension / 2 - 8.dp.toPx()
                val tl = Offset(center.x - r, center.y - r)
                val sz = androidx.compose.ui.geometry.Size(r * 2, r * 2)
                drawCircle(Void.copy(alpha = .18f + .3f * charge), r)
                drawCircle(Void.copy(alpha = .5f), r, style = Stroke(2.dp.toPx()))
                // The resonance arc.
                drawArc(Gold.copy(alpha = if (inZone) 1f else .55f), -90f + 360f * zoneStart, 360f * (zoneEnd - zoneStart), false, topLeft = tl, size = sz,
                    style = Stroke(if (inZone) 10.dp.toPx() else 7.dp.toPx()))
                drawArc(Color.White, -90f, 360f * charge, false, topLeft = tl, size = sz, style = Stroke(4.dp.toPx()))
                drawCircle(Brush.radialGradient(listOf((if (inZone) Gold else Void).copy(alpha = .6f * charge), Color.Transparent), center, r * 1.4f), r * 1.4f)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("ARISE", style = big(22.sp, if (inZone) Gold else Void).copy(letterSpacing = 5.sp), color = Ice)
                Text(if (inZone) "NOW!" else if (charge > 0f) "HOLD…" else "HOLD", style = label.copy(fontSize = 10.sp), color = if (inZone) Gold else Muted)
            }
        }
        Row(Modifier.padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            Text("LATER", style = label.copy(fontSize = 11.sp), color = Muted, modifier = Modifier.clickable { onLater() }.padding(10.dp))
            Text("LET IT REST", style = label.copy(fontSize = 11.sp), color = Muted.copy(alpha = .7f), modifier = Modifier.clickable { onRest() }.padding(10.dp))
        }
    }
}

// ==================================================================== awakening

@Composable
internal fun ArmyAwakenedScene(onDone: () -> Unit) {
    val t = rememberTimeline(7000)
    val clock = rememberTimeline(600_000)
    val shake = remember { ShakeState() }
    LaunchedEffect(Unit) {
        SoundFx.play(Sfx.HEARTBEAT); Haptics.heartbeat()
        delay(900); SoundFx.play(Sfx.HEARTBEAT, gain = .9f); Haptics.heartbeat()
        delay(700); SoundFx.play(Sfx.REALM_OPEN)
        delay(1500); SoundFx.play(Sfx.ARISE); Haptics.heavy()
        launch { shake.shake(1.4f, 900) }
    }
    Overlay(seg(t, 0f, 600f), t > 4300, onDone, shake) {
        FullScreenCanvas {
            vignette(Void, .5f * seg(t, 1500f, 1500f))
            groundFog(clock, seg(t, 1200f, 1500f))
            smokeColumns(seg(t, 1600f, 1800f) * .9f, clock, seed = 3, count = 28)
            if (t in 3100f..3400f) drawRect(Color(0xFFD9CCFF).copy(alpha = 1f - (t - 3100f) / 300f))
            shockwave(seg(t, 3100f, 1100f), Void)
        }
        Row(Modifier.fillMaxSize().padding(bottom = 30.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.Bottom) {
            listOf(ShadowForm.ASSASSIN to 11, ShadowForm.KNIGHT to 7, ShadowForm.MAGE to 23).forEachIndexed { i, (f, s) ->
                ShadowFigure(f, if (i == 1) ShadowGrade.KNIGHT else ShadowGrade.SOLDIER, s, Modifier.size(if (i == 1) 130.dp else 100.dp, if (i == 1) 200.dp else 160.dp),
                    rise = easeOut(seg(t, 2300f + i * 250f, 1200f)), eyes = seg(t, 3500f + i * 120f, 300f))
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 28.dp).padding(bottom = 140.dp)) {
            Text("[ SYSTEM ]", style = label, color = Void, modifier = Modifier.rise(seg(t, 300f, 400f)))
            Spacer(Modifier.height(10.dp))
            Text("Hidden requirement met.", style = body, color = Ice, modifier = Modifier.rise(seg(t, 600f, 400f)).alpha(1f - seg(t, 2900f, 300f)))
            Text("You have shown the will of a ruler.", style = body.copy(fontSize = 13.sp), color = Muted,
                modifier = Modifier.padding(top = 4.dp).rise(seg(t, 1100f, 400f)).alpha(1f - seg(t, 2900f, 300f)))
            Spacer(Modifier.height(18.dp))
            GlitchText("SHADOW\nEXTRACTION", big(38.sp, Void), Ice, 1f - seg(t, 3100f, 1100f), glow = Void, modifier = Modifier.slam(seg(t, 3100f, 260f), 2.4f))
            Text("UNLOCKED", style = label.copy(fontSize = 15.sp, letterSpacing = 8.sp), color = Void, modifier = Modifier.padding(top = 8.dp).rise(seg(t, 3600f, 300f)))
            Spacer(Modifier.height(16.dp))
            Text(
                "B-rank and stronger dungeons, long habit streaks, perfect weeks and bosses can now rise as your shadows.",
                style = body.copy(fontSize = 13.sp), color = Ice, modifier = Modifier.rise(seg(t, 3900f, 400f)),
            )
            Text(
                "Open the Shadow Realm from the bar above the tabs: tap it or swipe it up.",
                style = body.copy(fontSize = 12.sp), color = Muted, modifier = Modifier.padding(top = 8.dp).rise(seg(t, 4100f, 400f)),
            )
        }
    }
}

// ==================================================================== battle

private const val BATTLE_INTRO = 2600f
private const val STRIKE_GAP = 300f
private const val BOSS_WINDUP = 380f
private const val ROUND_GAP = 520f
private const val BEAT_FX = 620f

/** When each blow lands on the timeline, and when the battle ends. */
private fun battleTimes(beats: List<BattleBeat>): Pair<List<Float>, Float> {
    val out = ArrayList<Float>()
    var at = BATTLE_INTRO
    var round = beats.firstOrNull()?.round ?: 1
    for (b in beats) {
        if (b.round != round) { at += ROUND_GAP; round = b.round }
        at += if (b.actor < 0) BOSS_WINDUP else 0f
        out += at
        at += if (b.actor < 0) 700f else STRIKE_GAP
    }
    return out to (at + 500f)
}

/** Older or sample battle messages carry no blows: improvise a short fight that ends the same way. */
internal fun improvise(m: SystemMessage.ShadowBattle): Triple<List<BattleBeat>, Int, Int> {
    val n = m.fighters.size.coerceAtLeast(1)
    val bossMax = (m.bossPower * 3).coerceAtLeast(1)
    val armyMax = (m.armyPower * 3).coerceAtLeast(1)
    var boss = bossMax
    var army = armyMax
    val beats = ArrayList<BattleBeat>()
    for (r in 1..3) {
        for (i in 0 until n) {
            val share = if (m.won) bossMax / (3 * n) else bossMax / (6 * n)
            boss = (boss - share).coerceAtLeast(if (m.won && r == 3 && i == n - 1) 0 else 1)
            beats += BattleBeat(r, i, -1, share, crit = i == 0 && r == 2, bossHp = boss, armyHp = army)
        }
        if (m.won && r == 3) { beats += BattleBeat(r, 0, -1, boss, crit = true, bossHp = 0, armyHp = army); break }
        val hit = if (m.won) armyMax / 6 else armyMax / 3
        army = (army - hit).coerceAtLeast(if (!m.won && r == 3) 0 else 1)
        beats += BattleBeat(r, -1, r % n, hit, bossHp = boss, armyHp = if (!m.won && r == 3) 0 else army)
    }
    return Triple(beats, bossMax, armyMax)
}

/**
 * The army against a boss, replayed blow by blow. The boss claws out of a rift; the army rises;
 * then each shadow strikes in its own style (Knights cleave, Assassins blink and double-slash,
 * Mages hurl void orbs, Scouts loose arrows, Guardians raise a shield wall) with damage numbers,
 * crits and weakness hits, and the boss answers with raking claws. Victory shatters the boss into
 * embers; defeat takes the fallen. Tap to skip to the end.
 */
@Composable
internal fun ShadowBattleScene(m: SystemMessage.ShadowBattle, onManual: ((Int) -> Unit)? = null, onDone: () -> Unit) {
    val (beats, bossMax, armyMax) = remember {
        if (m.beats.isNotEmpty()) Triple(m.beats, m.bossMaxHp.coerceAtLeast(1), m.armyMaxHp.coerceAtLeast(1)) else improvise(m)
    }
    val (times, end) = remember { battleTimes(beats) }
    val total = end + 3200f
    val timeline = remember { Animatable(0f) }
    val clock = rememberTimeline(600_000)
    val shake = remember { ShakeState() }
    val scope = rememberCoroutineScope()
    var skipped by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { timeline.animateTo(total, tween(total.toInt(), easing = LinearEasing)) }
    val t = timeline.value
    val n = m.fighters.size.coerceAtLeast(1)
    val res = androidx.compose.ui.platform.LocalContext.current.resources
    val enemy = remember(m.bossStat) { EnemySprites.of(res, m.bossStat) }

    // ---- sound and impact, in time with the blows
    LaunchedEffect(Unit) {
        SoundFx.play(Sfx.REALM_GATE, gain = .8f)
        delay(500); SoundFx.play(Sfx.BOSS_ROAR); Haptics.heavy()
        launch { shake.shake(.9f, 1300) }
        delay(900); launch { ShadowSound.marching(1f) }
        delay(500); SoundFx.play(Sfx.EYES_IGNITE, gain = .6f)
        beats.forEachIndexed { i, b ->
            val wait = (times[i] - timeline.value).toLong()
            if (wait > 0) delay(wait)
            if (skipped) return@LaunchedEffect
            if (b.actor < 0) {
                SoundFx.play(Sfx.BOSS_HIT); Haptics.heavy()
                launch { shake.shake(if (b.guarded) .5f else 1f, 380) }
                if (b.guarded) SoundFx.play(Sfx.SHIELD_BASH, rate = .8f, gain = .5f)
            } else {
                val f = m.fighters.getOrNull(b.actor)?.form ?: ShadowForm.KNIGHT
                SoundFx.play(when (f) {
                    ShadowForm.KNIGHT -> Sfx.SLASH; ShadowForm.ASSASSIN -> Sfx.SLASH; ShadowForm.MAGE -> Sfx.ORB
                    ShadowForm.SCOUT -> Sfx.ARROW; ShadowForm.GUARDIAN -> Sfx.SHIELD_BASH
                }, rate = if (f == ShadowForm.ASSASSIN) 1.3f else 1f, gain = .8f)
                if (b.crit) { delay(90); SoundFx.play(Sfx.CRIT); Haptics.impact(); launch { shake.shake(.6f, 220) } }
                else Haptics.tick()
            }
        }
    }
    // ---- the outcome (plays once, at the end or straight after a skip)
    LaunchedEffect(skipped) {
        val wait = (end - timeline.value).toLong()
        if (wait > 0 && !skipped) delay(wait)
        if (m.won) {
            SoundFx.play(Sfx.BOSS_SHATTER); Haptics.heavy(); launch { shake.shake(1.4f, 900) }
            delay(1100); SoundFx.play(Sfx.DUNGEON_CLEAR_HIGH, gain = .8f); launch { ShadowSound.layer(200) }
        } else { SoundFx.play(Sfx.SHADOW_FALL); Haptics.fade() }
    }

    // Who is acting now, and the HP shown (eased toward the last blow that landed).
    fun hpAt(time: Float, boss: Boolean): Float {
        var cur = if (boss) bossMax else armyMax
        var prev = cur
        var landed = -1f
        beats.forEachIndexed { i, b -> if (times[i] + 160f <= time) { prev = cur; cur = if (boss) b.bossHp else b.armyHp; landed = times[i] + 160f } }
        val k = if (landed < 0) 1f else seg(time, landed, 260f)
        return (prev + (cur - prev) * k) / (if (boss) bossMax else armyMax).toFloat()
    }
    val bossHp = hpAt(t, true)
    val armyHp = hpAt(t, false)
    val result = t >= end
    // The boss lunges when it strikes.
    val bossLunge = beats.indices.filter { beats[it].actor < 0 }.maxOfOrNull { i ->
        val k = seg(t, times[i] - BOSS_WINDUP, BOSS_WINDUP + 300f)
        if (k <= 0f || k >= 1f) 0f else sin(k * PI).toFloat()
    } ?: 0f

    Overlay(
        .95f * seg(t, 0f, 400f), result && t > end + 900f, onDone, shake,
        hint = if (!result) "TAP TO SKIP" else "TAP TO CONTINUE",
    ) {
        // Tap during the fight: jump to the end.
        if (!result) Box(Modifier.fillMaxSize().pointerInput(Unit) {
            detectTapGestures { if (!skipped && timeline.value < end) { skipped = true; scope.launch { timeline.snapTo(end); timeline.animateTo(total, tween((total - end).toInt(), easing = LinearEasing)) } } }
        })
        FullScreenCanvas {
            val bossH = size.height * (if (m.weekly) .375f else .335f) * (1f + .10f * bossLunge)
            val bossAt = Offset(center.x, size.height * .545f + bossLunge * size.height * .05f)
            val bossCore = Offset(center.x, size.height * .36f)
            vignette(Ember, .35f * (1 - seg(t, end, 1000f)) + if (!m.won) .2f * seg(t, end, 800f) else 0f + .15f * bossLunge)
            // The rift the boss crawls out of.
            val rift = easeOut(seg(t, 0f, 700f))
            softOval(listOf(Ember.copy(alpha = .55f * rift), Ember.copy(alpha = .22f * rift), Color.Transparent), Offset(center.x, size.height * .22f), size.width * .55f * rift, size.height * .09f)
            val struck = beats.indices.maxOfOrNull { i -> if (beats[i].actor < 0 || t < times[i] + 150f) 0f else 1 - seg(t, times[i] + 150f, 240f) } ?: 0f
            drawEnemy(enemy, bossAt, bossH, clock, easeOut(seg(t, 300f, 1300f)), if (m.won) seg(t, end, 1600f) else 0f, m.bossName.hashCode(),
                hurt = struck, fury = (if (m.weekly) .5f else 0f) + .7f * bossLunge)
            groundFog(clock, 1f)

            // Each blow's effect.
            beats.forEachIndexed { i, b ->
                val k = seg(t, times[i], BEAT_FX)
                if (k <= 0f || k >= 1f) return@forEachIndexed
                if (b.actor >= 0) {
                    val from = Offset(size.width * (b.actor + 1f) / (n + 1f), size.height * .8f)
                    val f = m.fighters.getOrNull(b.actor)?.form ?: ShadowForm.KNIGHT
                    drawStrike(f, from, bossCore, k, b.crit, b.weak)
                } else {
                    // Three claw rakes across the line, and a shield wall if the Guardians held.
                    val y = size.height * .8f
                    for (c in 0 until 3) {
                        val kk = seg(k, c * .08f, .35f)
                        if (kk > 0f && kk < 1f) {
                            val x0 = size.width * (.05f + c * .05f)
                            val x1 = size.width * (.95f - c * .05f)
                            drawLine(Ember.copy(alpha = (1 - kk) * .9f), Offset(x0, y - 70.dp.toPx() + c * 26.dp.toPx()),
                                Offset(x0 + (x1 - x0) * easeOut(kk), y + 10.dp.toPx() + c * 26.dp.toPx()), (6 - c).dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
                        }
                    }
                    if (b.guarded) {
                        val g = 1 - k
                        drawArc(Color(0xFF6FC3FF).copy(alpha = .35f * g), 180f, 180f, true,
                            topLeft = Offset(size.width * .05f, y - size.width * .3f), size = androidx.compose.ui.geometry.Size(size.width * .9f, size.width * .6f))
                        drawArc(Color(0xFFBFE6FF).copy(alpha = .8f * g), 180f, 180f, false,
                            topLeft = Offset(size.width * .05f, y - size.width * .3f), size = androidx.compose.ui.geometry.Size(size.width * .9f, size.width * .6f), style = Stroke(2.dp.toPx()))
                    }
                    if (k < .12f) drawRect(Ember.copy(alpha = .25f * (1 - k / .12f)))
                }
            }
            if (m.won) {
                if (t in end..(end + 250f)) drawRect(Color.White.copy(alpha = 1f - (t - end) / 250f))
                shockwave(seg(t, end, 1000f), Ember, center = bossCore)
                particleBurst(rememberedEmbers, seg(t, end, 1400f), Ember, center = bossCore)
            }
        }

        // Damage numbers.
        Box(Modifier.fillMaxSize()) {
            beats.forEachIndexed { i, b ->
                val k = seg(t, times[i] + 120f, 900f)
                if (k <= 0f || k >= 1f) return@forEachIndexed
                val boss = b.actor >= 0
                val txt = (if (b.crit) "CRIT " else "") + "−${b.damage}" + if (b.weak) "  WEAK!" else if (!boss && b.guarded) "  GUARD" else ""
                val color = when { b.weak -> Void; b.crit -> Gold; !boss -> Ember; else -> Ice }
                Text(
                    txt, style = big(if (b.crit) 22.sp else 17.sp, color).copy(letterSpacing = 1.sp), color = if (boss) Ice else Ember,
                    modifier = Modifier.align(if (boss) Alignment.TopCenter else Alignment.BottomCenter)
                        .padding(top = if (boss) 210.dp else 0.dp, bottom = if (boss) 0.dp else 230.dp)
                        .graphicsLayer {
                            translationY = -easeOut(k) * 60.dp.toPx()
                            translationX = ((i * 53) % 140 - 70).dp.toPx() * .6f
                            alpha = 1f - seg(k, .6f, .4f)
                            val s = if (k < .12f) 1.6f - k / .12f * .6f else 1f
                            scaleX = s; scaleY = s
                        },
                )
            }
        }

        Column(Modifier.fillMaxSize().statusBarsPadding().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (m.weekly) "[ WEEKLY BOSS RAID ]" else "[ PENALTY RAID ]", style = label, color = Ember, modifier = Modifier.rise(seg(t, 200f, 300f)))
            Text(m.bossName.removePrefix("Weekly Boss: ").uppercase(), style = big(20.sp, Ember).copy(letterSpacing = 2.sp), color = Ice,
                modifier = Modifier.padding(top = 4.dp).slam(seg(t, 600f, 260f), 1.8f))
            m.weakness?.let { w ->
                Text("WEAK TO ${w.label.uppercase()}S", style = label.copy(fontSize = 11.sp), color = Void, modifier = Modifier.padding(top = 2.dp).rise(seg(t, 1100f, 300f)))
            }
            Spacer(Modifier.height(8.dp))
            HpBar("BOSS", (bossHp * bossMax).roundToInt(), bossHp, Ember, Modifier.alpha(seg(t, 900f, 300f)))
            Spacer(Modifier.weight(1f))
            val round = beats.indices.lastOrNull { times[it] <= t }?.let { beats[it].round }
            if (round != null && !result) Text("ROUND $round", style = label.copy(fontSize = 11.sp), color = Muted)
            HpBar("YOUR ARMY", (armyHp * armyMax).roundToInt(), armyHp, Void, Modifier.alpha(seg(t, 1300f, 300f)))
            Spacer(Modifier.height(6.dp))
            // The army, each shadow lunging when it strikes and staggering when hit.
            Row(Modifier.fillMaxWidth().height(150.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.Bottom) {
                m.fighters.forEachIndexed { i, f ->
                    val dying = !m.won && f.name in m.fallen
                    val lunge = beats.indices.filter { beats[it].actor == i }.maxOfOrNull { j ->
                        val k = seg(t, times[j] - 160f, 520f)
                        if (k <= 0f || k >= 1f) 0f else sin(k * PI).toFloat()
                    } ?: 0f
                    val hit = beats.indices.filter { beats[it].actor < 0 && beats[it].target == i }.maxOfOrNull { j ->
                        val k = seg(t, times[j], 420f)
                        if (k <= 0f || k >= 1f) 0f else sin(k * PI).toFloat()
                    } ?: 0f
                    val blink = f.form == ShadowForm.ASSASSIN && lunge > .45f
                    ShadowFigure(
                        f.form, f.grade, f.seed,
                        Modifier.width(52.dp).height(if (f.grade >= ShadowGrade.COMMANDER) 140.dp else 116.dp)
                            .graphicsLayer {
                                translationY = -lunge * 70.dp.toPx() + hit * 10.dp.toPx()
                                translationX = hit * 8.dp.toPx() * if (i % 2 == 0) 1 else -1
                                val sc = 1f + .18f * lunge
                                scaleX = sc; scaleY = sc
                                alpha = (if (dying) 1f - seg(t, end + 200f, 900f) else 1f) * (if (blink) .25f else 1f)
                            },
                        rise = easeOut(seg(t, 1300f + i * 110f, 700f)) * if (dying) 1f - seg(t, end + 200f, 900f) * .6f else 1f,
                        eyes = seg(t, 1900f + i * 60f, 200f), injured = hit > .2f,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Column(Modifier.alpha(seg(t, end + 200f, 400f)).padding(bottom = 70.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                GlitchText(if (m.won) "VICTORY" else "DEFEAT", big(34.sp, if (m.won) Void else Ember).copy(letterSpacing = 6.sp), Ice,
                    1f - seg(t, end + 200f, 800f), glow = if (m.won) Void else Ember, modifier = Modifier.slam(seg(t, end + 100f, 250f), 2f))
                Spacer(Modifier.height(6.dp))
                if (m.won) {
                    if (m.injured.isNotEmpty()) Text("Injured: ${m.injured.joinToString()}. Heal them with mana in the Shadow Realm.",
                        style = body.copy(fontSize = 12.sp), color = Muted)
                    if (m.reward.isNotBlank()) Text(m.reward, style = label.copy(fontSize = 12.sp), color = Gold, modifier = Modifier.padding(top = 4.dp))
                } else {
                    Text("Fallen: ${m.fallen.joinToString()}.", style = body.copy(fontSize = 13.sp), color = Ice)
                    Text("Their names rest on the Fallen Wall.", style = body.copy(fontSize = 12.sp), color = Muted, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
        // The army fights on its own; this hands the rest of the battle to you.
        if (onManual != null && !result && !skipped) Box(Modifier.fillMaxSize().statusBarsPadding().padding(10.dp), contentAlignment = Alignment.TopEnd) {
            Text("⚔ FIGHT MYSELF", style = label.copy(fontSize = 11.sp), color = Gold,
                modifier = Modifier.border(1.dp, Gold.copy(alpha = .6f)).background(Color.Black.copy(alpha = .5f))
                    .clickable { SoundFx.play(Sfx.SELECT); onManual(times.indexOfFirst { it > timeline.value }.let { if (it < 0) beats.size else it }) }
                    .padding(horizontal = 10.dp, vertical = 8.dp))
        }
    }
}

/** One shadow's attack, from its place in the line to the boss. [k] 0..1 through the effect. */
internal fun DrawScope.drawStrike(form: ShadowForm, from: Offset, boss: Offset, k: Float, crit: Boolean, weak: Boolean) {
    val c = when { weak -> Color(0xFFC9B6FF); crit -> Gold; else -> Color.White }
    val hit = seg(k, .3f, .7f)
    when (form) {
        ShadowForm.KNIGHT -> {
            // A wide cleaving arc across the boss.
            val sweep = easeOut(seg(k, .2f, .4f))
            val r = size.minDimension * .2f
            drawArc(c.copy(alpha = .9f * (1 - hit)), 200f, 140f * sweep, false,
                topLeft = Offset(boss.x - r, boss.y - r), size = androidx.compose.ui.geometry.Size(r * 2, r * 2), style = Stroke((if (crit) 9 else 6).dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round))
        }
        ShadowForm.ASSASSIN -> {
            // Blinks to the boss: two crossing slashes.
            val a = easeOut(seg(k, .25f, .25f))
            val b = easeOut(seg(k, .4f, .25f))
            val d = size.minDimension * .16f
            drawLine(c.copy(alpha = 1 - hit), Offset(boss.x - d, boss.y - d), Offset(boss.x - d + 2 * d * a, boss.y - d + 2 * d * a), 4.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
            drawLine(c.copy(alpha = 1 - hit), Offset(boss.x + d, boss.y - d), Offset(boss.x + d - 2 * d * b, boss.y - d + 2 * d * b), 4.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
            drawCircle(Void.copy(alpha = .5f * (1 - seg(k, 0f, .3f))), 18.dp.toPx(), from)
        }
        ShadowForm.MAGE -> {
            // A void orb flies up and bursts.
            val fly = easeOut(seg(k, 0f, .35f))
            val p = Offset(from.x + (boss.x - from.x) * fly, from.y + (boss.y - from.y) * fly)
            if (fly < 1f) {
                drawCircle(Brush.radialGradient(listOf(Color.White, Void, Color.Transparent), p, 22.dp.toPx()), 22.dp.toPx(), p)
            } else {
                val burst = seg(k, .35f, .5f)
                drawCircle(Brush.radialGradient(listOf(Void.copy(alpha = .8f * (1 - burst)), Color.Transparent), boss, size.minDimension * .3f * burst + 1f), size.minDimension * .3f * burst + 1f, boss)
                drawCircle(c.copy(alpha = 1 - burst), size.minDimension * .22f * burst, boss, style = Stroke(3.dp.toPx()))
            }
        }
        ShadowForm.SCOUT -> {
            // A volley of arrows streaks up.
            for (j in 0 until 3) {
                val fly = easeOut(seg(k, j * .06f, .3f))
                if (fly <= 0f || fly >= 1f) continue
                val off = (j - 1) * 14.dp.toPx()
                val tip = Offset(from.x + off + (boss.x - from.x - off) * fly, from.y + (boss.y - from.y) * fly)
                val tail = Offset(from.x + off + (boss.x - from.x - off) * (fly - .15f).coerceAtLeast(0f), from.y + (boss.y - from.y) * (fly - .15f).coerceAtLeast(0f))
                drawLine(c, tail, tip, 2.5.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
            }
            if (hit > 0f) drawCircle(c.copy(alpha = 1 - hit), 30.dp.toPx() * hit, boss, style = Stroke(2.dp.toPx()))
        }
        ShadowForm.GUARDIAN -> {
            // A shield bash: a blue flash where it strikes.
            val b = seg(k, .25f, .5f)
            drawCircle(Color(0xFF6FC3FF).copy(alpha = .6f * (1 - b)), size.minDimension * .18f * (.4f + b), boss)
            drawCircle(Color(0xFFBFE6FF).copy(alpha = 1 - b), size.minDimension * .2f * (.4f + b), boss, style = Stroke(3.dp.toPx()))
        }
    }
    // The hit flash on the boss.
    if (hit > 0f && hit < 1f) drawCircle(Brush.radialGradient(listOf(c.copy(alpha = .6f * (1 - hit)), Color.Transparent), boss, 70.dp.toPx()), 70.dp.toPx(), boss)
}

private val rememberedEmbers = List(90) {
    val r = Random(it * 31 + 7)
    Particle(r.nextFloat() * 6.28f, .4f + r.nextFloat(), 2f + r.nextFloat() * 4f, r.nextFloat())
}

@Composable
private fun HpBar(name: String, power: Int, fill: Float, color: Color, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        Row {
            Text(name, style = label.copy(fontSize = 10.sp), color = color)
            Spacer(Modifier.weight(1f))
            Text("POWER $power", style = label.copy(fontSize = 10.sp), color = Muted)
        }
        Box(Modifier.padding(top = 3.dp).fillMaxWidth().height(6.dp).background(color.copy(alpha = .15f)).border(1.dp, color.copy(alpha = .4f))) {
            Box(Modifier.fillMaxWidth(fill.coerceIn(0f, 1f)).height(6.dp).background(color))
        }
    }
}

// ==================================================================== promotion, fading, review

@Composable
internal fun ShadowPromotedScene(m: SystemMessage.ShadowPromoted, onDone: () -> Unit) {
    val t = rememberTimeline(4500)
    val shake = remember { ShakeState() }
    LaunchedEffect(Unit) {
        SoundFx.play(Sfx.PROMOTE)
        delay(800); Haptics.heavy(); launch { shake.shake(1f, 500) }
        launch { ShadowSound.layer(200, .8f) }
    }
    val c = gradeTint(m.to)
    Overlay(.92f * seg(t, 0f, 300f), t > 1800, onDone, shake) {
        FullScreenCanvas {
            // A pillar of light falls on the shadow.
            val beam = seg(t, 300f, 500f) * (1 - seg(t, 2600f, 1200f))
            drawRect(Brush.verticalGradient(listOf(c.copy(alpha = .0f), c.copy(alpha = .35f * beam), c.copy(alpha = .05f * beam))),
                topLeft = Offset(center.x - size.width * .16f, 0f), size = androidx.compose.ui.geometry.Size(size.width * .32f, size.height * .75f))
            if (t in 800f..1050f) drawRect(Color.White.copy(alpha = 1f - (t - 800f) / 250f))
            shockwave(seg(t, 800f, 900f), c)
            lightRays(c, t * .01f, .35f * seg(t, 800f, 400f) * (1 - seg(t, 2500f, 1500f)), count = 12, center = Offset(center.x, size.height * .45f))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 28.dp)) {
            Text("[ PROMOTION ]", style = label, color = c, modifier = Modifier.rise(seg(t, 100f, 300f)))
            Spacer(Modifier.height(12.dp))
            ShadowFigure(m.form, if (t < 800f) m.from else m.to, m.seed, Modifier.size(200.dp, 260.dp), aura = 1f + seg(t, 800f, 600f))
            Text(m.name.uppercase(), style = body.copy(fontSize = 17.sp, shadow = Shadow(c, blurRadius = 16f)), color = Ice, modifier = Modifier.rise(seg(t, 900f, 300f)))
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.rise(seg(t, 1100f, 300f))) {
                Text(m.from.label.uppercase(), style = label, color = gradeTint(m.from).copy(alpha = .6f))
                Text("   ▸   ", style = label, color = Muted)
                Text(m.to.label.uppercase(), style = big(22.sp, c).copy(letterSpacing = 3.sp), color = c)
            }
            if (m.to == ShadowGrade.COMMANDER) Text("A Commander may be given a name in the Shadow Realm.", style = body.copy(fontSize = 12.sp), color = Muted,
                modifier = Modifier.padding(top = 8.dp).rise(seg(t, 1400f, 300f)))
        }
    }
}

/** Shadows lost to neglect, or laid to rest with their habit. */
@Composable
internal fun ShadowsFadedScene(m: SystemMessage.ShadowsFaded, onDone: () -> Unit) {
    if (m.shadows.isEmpty()) { LaunchedEffect(Unit) { onDone() }; return }
    ShadowDeathScene(
        m.shadows, if (m.laidToRest) "LAID TO REST" else "NEGLECT HAS A COST",
        if (m.laidToRest) "Its habit is gone. It rests at peace on the Fallen Wall." else "Its loyalty broke. Its name rests on the Fallen Wall.",
        gentle = m.laidToRest, onDone = onDone,
    )
}

/** A battle, and then the death of each shadow that fell in it. */
@Composable
internal fun BattleAndMourning(m: SystemMessage.ShadowBattle, onDone: () -> Unit) {
    var saved by remember { mutableStateOf<String?>(null) }
    val lost = if (m.won) emptyList() else m.fallen.filter { it != saved }.mapNotNull { n -> m.fighters.find { it.name == n } }
    var fought by remember { mutableStateOf(false) }
    var manualAt by remember { mutableStateOf<Int?>(null) }
    val at = manualAt
    if (!fought && at != null) ManualBattle(m, at) { perfect, strikes ->
        BattleCommand.report?.invoke(m, perfect, strikes)
        saved = com.example.producitivityapp.data.ShadowLogic.spared(m, perfect, strikes).saved
        val still = if (m.won) emptyList() else m.fallen.filter { it != saved }
        if (still.isEmpty()) onDone() else fought = true
    }
    else if (!fought) ShadowBattleScene(m, onManual = { manualAt = it }) { if (lost.isEmpty()) onDone() else fought = true }
    else ShadowDeathScene(lost, "FALLEN IN BATTLE", "Killed by ${m.bossName.removePrefix("Weekly Boss: ")}. It can be revived from the Fallen Wall.", gentle = false, onDone = onDone)
}

@Composable
internal fun ArmyReviewScene(m: SystemMessage.ArmyReview, onDone: () -> Unit) {
    val t = rememberTimeline(4000)
    val clock = rememberTimeline(600_000)
    val shake = remember { ShakeState() }
    LaunchedEffect(Unit) {
        SoundFx.play(Sfx.REALM_OPEN, gain = .8f)
        launch { ShadowSound.layer(700, .8f) }
        delay(900)
        repeat(6) { SoundFx.play(Sfx.COUNT_TICK, 1f + it * .05f); delay(90) }
    }
    Overlay(.93f * seg(t, 0f, 300f), t > 1500, onDone, shake) {
        FullScreenCanvas { groundFog(clock, 1f); smokeColumns(.25f, clock, seed = 41, count = 14) }
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 24.dp)) {
            Text("[ ARMY REVIEW ]", style = label, color = Void, modifier = Modifier.rise(seg(t, 0f, 300f)))
            Text("THE WEEK OF YOUR SHADOWS", style = big(20.sp, Void).copy(letterSpacing = 2.sp), color = Ice, modifier = Modifier.padding(top = 6.dp).rise(seg(t, 150f, 300f)))
            m.top?.let { s ->
                ShadowFigure(s.form, s.grade, s.seed, Modifier.size(150.dp, 190.dp), rise = easeOut(seg(t, 300f, 900f)), eyes = seg(t, 1100f, 300f))
                Text("Strongest: ${s.name} · ${s.grade.label}", style = body.copy(fontSize = 12.sp), color = gradeTint(s.grade))
            }
            Spacer(Modifier.height(12.dp))
            val delta = m.powerNow - m.powerBefore
            RewardLine("Army power", "${countUp(m.powerBefore, m.powerNow, seg(t, 900f, 700f))}" + if (delta != 0) " (${if (delta > 0) "+" else ""}$delta)" else "",
                if (delta >= 0) Void else Danger, seg(t, 800f, 250f))
            RewardLine("Shadows held", "${m.size}", Ice, seg(t, 950f, 250f))
            RewardLine("Extracted", "${m.extracted}", Success, seg(t, 1100f, 250f))
            RewardLine("Promoted", "${m.promoted}", Gold, seg(t, 1250f, 250f))
            RewardLine("Fallen", "${m.fallen}", if (m.fallen > 0) Danger else Muted, seg(t, 1400f, 250f))
            RewardLine("Battles", "${m.won} won · ${m.lost} lost", Ice, seg(t, 1550f, 250f))
            RewardLine("Mana gained", "+${m.manaGained}", Void, seg(t, 1700f, 250f))
        }
    }
}
