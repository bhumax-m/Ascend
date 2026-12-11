package com.example.producitivityapp.fx

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.producitivityapp.data.Species
import com.example.producitivityapp.data.Stage
import com.example.producitivityapp.data.Stat
import com.example.producitivityapp.data.SystemMessage
import com.example.producitivityapp.ui.theme.Gold
import com.example.producitivityapp.ui.theme.Ice
import com.example.producitivityapp.ui.theme.Muted
import com.example.producitivityapp.ui.theme.Success
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private val Soil = Color(0xFF241A13)
private val Withered = Color(0xFF6E6A5C)
private val Night = Color(0xFF040812)

// ==================================================================== the plants

/**
 * A Sanctuary plant standing on [base], [h] tall when grown. Five species, five stages: a glowing
 * seed, a sprout, a budding stem, a bloom, and a grown plant with three flowers and an aura.
 * [droop] 0..1 bends it and drains its colour (a missed day). [t] is a clock in seconds.
 */
internal fun DrawScope.drawPlant(sp: Species, stage: Stage, base: Offset, h: Float, t: Float, droop: Float = 0f, seed: Int = 0) {
    val c0 = Color(sp.argb)
    val c = lerp(c0, Withered, droop * .65f)
    val leafC = lerp(lerp(Color(0xFF2E7D4F), c0, .35f), Withered, droop * .7f)
    // Soil, and a little light in it.
    softOval(listOf(c0.copy(alpha = .22f * (1 - droop * .6f)), Color.Transparent), base, h * .45f, h * .10f)
    drawOval(Soil, Offset(base.x - h * .26f, base.y - h * .045f), Size(h * .52f, h * .09f))
    drawOval(Color(0xFF3A2A1E), Offset(base.x - h * .2f, base.y - h * .04f), Size(h * .4f, h * .035f))
    if (stage == Stage.SEED) {
        val pulse = .75f + .25f * sin(t * 2.2f + seed)
        val p = Offset(base.x, base.y - h * .045f)
        drawCircle(Brush.radialGradient(listOf(c.copy(alpha = .7f * pulse), Color.Transparent), p, h * .10f), h * .10f, p)
        drawOval(lerp(c, Color.White, .3f), Offset(p.x - h * .028f, p.y - h * .02f), Size(h * .056f, h * .04f))
        drawLine(Soil, Offset(p.x - h * .06f, p.y + h * .006f), Offset(p.x - h * .015f, p.y - h * .004f), h * .006f)
        return
    }
    val stemH = h * when (stage) { Stage.SPROUT -> .24f; Stage.BUD -> .48f; Stage.BLOOM -> .68f; else -> .84f }
    val sway = sin(t * 1.3f + seed * .7f) * (4f + 2f * (1 - droop))
    val bend = sway + droop * 32f
    val rad = Math.toRadians(bend.toDouble()).toFloat()
    val top = Offset(base.x + sin(rad) * stemH, base.y - h * .04f - cos(rad) * stemH * (1 - droop * .25f))
    val ctrl = Offset(base.x + sin(rad) * stemH * .15f, base.y - h * .04f - stemH * .55f)
    fun along(f: Float): Offset {
        val a = Offset(base.x, base.y - h * .04f)
        val u = 1 - f
        return Offset(u * u * a.x + 2 * u * f * ctrl.x + f * f * top.x, u * u * a.y + 2 * u * f * ctrl.y + f * f * top.y)
    }
    // Windreed grows blades from the ground instead of a single stem.
    if (sp == Species.WINDREED) {
        val n = when (stage) { Stage.SPROUT -> 3; Stage.BUD -> 5; Stage.BLOOM -> 7; else -> 9 }
        for (i in 0 until n) {
            val off = (i - (n - 1) / 2f) / n
            val len = stemH * (.7f + .3f * (1 - kotlin.math.abs(off) * 1.6f))
            val ang = Math.toRadians((bend + off * 50f + sin(t * 1.8f + i) * 5f).toDouble()).toFloat()
            val start = Offset(base.x + off * h * .12f, base.y - h * .04f)
            val end = Offset(start.x + sin(ang) * len, start.y - cos(ang) * len)
            val mid = Offset((start.x + end.x) / 2 + off * h * .08f, (start.y + end.y) / 2)
            val p = Path().apply { moveTo(start.x - h * .012f, start.y); quadraticTo(mid.x, mid.y, end.x, end.y); quadraticTo(mid.x + h * .012f, mid.y, start.x + h * .012f, start.y); close() }
            drawPath(p, if (i % 2 == 0) leafC else lerp(leafC, c, .35f))
        }
    } else {
        val stem = Path().apply { moveTo(base.x, base.y - h * .04f); quadraticTo(ctrl.x, ctrl.y, top.x, top.y) }
        drawPath(stem, lerp(leafC, Color.Black, .25f), style = Stroke(h * (.018f + .006f * stage.ordinal), cap = StrokeCap.Round))
        val leaves = when (stage) { Stage.SPROUT -> 2; Stage.BUD -> 4; Stage.BLOOM -> 6; else -> 8 }
        for (i in 0 until leaves) {
            val f = .25f + .65f * (i / leaves.coerceAtLeast(1).toFloat()) + if (stage == Stage.SPROUT) .55f else 0f
            val at = along(f.coerceAtMost(.95f))
            val side = if (i % 2 == 0) -1f else 1f
            val len = h * (.13f + .05f * (1 - f)) * (if (stage == Stage.SPROUT) .8f else 1f)
            val ang = side * (55f - 20f * f) + bend * .6f + droop * side * 45f + sin(t * 1.6f + i) * 3f
            leaf(sp, at, ang, len, leafC)
        }
    }
    // The head.
    when (stage) {
        Stage.SPROUT -> {}
        Stage.BUD -> bud(top, h * .07f, c, bend)
        Stage.BLOOM -> flower(sp, top, h * .11f, c, t, seed, droop)
        Stage.GROWN -> {
            drawCircle(Brush.radialGradient(listOf(c.copy(alpha = .30f * (1 - droop)), Color.Transparent), top, h * .5f), h * .5f, top)
            if (sp != Species.WINDREED) listOf(-1f, 1f).forEach { s ->
                val from = along(.62f)
                val to = Offset(from.x + s * h * .16f, from.y - h * .12f)
                drawLine(lerp(leafC, Color.Black, .25f), from, to, h * .014f, StrokeCap.Round)
                flower(sp, to, h * .075f, c, t + s, seed + 3, droop)
            }
            flower(sp, top, h * .13f, c, t, seed, droop)
            // Motes of light drifting up.
            val r = Random(seed + 11)
            repeat(7) {
                val life = (t * .25f + r.nextFloat()) % 1f
                val p = Offset(base.x + (r.nextFloat() - .5f) * h * .6f, base.y - h * (.2f + .9f * life))
                drawCircle(c.copy(alpha = (1 - life) * .8f * (1 - droop)), h * .010f, p)
            }
        }
        else -> {}
    }
}

private fun DrawScope.leaf(sp: Species, at: Offset, angle: Float, len: Float, color: Color) {
    rotate(angle, pivot = at) {
        val tip = Offset(at.x, at.y - len)
        val w = when (sp) { Species.HEARTBLOOM -> len * .55f; Species.EMBER_OAK -> len * .42f; Species.MOON_LILY -> len * .22f; else -> len * .3f }
        if (sp == Species.STAR_FERN) {
            // A frond: a rib with leaflets.
            drawLine(color, at, tip, len * .06f, StrokeCap.Round)
            for (k in 1..5) {
                val p = Offset(at.x, at.y - len * k / 6f)
                val l = len * .28f * (1 - k / 7f)
                drawLine(color, p, Offset(p.x - l, p.y - l * .5f), len * .05f, StrokeCap.Round)
                drawLine(color, p, Offset(p.x + l, p.y - l * .5f), len * .05f, StrokeCap.Round)
            }
            return@rotate
        }
        val p = Path().apply {
            moveTo(at.x, at.y)
            cubicTo(at.x - w, at.y - len * .25f, at.x - w * .8f, at.y - len * .75f, tip.x, tip.y)
            cubicTo(at.x + w * .8f, at.y - len * .75f, at.x + w, at.y - len * .25f, at.x, at.y)
            close()
        }
        drawPath(p, color)
        drawLine(lerp(color, Color.White, .25f).copy(alpha = .5f), at, Offset(tip.x, tip.y + len * .15f), len * .035f)
        if (sp == Species.EMBER_OAK) drawLine(Color(0xFFFFB070).copy(alpha = .6f), at, Offset(tip.x, tip.y + len * .3f), len * .02f)
    }
}

private fun DrawScope.bud(at: Offset, r: Float, c: Color, bend: Float) {
    rotate(bend, pivot = at) {
        val p = Path().apply {
            moveTo(at.x, at.y + r * .3f)
            cubicTo(at.x - r, at.y, at.x - r * .5f, at.y - r * 1.4f, at.x, at.y - r * 1.8f)
            cubicTo(at.x + r * .5f, at.y - r * 1.4f, at.x + r, at.y, at.x, at.y + r * .3f)
            close()
        }
        drawCircle(Brush.radialGradient(listOf(c.copy(alpha = .4f), Color.Transparent), Offset(at.x, at.y - r), r * 2.4f), r * 2.4f, Offset(at.x, at.y - r))
        drawPath(p, c)
        drawLine(lerp(c, Color.White, .4f), Offset(at.x, at.y), Offset(at.x, at.y - r * 1.6f), r * .12f)
    }
}

private fun DrawScope.flower(sp: Species, at: Offset, r: Float, c: Color, t: Float, seed: Int, droop: Float) {
    val open = 1f - droop * .5f
    drawCircle(Brush.radialGradient(listOf(c.copy(alpha = .5f * open), Color.Transparent), at, r * 2.6f), r * 2.6f, at)
    val n = when (sp) { Species.EMBER_OAK -> 5; Species.HEARTBLOOM -> 5; Species.WINDREED -> 3; Species.MOON_LILY -> 6; Species.STAR_FERN -> 5 }
    val spin = sin(t * .6f + seed) * 6f
    for (i in 0 until n) {
        val ang = i * 360f / n + spin
        rotate(ang, pivot = at) {
            val len = r * (if (sp == Species.STAR_FERN) 1.3f else 1f) * open
            val w = when (sp) { Species.HEARTBLOOM -> r * .7f; Species.MOON_LILY -> r * .32f; Species.STAR_FERN -> r * .22f; Species.WINDREED -> r * .25f; else -> r * .45f }
            val tip = Offset(at.x, at.y - len)
            val p = Path().apply {
                moveTo(at.x, at.y)
                cubicTo(at.x - w, at.y - len * .3f, at.x - w * (if (sp == Species.EMBER_OAK) .2f else .8f), at.y - len * .85f, tip.x, tip.y)
                cubicTo(at.x + w * (if (sp == Species.EMBER_OAK) .2f else .8f), at.y - len * .85f, at.x + w, at.y - len * .3f, at.x, at.y)
                close()
            }
            drawPath(p, Brush.verticalGradient(listOf(lerp(c, Color.White, .45f), c), tip.y, at.y))
        }
    }
    drawCircle(lerp(c, Color.White, .7f), r * .22f, at)
}

/** A plant in a box (habit cards, the Sanctuary's plots). */
@Composable
fun PlantIcon(sp: Species, stage: Stage, modifier: Modifier = Modifier, droop: Float = 0f, seed: Int = 0, animate: Boolean = true) {
    val t = if (animate) {
        val v by rememberInfiniteTransition(label = "plant").animateFloat(0f, 600f, infiniteRepeatable(tween(600_000, easing = LinearEasing)), label = "t")
        v
    } else 1f
    Canvas(modifier) { drawPlant(sp, stage, Offset(size.width / 2, size.height * .94f), size.height * .95f, t, droop, seed) }
}

/** The night over the Sanctuary: a deep sky, a moon, slow stars. [t] in seconds. */
internal fun DrawScope.nightSky(t: Float, tint: Color = Color(0xFF7FB2FF), moonAt: Offset? = null) {
    drawRect(Brush.verticalGradient(listOf(Color(0xFF0A1630), Color(0xFF050A18), Night)))
    val moon = moonAt ?: Offset(size.width * .80f, size.height * .12f)
    drawCircle(Brush.radialGradient(listOf(tint.copy(alpha = .28f), Color.Transparent), moon, size.minDimension * .35f), size.minDimension * .35f, moon)
    drawCircle(Color(0xFFE6EEFF), size.minDimension * .055f, moon)
    drawCircle(Color(0xFFC8D4F0), size.minDimension * .045f, Offset(moon.x + size.minDimension * .02f, moon.y - size.minDimension * .01f))
    val r = Random(7)
    repeat(60) {
        val p = Offset(r.nextFloat() * size.width, r.nextFloat() * size.height * .55f)
        val tw = .4f + .6f * ((sin(t * (1f + r.nextFloat() * 2f) + it) + 1) / 2)
        drawCircle(Color.White.copy(alpha = .55f * tw), (.6f + r.nextFloat() * 1.2f).dp.toPx(), p)
    }
    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(0xFF0B1A12).copy(alpha = .9f)), size.height * .62f, size.height), Offset(0f, size.height * .62f))
}

/** Red eyes in the dark: something lurking near a plant. */
internal fun DrawScope.lurkers(at: Offset, spread: Float, t: Float, alpha: Float, seed: Int = 3, count: Int = 3) {
    if (alpha <= 0f) return
    val r = Random(seed)
    repeat(count) {
        // Around and behind it, never on it.
        val side = if (it % 2 == 0) -1f else 1f
        val p = Offset(at.x + side * spread * (.35f + r.nextFloat() * .6f), at.y - spread * (.1f + r.nextFloat() * .5f))
        val blink = if (((t * .5f + r.nextFloat() * 7) % 3f) < .12f) .1f else 1f
        val e = spread * .016f
        listOf(-1f, 1f).forEach { s ->
            val q = Offset(p.x + s * e * 1.6f, p.y)
            drawCircle(Ember.copy(alpha = .35f * alpha * blink), e * 2.6f, q)
            drawCircle(Color(0xFFFF8090).copy(alpha = alpha * blink), e * .8f, q)
        }
    }
}

private val Ember = Color(0xFFFF3B4E)

// ==================================================================== scenes

/** The plants raided last night, one after the other: defended by their guard, or set back. */
@Composable
internal fun SanctuaryRaidScene(m: SystemMessage.SanctuaryRaid, onDone: () -> Unit) {
    var i by remember { mutableIntStateOf(0) }
    val r = m.results.getOrNull(i) ?: run { LaunchedEffect(Unit) { onDone() }; return }
    key(i) {
        val t = rememberTimeline(4200)
        val clock = rememberTimeline(600_000)
        val shake = remember { ShakeState() }
        val res = LocalContext.current.resources
        val foe = remember { EnemySprites.of(res, Stat.AGI) }
        val c = Color(r.species.argb)
        LaunchedEffect(Unit) {
            SoundFx.play(Sfx.BOSS_ROAR, rate = 1.6f, gain = .5f)
            delay(1300)
            if (r.guard != null) { SoundFx.play(Sfx.SLASH); Haptics.impact(); launch { shake.shake(.5f, 260) }; delay(250); SoundFx.play(Sfx.SHIELD_BASH, gain = .7f) }
            else { SoundFx.play(Sfx.BOSS_HIT, gain = .7f); Haptics.heavy(); launch { shake.shake(.8f, 400) } }
            delay(900); SoundFx.play(if (r.guard != null) Sfx.STAT_UP else Sfx.PENALTY, gain = .7f)
        }
        val come = easeOut(seg(t, 200f, 1100f))
        val strike = seg(t, 1300f, 500f)
        val gone = seg(t, 1700f, 700f)
        Overlay(.96f * seg(t, 0f, 300f), t > 2200f, onDismiss = { if (i < m.results.lastIndex) i++ else onDone() }, shake = shake) {
            FullScreenCanvas {
                nightSky(clock / 1000f, c, moonAt = Offset(size.width * .82f, size.height * .24f))
                val ground = Offset(center.x, size.height * .66f)
                groundFog(clock, .7f)
                // The plant, shaken (and stripped) if no one stood guard.
                val hit = if (r.guard == null && strike > 0f) 1 - seg(t, 1500f, 800f) else 0f
                drawPlant(r.species, r.stage, Offset(ground.x - size.width * .12f + sin(t * .08f) * 6f * hit, ground.y), size.height * .26f, clock / 1000f, droop = if (r.guard == null) .6f * strike else 0f)
                // The stray creeping in from the right, then fleeing (defended) or leaving fed.
                val x = size.width * (1.15f - .45f * come + (if (r.guard != null) .6f else .3f) * gone)
                drawEnemy(foe, Offset(x, ground.y + 6.dp.toPx()), size.height * .17f, clock, 1f, shatter = if (r.guard != null) seg(t, 1500f, 900f) else 0f, seed = 5,
                    hurt = if (r.guard != null && t >= 1350f) 1 - seg(t, 1350f, 300f) else 0f)
                if (r.guard != null && strike > 0f && strike < 1f) {
                    val p = Offset(size.width * .66f, ground.y - size.height * .1f)
                    drawLine(Color.White.copy(alpha = 1 - strike), Offset(p.x - 60.dp.toPx(), p.y - 50.dp.toPx() + 100.dp.toPx() * strike), Offset(p.x + 60.dp.toPx(), p.y + 40.dp.toPx() - 100.dp.toPx() * strike), 4.dp.toPx(), StrokeCap.Round)
                }
            }
            r.guard?.let { g ->
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    ShadowFigure(g.form, g.grade, g.seed, Modifier.padding(start = 120.dp, top = 40.dp).size(110.dp, 160.dp).graphicsLayer {
                        translationX = -40.dp.toPx() * (1 - easeOut(seg(t, 900f, 400f)))
                    }, rise = easeOut(seg(t, 800f, 500f)))
                }
            }
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("[ SANCTUARY · NIGHT RAID ]", style = label, color = Ember, modifier = Modifier.rise(seg(t, 100f, 300f)))
                Text(r.habit.uppercase(), style = big(20.sp, c).copy(letterSpacing = 2.sp), color = Ice, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp).rise(seg(t, 250f, 300f)))
                Text("Missed twice in a row. Something came for its ${r.species.label}.", style = body.copy(fontSize = 12.sp), color = Muted, modifier = Modifier.padding(top = 4.dp).rise(seg(t, 400f, 300f)))
                Spacer(Modifier.weight(1f))
                Text(if (r.guard != null) "DEFENDED" else if (r.dropped) "SET BACK" else "RAIDED", style = big(28.sp, if (r.guard != null) Success else Ember).copy(letterSpacing = 4.sp),
                    color = Ice, modifier = Modifier.slam(seg(t, 1900f, 250f), 1.8f))
                Text(
                    when {
                        r.guard != null -> "${r.guard.name} held the line, and grew stronger for it."
                        r.dropped -> "It lost ground: back to ${r.stage.label.lowercase()}. A shadow on guard would have stopped this."
                        else -> "It lost some growth. A shadow on guard would have stopped this."
                    },
                    style = body.copy(fontSize = 13.sp), color = Muted, modifier = Modifier.padding(top = 6.dp).rise(seg(t, 2100f, 400f)),
                )
                if (m.results.size > 1) Text("${i + 1} of ${m.results.size}", style = label.copy(fontSize = 10.sp), color = Muted, modifier = Modifier.padding(top = 6.dp))
                Spacer(Modifier.height(60.dp))
            }
        }
    }
}

/**
 * The first raid: a sprout glows in the dark, eyes gather around it, a stray creeps in. You can't
 * stop it. Then the ground blackens, a shadow rises between them and cuts it down.
 */
@Composable
internal fun FirstRaidScene(m: SystemMessage.FirstRaid, onDone: () -> Unit) {
    val t = rememberTimeline(9000)
    val clock = rememberTimeline(600_000)
    val shake = remember { ShakeState() }
    val res = LocalContext.current.resources
    val foe = remember { EnemySprites.of(res, Stat.AGI) }
    val c = Color(m.species.argb)
    val d = m.defender
    LaunchedEffect(Unit) {
        SoundFx.play(Sfx.HEARTBEAT); Haptics.heartbeat()
        delay(1500); SoundFx.play(Sfx.BOSS_ROAR, rate = 1.5f, gain = .5f)
        delay(1300); SoundFx.play(Sfx.HEARTBEAT, rate = 1.2f); Haptics.heartbeat()
        delay(1100); SoundFx.play(Sfx.REALM_RUMBLE); Haptics.heavy(); launch { shake.shake(.6f, 900) }
        delay(700); SoundFx.play(Sfx.ARISE); SoundFx.play(Sfx.EYES_IGNITE)
        delay(900); SoundFx.play(Sfx.SLASH); SoundFx.play(Sfx.BOSS_SHATTER, gain = .7f); Haptics.heavy(); launch { shake.shake(1f, 500) }
        delay(500); SoundFx.play(Sfx.DUNGEON_CLEAR_HIGH, gain = .6f)
    }
    val eyes = seg(t, 600f, 900f)
    val creep = easeIn(seg(t, 1500f, 2300f))
    val dark = seg(t, 3900f, 700f)
    val rise = easeOut(seg(t, 4600f, 1000f))
    val cut = seg(t, 5500f, 300f)
    val flee = seg(t, 5600f, 900f)
    Overlay(.97f * seg(t, 0f, 400f), t > 6800f, onDone, shake) {
        FullScreenCanvas {
            nightSky(clock / 1000f, c, moonAt = Offset(size.width * .82f, size.height * .24f))
            val ground = Offset(center.x, size.height * .66f)
            groundFog(clock, .8f)
            // The pool the shadow rises from spreads under the sprout.
            softOval(listOf(Color.Black.copy(alpha = .95f * dark), Void.copy(alpha = .4f * dark), Color.Transparent), Offset(center.x + size.width * .12f, ground.y), size.width * .45f * dark, size.height * .05f)
            drawPlant(m.species, m.stage, Offset(ground.x - size.width * .14f, ground.y), size.height * .24f, clock / 1000f, droop = .25f * creep * (1 - rise))
            lurkers(Offset(center.x, ground.y - size.height * .05f), size.width * .5f, clock / 1000f, eyes * (1 - dark), count = 5)
            val x = size.width * (1.2f - .42f * creep + .5f * flee)
            drawEnemy(foe, Offset(x, ground.y + 6.dp.toPx()), size.height * .18f, clock, 1f, shatter = seg(t, 5600f, 1000f), seed = 9, hurt = if (cut > 0f) 1 - cut else 0f, fury = creep)
            if (cut > 0f && cut < 1f) {
                val p = Offset(size.width * .72f, ground.y - size.height * .1f)
                drawLine(Color.White.copy(alpha = 1 - cut), Offset(p.x - 90.dp.toPx(), p.y - 70.dp.toPx() + 140.dp.toPx() * cut), Offset(p.x + 90.dp.toPx(), p.y + 60.dp.toPx() - 140.dp.toPx() * cut), 5.dp.toPx(), StrokeCap.Round)
            }
            if (t in 5500f..5700f) drawRect(Color.White.copy(alpha = .5f * (1 - (t - 5500f) / 200f)))
            shockwave(seg(t, 4600f, 900f), Void, center = Offset(center.x + size.width * .12f, ground.y))
        }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            ShadowFigure(d.form, d.grade, d.seed, Modifier.padding(start = 70.dp, top = 30.dp).size(130.dp, 190.dp), rise = rise, eyes = seg(t, 5100f, 300f))
        }
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("[ SANCTUARY ]", style = label, color = c, modifier = Modifier.rise(seg(t, 100f, 300f)))
            Text(
                when { t < 3900f -> "SOMETHING HUNTS YOUR ${m.species.label.uppercase()}"; t < 5600f -> "ARISE"; else -> "THE SHADOWS ANSWER" },
                style = big(if (t in 3900f..5600f) 34.sp else 19.sp, if (t < 3900f) Ember else Void).copy(letterSpacing = 3.sp), color = Ice, textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 6.dp).rise(seg(t, 250f, 300f)),
            )
            if (t in 2200f..3900f) Text("Your ${m.habit} sprout can't fight. Neither can you, alone.", style = body.copy(fontSize = 13.sp), color = Muted, modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.rise(seg(t, 6100f, 500f))) {
                Text(d.name.uppercase(), style = big(18.sp, Void).copy(letterSpacing = 2.sp), color = Ice, textAlign = TextAlign.Center)
                Text("stands guard over ${m.habit}.", style = body.copy(fontSize = 13.sp), color = Muted)
                Text(
                    if (m.awakened) "Your Shadow Army has awakened. Keep your habits, and your shadows keep your Sanctuary."
                    else "From now on, raids on your Sanctuary meet your shadows.",
                    style = body.copy(fontSize = 12.sp), color = Gold, modifier = Modifier.padding(top = 8.dp),
                )
            }
            Spacer(Modifier.height(60.dp))
        }
    }
}
