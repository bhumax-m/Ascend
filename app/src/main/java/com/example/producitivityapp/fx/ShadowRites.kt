package com.example.producitivityapp.fx

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.producitivityapp.data.ShadowGrade
import com.example.producitivityapp.data.ShadowSnap
import com.example.producitivityapp.ui.theme.Gold
import com.example.producitivityapp.ui.theme.Ice
import com.example.producitivityapp.ui.theme.Muted
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

private val Blood = Color(0xFFFF4D6A)

// ==================================================================== death

/** A fleck of a dying shadow: where it is, when it crumbles (0..1) and how it drifts. */
private class Fleck(val x: Float, val y: Float, val at: Float, val drift: Float, val speed: Float, val size: Float)

private const val FLECKS_X = 22
private const val FLECKS_Y = 32

/**
 * A shadow dying: it stands, cracks of light spread through it, its eyes go out, and it crumbles
 * into ash from the head down. [k] 0..1 is the whole death.
 */
@Composable
internal fun DyingShadow(s: ShadowSnap, k: Float, modifier: Modifier = Modifier) {
    val glow = shadowGlow(s.form)
    val flecks = remember(s.seed) {
        val r = Random(s.seed + 5)
        List(FLECKS_X * FLECKS_Y) { i ->
            // Off the grid a little, so the edge is ragged.
            val x = (i % FLECKS_X + .5f + (r.nextFloat() - .5f) * .8f) / FLECKS_X
            val y = (i / FLECKS_X + .5f + (r.nextFloat() - .5f) * .8f) / FLECKS_Y
            // Head first, the edges before the middle, unevenly.
            val at = (y * .62f + (1 - kotlin.math.abs(x - .5f) * 2) * .14f + r.nextFloat() * .24f).coerceIn(0f, 1f)
            Fleck(x, y, at, (r.nextFloat() - .35f) * .5f, .25f + r.nextFloat() * .5f, .4f + r.nextFloat())
        }
    }
    val crack = seg(k, .12f, .33f)
    val crumble = seg(k, .48f, .42f) * 1.12f
    val eyes = if (k < .42f) 1f - .5f * seg(k, .1f, .3f) * (if (((k * 90).toInt()) % 3 == 0) 1f else .2f) else 1f - seg(k, .42f, .05f)
    Box(modifier, contentAlignment = Alignment.BottomCenter) { Box(Modifier.fillMaxHeight().aspectRatio(.78f, matchHeightConstraintsFirst = true)) {
        ShadowFigure(
            s.form, s.grade, s.seed,
            Modifier.fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    crackOver(s.seed, crack, glow)
                    if (crumble > 0f) {
                        val r = size.width / FLECKS_X
                        flecks.forEach { f ->
                            val gone = ((crumble - f.at) / .09f).coerceIn(0f, 1f)
                            if (gone > 0f) drawCircle(Color.Black, r * (.95f + .35f * f.size.coerceAtMost(1f)) * gone, Offset(f.x * size.width, f.y * size.height), blendMode = BlendMode.DstOut)
                        }
                    }
                },
            eyes = eyes, animate = k < .5f, aura = 0f, injured = k > .16f && k < .22f,
        )
        FullScreenCanvas {
            if (crumble <= 0f) return@FullScreenCanvas
            // The figure fills roughly the middle of its box.
            flecks.forEachIndexed { i, f ->
                if (i % 2 == 1 || f.x < .16f || f.x > .84f || f.y < .06f) return@forEachIndexed
                val life = (crumble - f.at) / .42f
                if (life <= 0f || life >= 1f) return@forEachIndexed
                val e = easeOut(life)
                val p = Offset(
                    (f.x + f.drift * e * .5f) * size.width + sin(life * 9f + f.x * 20f) * 5.dp.toPx(),
                    (f.y - f.speed * e * .55f) * size.height,
                )
                val hot = (1 - life * 2.4f).coerceIn(0f, 1f)
                drawCircle(glow.copy(alpha = .28f * hot), size.width * .010f * f.size, p)
                drawCircle((if (hot > .45f) Color.White else Color(0xFF6D6880)).copy(alpha = (1 - life) * .85f), size.width * .0042f * f.size, p)
            }
        }
    } }
}

private const val DEATH_MS = 4600

/**
 * The death of one or more shadows, one after the other. [cause] is the line under the name;
 * [gentle] = laid to rest rather than lost.
 */
@Composable
internal fun ShadowDeathScene(shadows: List<ShadowSnap>, title: String, cause: String, gentle: Boolean, onDone: () -> Unit) {
    var i by remember { mutableIntStateOf(0) }
    val s = shadows.getOrNull(i) ?: return
    val accent = if (gentle) Void else Blood
    key(i) {
        val t = rememberTimeline(DEATH_MS)
        val clock = rememberTimeline(600_000)
        val shake = remember { ShakeState() }
        LaunchedEffect(Unit) {
            SoundFx.play(Sfx.HEARTBEAT, gain = .8f); Haptics.heartbeat()
            delay(620)
            // The cracks come in three jolts.
            repeat(3) { j ->
                SoundFx.play(Sfx.BOSS_HIT, rate = 1.5f + j * .15f, gain = .35f); Haptics.tick()
                launch { shake.shake(.25f + .15f * j, 180) }
                delay(430)
            }
            SoundFx.play(Sfx.HEARTBEAT, rate = .8f, gain = .5f)
            delay(250)
            SoundFx.play(Sfx.SHADOW_FALL, gain = if (gentle) .6f else 1f); Haptics.fade()
        }
        Overlay(
            .94f * seg(t, 0f, 350f), t > 1500f, shake = shake, hint = if (t < DEATH_MS - 400f) "TAP TO SKIP" else "TAP TO CONTINUE",
            onDismiss = { if (i < shadows.lastIndex) i++ else onDone() },
        ) {
            FullScreenCanvas {
                vignette(accent, .28f * seg(t, 600f, 900f) * (1 - seg(t, 3600f, 900f)))
                groundFog(clock, .8f)
                smokeColumns(.16f + .2f * seg(t, 2300f, 1500f), clock, seed = s.seed, count = 12, alpha = .8f)
                // One last light above it.
                val beam = seg(t, 200f, 600f) * (1 - seg(t, 1900f, 400f))
                drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = .10f * beam), Color.Transparent)),
                    topLeft = Offset(center.x - size.width * .22f, 0f), size = Size(size.width * .44f, size.height * .68f))
                if (t in 1950f..2150f) drawRect(accent.copy(alpha = .22f * (1 - (t - 1950f) / 200f)))
            }
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 8.dp, vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("[ SYSTEM ]", style = label, color = accent, modifier = Modifier.rise(seg(t, 0f, 300f)))
                Text(title, style = big(20.sp, accent).copy(letterSpacing = 3.sp), color = Ice, modifier = Modifier.padding(top = 6.dp).rise(seg(t, 150f, 300f)))
                DyingShadow(s, seg(t, 0f, DEATH_MS.toFloat()), Modifier.fillMaxWidth().weight(1f).padding(top = 8.dp).alpha(seg(t, 50f, 500f)))
                Text(s.name.uppercase(), style = big(22.sp, accent).copy(letterSpacing = 2.sp), color = Ice, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.rise(seg(t, 500f, 400f)))
                Text("${s.form.label.uppercase()} · ${s.grade.label.uppercase()}", style = label.copy(fontSize = 11.sp), color = gradeTint(s.grade),
                    modifier = Modifier.padding(top = 4.dp).rise(seg(t, 650f, 400f)))
                Box(Modifier.height(62.dp).padding(top = 8.dp), contentAlignment = Alignment.TopCenter) {
                    Text(cause, style = body.copy(fontSize = 13.sp), color = Muted, modifier = Modifier.rise(seg(t, 2500f, 400f)))
                }
                if (shadows.size > 1) Text("${i + 1} of ${shadows.size}", style = label.copy(fontSize = 10.sp), color = Muted)
                Spacer(Modifier.height(56.dp))
            }
        }
    }
}

// ==================================================================== naming

/**
 * A Commander receives its name. It kneels in the ritual circle as a black silhouette; each letter
 * burns into the air and sends a spark into its chest, filling it with colour; on the last letter a
 * beam strikes, it flares white, stands, and its eyes ignite in its class's colour.
 */
@Composable
internal fun ShadowNamedScene(s: ShadowSnap, name: String, onDone: () -> Unit) {
    val letters = name.trim().uppercase()
    val perLetter = (1500f / letters.length.coerceAtLeast(1)).coerceIn(70f, 170f)
    val written = 1300f + perLetter * letters.length
    val total = written + 3400f
    val t = rememberTimeline(total.toInt())
    val clock = rememberTimeline(600_000)
    val shake = remember { ShakeState() }
    val c = if (s.grade == ShadowGrade.MARSHAL) Gold else shadowGlow(s.form)
    LaunchedEffect(Unit) {
        SoundFx.play(Sfx.SHADOW_WHISPER, gain = .9f); Haptics.heartbeat()
        delay(1300)
        letters.forEachIndexed { i, ch ->
            if (!ch.isWhitespace()) { SoundFx.play(Sfx.BIND_TAP, rate = .9f + i * .035f, gain = .75f); Haptics.tick() }
            delay(perLetter.toLong())
        }
        delay(250)
        SoundFx.play(Sfx.RESONANCE); SoundFx.play(Sfx.PROMOTE, gain = .9f); Haptics.heavy()
        launch { shake.shake(1.2f, 700) }
        delay(500); SoundFx.play(Sfx.EYES_IGNITE); SoundFx.play(ShadowSound.accent(s.form), gain = .7f)
    }
    val strike = written + 250f
    val lift = easeOut(seg(t, strike, 900f))
    // How much of the name has been given (the silhouette fills with colour as it grows).
    val given = seg(t, 1300f, written - 1300f)
    val flare = if (t < strike) 0f else 1f - seg(t, strike, 900f)
    val fit = when { letters.length > 16 -> 20.sp; letters.length > 10 -> 26.sp; else -> 34.sp }
    Overlay(.95f * seg(t, 0f, 400f), t > written + 1500f, onDone, shake) {
        FullScreenCanvas {
            val ground = Offset(center.x, size.height * .70f)
            vignette(c, .30f * seg(t, 200f, 900f))
            groundFog(clock, 1f)
            smokeColumns(.2f + .35f * lift, clock, seed = s.seed, count = 16, alpha = .9f)
            // The ritual circle on the ground, and a second one in the air once it stands.
            softOval(listOf(c.copy(alpha = .30f * seg(t, 300f, 700f)), Color.Transparent), ground, size.width * .42f, size.height * .05f)
            magicCircle(size.minDimension * (.32f + .12f * lift), clock * .02f, c, .5f * seg(t, 500f, 700f), center = Offset(center.x, size.height * .44f))
            if (lift > 0f) magicCircle(size.minDimension * .20f, -clock * .03f, c, .35f * lift * (1 - seg(t, strike + 2000f, 1000f)), center = Offset(center.x, size.height * .44f))
            // A spark for each letter, from the letter into the kneeling shadow's chest.
            val n = letters.length.coerceAtLeast(1)
            val chW = fit.toPx() * .72f
            letters.forEachIndexed { i, ch ->
                if (ch.isWhitespace()) return@forEachIndexed
                val k = seg(t, 1300f + i * perLetter + 120f, 520f)
                if (k <= 0f || k >= 1f) return@forEachIndexed
                val from = Offset(center.x + (i - (n - 1) / 2f) * chW, size.height * .80f)
                val to = Offset(center.x, size.height * .47f)
                val e = easeOut(k)
                val p = Offset(from.x + (to.x - from.x) * e, from.y + (to.y - from.y) * e - sin(k * PI.toFloat()) * 40.dp.toPx())
                drawCircle(c.copy(alpha = .35f * (1 - k)), 14.dp.toPx(), p)
                drawCircle(Color.White.copy(alpha = 1 - k * .6f), 3.dp.toPx(), p)
            }
            if (t > strike) {
                val beam = seg(t, strike, 250f) * (1 - seg(t, strike + 1250f, 1500f))
                drawRect(
                    Brush.horizontalGradient(listOf(Color.Transparent, c.copy(alpha = .45f * beam), Color.White.copy(alpha = .30f * beam), c.copy(alpha = .45f * beam), Color.Transparent),
                        center.x - size.width * .24f, center.x + size.width * .24f),
                    topLeft = Offset(center.x - size.width * .24f, 0f), size = Size(size.width * .48f, ground.y),
                )
                lightRays(c, clock * .01f, .30f * beam, count = 14, center = Offset(center.x, size.height * .44f))
                shockwave(seg(t, strike, 900f), c, center = Offset(center.x, size.height * .5f))
                if (t < strike + 230f) drawRect(Color.White.copy(alpha = .85f * (1 - (t - strike) / 230f)))
            }
        }
        RisingMotes(c, Modifier.alpha(seg(t, 900f, 900f)), count = 46, seed = 61, speed = 8000)
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("[ SYSTEM ]", style = label, color = c, modifier = Modifier.rise(seg(t, 100f, 400f)))
            Text(if (t < strike) "BESTOWING A NAME" else "A NAME IS GIVEN", style = big(19.sp, c).copy(letterSpacing = 3.sp), color = Ice,
                modifier = Modifier.padding(top = 6.dp).rise(seg(t, 250f, 400f)))
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.BottomCenter) {
                val pose = Modifier.fillMaxSize().graphicsLayer {
                    // Kneeling: smaller and lower, until the name is whole.
                    val z = .80f + .20f * lift
                    scaleX = z; scaleY = z
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(.5f, 1f)
                    translationY = (1 - lift) * 10.dp.toPx() - sin(lift * PI.toFloat()) * 14.dp.toPx()
                    alpha = seg(t, 100f, 700f)
                }
                // Its outline, burning in its colour once it stands.
                if (lift > 0f) ShadowFigure(s.form, s.grade, s.seed, pose.graphicsLayer { scaleX = 1.05f; scaleY = 1.03f; alpha = .55f * lift * (.7f + .3f * sin(clock * .004f)) },
                    eyes = 0f, aura = 0f, tint = c, tintAmount = 1f)
                ShadowFigure(
                    s.form, s.grade, s.seed, pose,
                    rise = .74f + .26f * lift, eyes = .15f * given + .85f * seg(t, strike + 500f, 300f), aura = 2.4f * lift,
                    tint = if (flare > 0f) Color.White else Color.Black, tintAmount = if (flare > 0f) flare * .9f else 1f - .75f * given,
                )
            }
            // The letters, burning in one at a time.
            Row(Modifier.height(64.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                letters.forEachIndexed { i, ch ->
                    val k = seg(t, 1300f + i * perLetter, 420f)
                    Text(
                        ch.toString(), style = big(fit, if (k < 1f) Color.White else c).copy(letterSpacing = 1.sp), color = if (k < .6f) Color.White else Ice, softWrap = false,
                        modifier = Modifier.graphicsLayer {
                            alpha = seg(k, 0f, .25f)
                            val z = 1f + 1.6f * (1 - easeOut(k)) + .12f * seg(t, strike, 120f) * (1 - seg(t, strike + 120f, 300f))
                            scaleX = z; scaleY = z
                            translationY = (1 - easeOut(k)) * -30f
                        },
                    )
                }
            }
            Text("${s.grade.label.uppercase()} · ${s.form.label.uppercase()}", style = label.copy(fontSize = 12.sp), color = gradeTint(s.grade),
                modifier = Modifier.rise(seg(t, strike + 550f, 300f)))
            Text("It will answer to no other.", style = body.copy(fontSize = 13.sp), color = Muted, modifier = Modifier.padding(top = 6.dp).rise(seg(t, strike + 850f, 400f)))
            Spacer(Modifier.height(60.dp).size(1.dp))
        }
    }
}

// ==================================================================== revival

private const val REVIVE_MS = 6200

/**
 * A fallen shadow returns. Its name glows on its stone in the Fallen Wall; light cracks the stone
 * and it bursts; the shards pour into a pool of shadow, and the soldier re-forms from its feet up as
 * a black shape, mana streaming into it, until its eyes ignite and its colour comes back.
 */
@Composable
internal fun ShadowRevivedScene(s: ShadowSnap, mana: Int, onDone: () -> Unit) {
    val t = rememberTimeline(REVIVE_MS)
    val clock = rememberTimeline(600_000)
    val shake = remember { ShakeState() }
    val c = shadowGlow(s.form)
    LaunchedEffect(Unit) {
        SoundFx.play(Sfx.SHADOW_WHISPER, gain = .8f); Haptics.heartbeat()
        delay(500)
        repeat(3) { j -> SoundFx.play(Sfx.BIND_TAP, rate = .8f + j * .12f, gain = .7f); Haptics.tick(); launch { shake.shake(.15f + .1f * j, 160) }; delay(260) }
        delay(120); SoundFx.play(Sfx.BOSS_SHATTER, rate = 1.3f, gain = .6f); Haptics.heavy(); launch { shake.shake(.8f, 400) }
        delay(500); SoundFx.play(Sfx.REALM_RUMBLE, gain = .7f)
        delay(700); SoundFx.play(Sfx.ARISE, gain = .8f)
        delay(1300); SoundFx.play(Sfx.EYES_IGNITE); Haptics.impact(); SoundFx.play(ShadowSound.accent(s.form), gain = .6f)
    }
    val crack = seg(t, 500f, 800f)
    val burst = seg(t, 1350f, 700f)
    val reform = seg(t, 1900f, 1900f)
    val color = seg(t, 3600f, 700f)
    val shards = remember(s.seed) {
        val r = Random(s.seed + 13)
        List(60) { floatArrayOf(r.nextFloat() - .5f, r.nextFloat() - .5f, r.nextFloat(), .5f + r.nextFloat()) }
    }
    Overlay(.95f * seg(t, 0f, 350f), t > 3800f, onDone, shake, hint = if (t < REVIVE_MS - 400f) "TAP TO SKIP" else "TAP TO CONTINUE") {
        FullScreenCanvas {
            val ground = Offset(center.x, size.height * .70f)
            val stone = Offset(center.x, size.height * .40f)
            vignette(Void, .32f * seg(t, 200f, 800f))
            groundFog(clock, .9f)
            smokeColumns(.15f + .25f * reform, clock, seed = s.seed + 3, count = 12, alpha = .8f)
            // The stone, before it breaks.
            if (burst < 1f) {
                val w = size.width * .70f; val h = size.height * .19f
                val a = seg(t, 100f, 500f) * (1 - burst)
                drawRect(Color(0xFF14121E).copy(alpha = a), Offset(stone.x - w / 2, stone.y - h / 2), Size(w, h))
                drawRect(c.copy(alpha = .55f * a), Offset(stone.x - w / 2, stone.y - h / 2), Size(w, h), style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
                // Cracks running out from the middle.
                val rr = Random(s.seed)
                repeat(9) { i ->
                    val ang = rr.nextFloat() * 6.28f
                    val len = (w * .3f + rr.nextFloat() * w * .3f) * seg(crack, i * .06f, .5f)
                    val end = Offset(stone.x + kotlin.math.cos(ang) * len, stone.y + sin(ang) * len * .5f)
                    drawLine(c.copy(alpha = a), stone, end, 2.dp.toPx())
                    drawLine(Color.White.copy(alpha = .8f * a), stone, end, .8.dp.toPx())
                }
                if (crack > .6f) drawCircle(Brush.radialGradient(listOf(c.copy(alpha = .6f * a * crack), Color.Transparent), stone, w * .5f), w * .5f, stone)
            }
            // Shards: blown out, then poured into the pool.
            if (burst > 0f && reform < 1f) shards.forEach { f ->
                val out = easeOut(seg(burst, 0f, .6f))
                val fall = easeIn(seg(t, 1700f + f[2] * 300f, 900f))
                val p0 = Offset(stone.x + f[0] * size.width * .9f * out, stone.y + f[1] * size.height * .35f * out)
                val p = Offset(p0.x + (ground.x + f[0] * 30.dp.toPx() - p0.x) * fall, p0.y + (ground.y - p0.y) * fall)
                val sz = 2.5.dp.toPx() * f[3]
                drawRect(Color(0xFF2A2638).copy(alpha = 1 - fall * .7f), Offset(p.x - sz, p.y - sz), Size(sz * 2, sz * 2))
                drawCircle(c.copy(alpha = .5f * (1 - fall)), sz * 2.2f, p)
            }
            if (t in 1350f..1520f) drawRect(Color.White.copy(alpha = .7f * (1 - (t - 1350f) / 170f)))
            // The pool it rises from.
            softOval(listOf(Color.Black.copy(alpha = .95f * seg(t, 1700f, 500f)), c.copy(alpha = .30f * seg(t, 1700f, 500f) * (1 - color)), Color.Transparent),
                ground, size.width * (.20f + .12f * reform), size.height * .045f)
            // Mana streaming in from all sides while it re-forms.
            if (reform > 0f && color < 1f) repeat(28) { i ->
                val rr = Random(i * 41 + s.seed)
                val ang = rr.nextFloat() * 6.28f
                val life = (clock * .0009f * (1f + rr.nextFloat()) + rr.nextFloat()) % 1f
                val r0 = size.minDimension * (.65f - .55f * life)
                val p = Offset(center.x + kotlin.math.cos(ang) * r0, size.height * .5f + sin(ang) * r0 * .8f)
                drawCircle(c.copy(alpha = .8f * life * (1 - color)), (1.5f + 2f * life).dp.toPx(), p)
            }
            if (color > 0f) shockwave(seg(t, 3600f, 900f), c, center = Offset(center.x, size.height * .5f))
        }
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("[ FALLEN WALL ]", style = label, color = c, modifier = Modifier.rise(seg(t, 100f, 300f)))
            Text(if (t < 3600f) "CALLED BACK" else "RETURNED FROM THE FALLEN", style = big(19.sp, c).copy(letterSpacing = 3.sp), color = Ice,
                modifier = Modifier.padding(top = 6.dp).rise(seg(t, 200f, 300f)))
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.BottomCenter) {
                // The name, carved on the stone.
                if (burst < 1f) Text(s.name.uppercase(), style = big(16.sp, c).copy(letterSpacing = 2.sp), color = Ice, maxLines = 2,
                    modifier = Modifier.align(Alignment.Center).padding(bottom = 40.dp).alpha(seg(t, 200f, 400f) * (1 - burst)))
                if (reform > 0f) ReformingShadow(s, reform, color, Modifier.fillMaxSize().padding(bottom = 4.dp))
            }
            Text(s.name.uppercase(), style = big(20.sp, c).copy(letterSpacing = 2.sp), color = Ice, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.rise(seg(t, 3700f, 400f)))
            Text("${ShadowGrade.SOLDIER.label.uppercase()} · ${s.form.label.uppercase()}", style = label.copy(fontSize = 11.sp), color = gradeTint(ShadowGrade.SOLDIER),
                modifier = Modifier.padding(top = 4.dp).rise(seg(t, 3850f, 400f)))
            Text("Its name and story remain. Its power starts again.", style = body.copy(fontSize = 13.sp), color = Muted, modifier = Modifier.padding(top = 6.dp).rise(seg(t, 4000f, 400f)))
            if (mana > 0) Text("−$mana MANA", style = label.copy(fontSize = 12.sp), color = Void, modifier = Modifier.padding(top = 4.dp).rise(seg(t, 4150f, 400f)))
            Spacer(Modifier.height(56.dp))
        }
    }
}

/** The shadow building itself back from its feet up, black, until [color] brings its colour back. */
@Composable
private fun ReformingShadow(s: ShadowSnap, k: Float, color: Float, modifier: Modifier = Modifier) {
    val glow = shadowGlow(s.form)
    val flecks = remember(s.seed) {
        val r = Random(s.seed + 9)
        List(FLECKS_X * FLECKS_Y) { i ->
            val x = (i % FLECKS_X + .5f + (r.nextFloat() - .5f) * .8f) / FLECKS_X
            val y = (i / FLECKS_X + .5f + (r.nextFloat() - .5f) * .8f) / FLECKS_Y
            // Feet first, the middle before the edges.
            val at = ((1 - y) * .66f + kotlin.math.abs(x - .5f) * .2f + r.nextFloat() * .14f).coerceIn(0f, 1f)
            Fleck(x, y, at, 0f, 0f, .4f + r.nextFloat())
        }
    }
    Box(modifier, contentAlignment = Alignment.BottomCenter) { Box(Modifier.fillMaxHeight().aspectRatio(.78f, matchHeightConstraintsFirst = true)) {
        ShadowFigure(
            s.form, ShadowGrade.SOLDIER, s.seed,
            Modifier.fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    val r = size.width / FLECKS_X
                    flecks.forEach { f ->
                        // Not there yet: cut away. Just arriving: a hot edge.
                        val there = ((k * 1.1f - f.at) / .08f).coerceIn(0f, 1f)
                        if (there < 1f) drawCircle(Color.Black, r * (.95f + .35f * f.size.coerceAtMost(1f)) * (1 - there), Offset(f.x * size.width, f.y * size.height), blendMode = BlendMode.DstOut)
                    }
                }
                .drawWithContent {
                    drawContent()
                    val r = size.width / FLECKS_X
                    if (k < 1f) flecks.forEachIndexed { i, f ->
                        if (i % 3 != 0) return@forEachIndexed
                        val edge = 1f - kotlin.math.abs(k * 1.1f - f.at - .04f) / .06f
                        if (edge > 0f && f.x > .2f && f.x < .8f) drawCircle(glow.copy(alpha = .6f * edge), r * .5f, Offset(f.x * size.width, f.y * size.height))
                    }
                },
            rise = 1f, eyes = color, aura = color, animate = k >= 1f, tint = Color.Black, tintAmount = 1f - color,
        )
    } }
}
