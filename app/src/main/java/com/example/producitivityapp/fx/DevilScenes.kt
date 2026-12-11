package com.example.producitivityapp.fx

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.example.producitivityapp.R
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.producitivityapp.data.Devil
import com.example.producitivityapp.data.ShadowSnap
import com.example.producitivityapp.data.SystemMessage
import com.example.producitivityapp.ui.theme.Gold
import com.example.producitivityapp.ui.theme.Ice
import com.example.producitivityapp.ui.theme.Muted
import com.example.producitivityapp.ui.theme.Success
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

val DevilEmber = Color(0xFFFF6A2B)

/** The devil's picture (tools/gen_portraits.py), loaded once. */
@Composable
internal fun rememberDevilArt(): ImageBitmap? {
    val res = LocalContext.current.resources
    return remember { ShadowSprites.load(res, R.drawable.devil_body).firstOrNull() }
}
private val Coal = Color(0xFF12040A)

// ==================================================================== the devil himself

/**
 * The lender: a horned, cloaked figure against a furnace glow. [foot] is the bottom of the cloak and
 * [h] his height; [rise] 0..1 lifts him out of the dark, [eyes] and [grin] light his face.
 */
internal fun DrawScope.drawDevil(foot: Offset, h: Float, t: Float, rise: Float, eyes: Float, grin: Float, art: ImageBitmap? = null) {
    if (rise <= 0f) return
    val sway = sin(t * .0011f) * h * .006f
    if (art != null) {
        // The player's picture of him: the merchant in his top hat, lit from behind by the furnace.
        softOval(listOf(DevilEmber.copy(alpha = .55f * rise), Color(0xFF8A1B12).copy(alpha = .30f * rise), Color.Transparent), Offset(foot.x, foot.y - h * .62f), h * .62f, h * .58f)
        // The picture is the whole figure, so it stands a little taller than the drawn bust.
        val ih = h * 1.15f
        val w = ih * art.width / art.height
        val top = foot.y + h * .06f - ih + (1 - rise) * ih * .16f
        val o = IntOffset((foot.x + sway - w / 2).toInt(), top.toInt())
        val s = IntSize(w.toInt().coerceAtLeast(1), ih.toInt().coerceAtLeast(1))
        drawImage(art, dstOffset = o, dstSize = s, alpha = rise.coerceIn(0f, 1f), filterQuality = FilterQuality.Medium)
        // When he smiles, the ember light runs over him.
        val heat = (.10f * eyes + .16f * grin) * rise * (.85f + .15f * sin(t * .004f))
        if (heat > 0f) drawImage(art, dstOffset = o, dstSize = s, alpha = heat.coerceIn(0f, 1f),
            colorFilter = ColorFilter.tint(DevilEmber, BlendMode.SrcAtop), blendMode = BlendMode.Plus, filterQuality = FilterQuality.Medium)
        return
    }
    val top = foot.y - h * rise
    fun x(u: Float) = foot.x + sway + u * h
    fun y(v: Float) = top + v * h
    // The furnace behind him.
    softOval(listOf(DevilEmber.copy(alpha = .60f * rise), Color(0xFF8A1B12).copy(alpha = .34f * rise), Color.Transparent), Offset(x(0f), y(.38f)), h * .66f, h * .58f)

    val cloak = Path().apply {
        moveTo(x(-.60f), y(1.02f))
        cubicTo(x(-.60f), y(.78f), x(-.56f), y(.60f), x(-.44f), y(.53f))
        // High, torn collar.
        cubicTo(x(-.36f), y(.49f), x(-.30f), y(.47f), x(-.25f), y(.33f))
        lineTo(x(-.17f), y(.46f)); lineTo(x(-.09f), y(.50f)); lineTo(x(0f), y(.56f))
        lineTo(x(.09f), y(.50f)); lineTo(x(.17f), y(.46f))
        lineTo(x(.25f), y(.33f))
        cubicTo(x(.30f), y(.47f), x(.36f), y(.49f), x(.44f), y(.53f))
        cubicTo(x(.56f), y(.60f), x(.60f), y(.78f), x(.60f), y(1.02f))
        close()
    }
    fun horn(s: Float) = Path().apply {
        moveTo(x(s * .045f), y(.165f))
        cubicTo(x(s * .12f), y(.13f), x(s * .205f), y(.10f), x(s * .20f), y(-.03f))
        cubicTo(x(s * .20f), y(-.065f), x(s * .185f), y(-.09f), x(s * .165f), y(-.115f))
        cubicTo(x(s * .27f), y(-.06f), x(s * .315f), y(.05f), x(s * .245f), y(.145f))
        cubicTo(x(s * .20f), y(.20f), x(s * .15f), y(.215f), x(s * .105f), y(.245f))
        close()
    }
    val head = Path().apply {
        moveTo(x(0f), y(.145f))
        cubicTo(x(.075f), y(.145f), x(.118f), y(.195f), x(.118f), y(.265f))
        lineTo(x(.165f), y(.235f)); lineTo(x(.122f), y(.325f))
        cubicTo(x(.115f), y(.38f), x(.06f), y(.43f), x(0f), y(.49f))
        cubicTo(x(-.06f), y(.43f), x(-.115f), y(.38f), x(-.122f), y(.325f))
        lineTo(x(-.165f), y(.235f)); lineTo(x(-.118f), y(.265f))
        cubicTo(x(-.118f), y(.195f), x(-.075f), y(.145f), x(0f), y(.145f))
        close()
    }
    val rim = Stroke((h * .006f).coerceAtLeast(1.5f), join = StrokeJoin.Round)
    val fade = Brush.verticalGradient(0f to Coal, .55f to Coal, 1f to Color.Transparent, startY = y(.3f), endY = y(1.02f))
    val edge = Brush.verticalGradient(listOf(Color(0xFFFFB36B).copy(alpha = .95f * rise), DevilEmber.copy(alpha = .75f * rise), Color.Transparent), y(-.1f), y(.80f))
    drawPath(cloak, fade)
    drawPath(cloak, edge, style = rim)
    // Folds of the cloak.
    for (i in -3..3) if (i != 0) {
        val u = i * .115f
        drawLine(Brush.verticalGradient(listOf(Color.Transparent, DevilEmber.copy(alpha = .22f * rise), Color.Transparent), y(.56f), y(.98f)),
            Offset(x(u * .72f), y(.56f)), Offset(x(u * 1.25f), y(.98f)), h * .004f)
    }
    listOf(-1f, 1f).forEach { s ->
        val p = horn(s)
        drawPath(p, Brush.verticalGradient(listOf(Color(0xFF3A1512), Coal), y(-.11f), y(.24f)))
        drawPath(p, edge, style = rim)
        // Ridges.
        for (k in 0 until 5) {
            val f = k / 5f
            val cx = s * (.125f + .115f * sin(f * 1.9f)); val cy = .195f - .24f * f
            drawLine(DevilEmber.copy(alpha = .30f * rise), Offset(x(cx - s * .028f), y(cy - .012f)), Offset(x(cx + s * .030f), y(cy + .014f)), h * .004f)
        }
    }
    drawPath(head, Brush.radialGradient(listOf(Color(0xFF2B0D0D), Coal), Offset(x(0f), y(.36f)), h * .22f))
    drawPath(head, edge, style = rim)

    // ---- the face
    if (eyes > 0f) listOf(-1f, 1f).forEach { s ->
        val eye = Path().apply {
            moveTo(x(s * .022f), y(.318f))
            quadraticTo(x(s * .055f), y(.272f), x(s * .098f), y(.268f))
            quadraticTo(x(s * .078f), y(.322f), x(s * .022f), y(.318f))
            close()
        }
        val c = Offset(x(s * .058f), y(.296f))
        drawCircle(Brush.radialGradient(listOf(DevilEmber.copy(alpha = .75f * eyes), Color.Transparent), c, h * .095f), h * .095f, c)
        drawPath(eye, Brush.horizontalGradient(listOf(Color(0xFFFFF1C9), Color(0xFFFFA63D)), minOf(x(s * .022f), x(s * .098f)), maxOf(x(s * .022f), x(s * .098f))), alpha = eyes)
        drawLine(Coal.copy(alpha = eyes), Offset(x(s * .056f), y(.278f)), Offset(x(s * .054f), y(.316f)), h * .008f, StrokeCap.Round)
    }
    if (grin > 0f) {
        val w = .074f * grin
        val mouth = Path().apply {
            moveTo(x(-w), y(.372f))
            quadraticTo(x(0f), y(.425f), x(w), y(.372f))
            // Teeth along the upper edge.
            val n = 8
            for (k in 1 until n) {
                val u = w - 2 * w * k / n
                val sag = .030f * (1 - (u / w) * (u / w))
                lineTo(x(u), y(.372f + sag * (if (k % 2 == 1) 1.15f else .42f)))
            }
            close()
        }
        drawCircle(Brush.radialGradient(listOf(DevilEmber.copy(alpha = .35f * grin), Color.Transparent), Offset(x(0f), y(.39f)), h * .12f), h * .12f, Offset(x(0f), y(.39f)))
        drawPath(mouth, Brush.verticalGradient(listOf(Color(0xFFFFD58A), DevilEmber), y(.37f), y(.41f)), alpha = grin)
    }
}

/** Sparks rising from the floor of the furnace. */
private fun DrawScope.sparks(t: Float, alpha: Float, seed: Int = 9, count: Int = 46) {
    if (alpha <= 0f) return
    val r = Random(seed)
    repeat(count) {
        val px = r.nextFloat(); val ph = r.nextFloat(); val sp = .05f + r.nextFloat() * .10f; val s = .7f + r.nextFloat() * 1.8f
        val k = (ph + t * .001f * sp) % 1f
        val o = Offset(size.width * px + sin(k * 14f + ph * 9f) * 16.dp.toPx(), size.height * (1f - k))
        val a = alpha * sin(k * PI.toFloat())
        drawCircle(DevilEmber.copy(alpha = .25f * a), s.dp.toPx() * 3f, o)
        drawCircle(Color(0xFFFFD9A0).copy(alpha = .9f * a), s.dp.toPx(), o)
    }
}

// ==================================================================== chains

/** A chain of links from [a] to [b], sagging a little. [broken] 0..1 drops it apart. */
internal fun DrawScope.drawChain(a: Offset, b: Offset, link: Float, sag: Float, alpha: Float, broken: Float = 0f) {
    val len = hypot(b.x - a.x, b.y - a.y)
    val n = (len / (link * .78f)).toInt().coerceAtLeast(2)
    fun at(f: Float) = Offset(a.x + (b.x - a.x) * f, a.y + (b.y - a.y) * f + sag * 4 * f * (1 - f))
    repeat(n) { i ->
        val f = (i + .5f) / n
        val p0 = at(i / n.toFloat()); val p1 = at((i + 1f) / n)
        val ang = (atan2(p1.y - p0.y, p1.x - p0.x) * 180 / PI).toFloat()
        val away = (f - .5f) * 2
        val c = at(f) + Offset(away * broken * link * 5, broken * broken * link * (9 + 6 * (i % 3)))
        val al = alpha * (1 - broken)
        rotate(ang + broken * 160 * away, c) {
            val w = link; val hgt = link * if (i % 2 == 0) .56f else .20f
            drawOval(Color.Black.copy(alpha = .8f * al), Offset(c.x - w / 2, c.y - hgt / 2), Size(w, hgt), style = Stroke(link * .26f))
            drawOval(Color(0xFF8C7A78).copy(alpha = al), Offset(c.x - w / 2, c.y - hgt / 2), Size(w, hgt), style = Stroke(link * .15f))
            drawArc(Color(0xFFFFB98A).copy(alpha = .85f * al), 190f, 120f, false, Offset(c.x - w / 2, c.y - hgt / 2), Size(w, hgt), style = Stroke(link * .07f))
        }
    }
}

/** The chains across a captive, drawn over its picture. [k] 0..1 tightens them, [broken] 0..1 bursts them. */
private fun DrawScope.bindings(k: Float, broken: Float) {
    if (k <= 0f) return
    val link = size.minDimension * .085f
    val w = size.width; val h = size.height
    listOf(
        Triple(Offset(.04f, .30f), Offset(.96f, .58f), 0f), Triple(Offset(.96f, .34f), Offset(.04f, .66f), .25f), Triple(Offset(.10f, .80f), Offset(.90f, .74f), .5f),
    ).forEach { (a, b, start) ->
        val e = easeOut(seg(k, start, .5f))
        if (e <= 0f) return@forEach
        val pa = Offset(a.x * w, a.y * h)
        drawChain(pa, Offset(pa.x + (b.x * w - pa.x) * e, pa.y + (b.y * h - pa.y) * e), link, link * .5f, 1f, broken)
    }
}

/** A captive shadow: dim, eyes low, in chains. */
@Composable
internal fun ChainedShadow(s: ShadowSnap, modifier: Modifier = Modifier, k: Float = 1f, broken: Float = 0f, free: Float = 0f) {
    Box(modifier) {
        ShadowFigure(s.form, s.grade, s.seed, Modifier.fillMaxSize(), eyes = .3f + .7f * free, dim = free < .5f && k > .6f, animate = free > 0f || k < 1f, aura = free)
        FullScreenCanvas { bindings(k, broken) }
    }
}

// ==================================================================== the contract

/** The contract: a strip of dark parchment whose signature burns in ([sign] 0..1) and which burns away ([burn] 0..1). */
@Composable
private fun Contract(lines: List<String>, sign: Float, burn: Float, appear: Float, modifier: Modifier = Modifier) {
    Box(
        modifier.graphicsLayer { alpha = appear; scaleY = .6f + .4f * easeOut(appear) }
            .drawWithContent {
                if (burn <= 0f) { drawContent(); return@drawWithContent }
                // A front of fire eats it from the bottom up; what it has passed is gone.
                val fy = size.height * (1 - burn * 1.08f)
                if (fy > 0f) clipRect(bottom = fy) { this@drawWithContent.drawContent() }
                if (burn < 1f) for (i in 0..30) {
                    val o = Offset(size.width * i / 30f, fy + sin(i * 2.3f + burn * 30f) * 5.dp.toPx())
                    val fade = 1 - seg(burn, .85f, .15f)
                    drawCircle(Brush.radialGradient(listOf(DevilEmber.copy(alpha = .8f * fade), Color.Transparent), o, 16.dp.toPx()), 16.dp.toPx(), o)
                    drawCircle(Color(0xFFFFE2A6).copy(alpha = .9f * fade), 2.5.dp.toPx(), o)
                }
            },
    ) {
        FullScreenCanvas {
            drawRect(Brush.verticalGradient(listOf(Color(0xFF2A1712), Color(0xFF1B0D0B))))
            drawRect(DevilEmber.copy(alpha = .55f), style = Stroke(1.dp.toPx()))
            val y = size.height - 18.dp.toPx()
            drawLine(Color(0xFF6B4A3A), Offset(size.width * .22f, y), Offset(size.width * .78f, y), 1.dp.toPx())
            if (sign > 0f) {
                val p = Path().apply {
                    moveTo(size.width * .27f, y - 3.dp.toPx())
                    val step = size.width * .46f / 6
                    for (i in 0 until 6) {
                        val x0 = size.width * .27f + step * i
                        cubicTo(x0 + step * .25f, y - (if (i % 2 == 0) 26 else 13).dp.toPx(), x0 + step * .8f, y - (if (i % 3 == 0) 22 else 9).dp.toPx(), x0 + step, y - (if (i == 5) 10 else 2).dp.toPx())
                    }
                }
                val m = PathMeasure().apply { setPath(p, false) }
                val part = Path()
                m.getSegment(0f, m.length * sign.coerceIn(0f, 1f), part, true)
                drawPath(part, DevilEmber.copy(alpha = .4f), style = Stroke(6.dp.toPx(), cap = StrokeCap.Round))
                drawPath(part, Color(0xFFFFD08A), style = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round))
                if (sign < 1f) m.getPosition(m.length * sign).let { drawCircle(Color.White, 2.5.dp.toPx(), it); drawCircle(DevilEmber.copy(alpha = .5f), 8.dp.toPx(), it) }
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            lines.forEach { Text(it, style = body.copy(fontSize = 12.sp, letterSpacing = .5.sp), color = Color(0xFFE9D3BF), modifier = Modifier.padding(vertical = 1.dp)) }
        }
    }
}

// ==================================================================== scenes

/** A loan is signed: he leans out of the dark, the signature burns in, and the gold falls. */
@Composable
internal fun LoanTakenScene(m: SystemMessage.LoanTaken, onDone: () -> Unit) {
    val art = rememberDevilArt()
    val t = rememberTimeline(7000)
    val clock = rememberTimeline(600_000)
    val shake = remember { ShakeState() }
    val due = LocalDate.ofEpochDay(m.dueDay).format(DateTimeFormatter.ofPattern("EEEE d MMM"))
    LaunchedEffect(Unit) {
        SoundFx.play(Sfx.REALM_RUMBLE, gain = .7f); Haptics.heartbeat()
        delay(1000); SoundFx.play(Sfx.EYES_IGNITE, rate = .7f); Haptics.impact()
        delay(500); SoundFx.play(Sfx.SHADOW_WHISPER, rate = .7f)
        delay(400); SoundFx.play(Sfx.BIND_TAP, rate = .6f)
        delay(900); SoundFx.play(Sfx.SEAL); Haptics.heavy(); launch { shake.shake(.9f, 450) }
        repeat(6) { SoundFx.play(Sfx.COIN, rate = .85f + it * .05f); delay(110) }
    }
    Overlay(.95f * seg(t, 0f, 400f), t > 3200f, onDone, shake) {
        FullScreenCanvas {
            vignette(DevilEmber, .35f * seg(t, 100f, 900f))
            sparks(clock, seg(t, 200f, 900f))
            drawDevil(Offset(center.x, size.height * .66f), size.height * .46f, clock, easeOut(seg(t, 150f, 1300f)), seg(t, 1000f, 350f), easeOut(seg(t, 1450f, 500f)), art = art)
            // The gold, falling from his hands.
            val r = Random(m.amount)
            repeat(26) {
                val k = seg(t, 2800f + r.nextFloat() * 900f, 1000f)
                val px = center.x + (r.nextFloat() - .5f) * size.width * .62f
                if (k > 0f && k < 1f) {
                    val o = Offset(px, size.height * (.50f + .42f * k * k))
                    val flip = kotlin.math.abs(cos(t * .012f + px))
                    drawOval(Color(0xFF8A5A00), Offset(o.x - 5.dp.toPx() * flip, o.y - 4.dp.toPx()), Size(10.dp.toPx() * flip, 10.dp.toPx()))
                    drawOval(Gold, Offset(o.x - 5.dp.toPx() * flip, o.y - 5.dp.toPx()), Size(10.dp.toPx() * flip, 10.dp.toPx()))
                }
            }
        }
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("[ A DEAL IS OFFERED ]", style = label, color = DevilEmber, modifier = Modifier.rise(seg(t, 150f, 400f)))
            Text("THE DEVIL LENDS", style = big(26.sp, DevilEmber).copy(letterSpacing = 3.sp), color = Ice, modifier = Modifier.padding(top = 8.dp).rise(seg(t, 350f, 400f)))
            Spacer(Modifier.weight(1f))
            Contract(
                listOf("${m.amount} gold, lent.", "+${Devil.RATE}% every midnight. Due $due.", "Late: half of all the gold you earn."),
                sign = seg(t, 1900f, 850f), burn = 0f, appear = seg(t, 1500f, 350f), modifier = Modifier.fillMaxWidth().height(116.dp),
            )
            Text("+${countUp(0, m.amount, seg(t, 2900f, 700f))} G", style = big(34.sp, Gold), color = Gold, modifier = Modifier.padding(top = 14.dp).slam(seg(t, 2850f, 220f), 1.8f))
            Spacer(Modifier.height(72.dp))
        }
    }
}

/** Overdue: he takes the strongest shadow in chains. */
@Composable
internal fun LoanLateScene(m: SystemMessage.LoanLate, onDone: () -> Unit) {
    val art = rememberDevilArt()
    val t = rememberTimeline(7000)
    val clock = rememberTimeline(600_000)
    val shake = remember { ShakeState() }
    val s = m.hostage
    LaunchedEffect(Unit) {
        SoundFx.play(Sfx.BOSS_ROAR, rate = .75f, gain = .8f); Haptics.heavy()
        launch { shake.shake(1.2f, 700) }
        delay(1300)
        if (s != null) repeat(3) { i -> SoundFx.play(Sfx.CLASH, rate = .75f + i * .1f, gain = .7f); Haptics.impact(); launch { shake.shake(.4f, 180) }; delay(330) }
        delay(700); SoundFx.play(Sfx.PENALTY)
        if (s != null) { delay(400); SoundFx.play(Sfx.SHADOW_FALL, gain = .7f); Haptics.fade() }
    }
    val bound = seg(t, 1300f, 1000f)
    val drag = easeIn(seg(t, 3000f, 1300f))
    Overlay(.96f * seg(t, 0f, 300f), t > 2600f, onDone, shake) {
        FullScreenCanvas {
            vignette(Color(0xFFD01F1F), .45f * seg(t, 0f, 500f))
            sparks(clock, seg(t, 100f, 600f), seed = 4, count = 60)
            drawDevil(Offset(center.x, size.height * .64f), size.height * .43f * (1f + .04f * drag), clock, easeOut(seg(t, 100f, 800f)), seg(t, 300f, 250f), .55f + .45f * drag, art = art)
        }
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("[ THE DEBT IS OVERDUE ]", style = label, color = DevilEmber, modifier = Modifier.rise(seg(t, 150f, 300f)))
            GlitchText("THE DEVIL COLLECTS", big(25.sp, DevilEmber).copy(letterSpacing = 2.sp), Ice, 1f - seg(t, 300f, 900f), glow = DevilEmber, modifier = Modifier.padding(top = 8.dp).slam(seg(t, 250f, 240f), 1.6f))
            Spacer(Modifier.weight(1f))
            if (s != null) {
                ChainedShadow(
                    s, Modifier.size(190.dp, 250.dp).graphicsLayer {
                        // Hauled up and into the furnace.
                        val z = 1f - .62f * drag
                        scaleX = z; scaleY = z; translationY = -250.dp.toPx() * drag
                        translationX = if (bound > 0f && drag == 0f) sin(t * .05f) * 3.dp.toPx() * bound else 0f
                        alpha = seg(t, 700f, 400f) * (1 - seg(drag, .6f, .4f))
                    }, k = bound,
                )
                Text(s.name.uppercase(), style = big(17.sp, DevilEmber).copy(letterSpacing = 1.sp), color = Ice, maxLines = 2,
                    modifier = Modifier.padding(top = 6.dp).rise(seg(t, 2500f, 400f)))
                Text("IS TAKEN", style = label, color = DevilEmber, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp).rise(seg(t, 2650f, 400f)))
            }
            RewardLine("You owe", "${m.owed} G", DevilEmber, seg(t, 2700f, 300f))
            Text("Half of all gold you earn is now his, until it is paid." + if (s != null) " So is your shadow." else "", style = body.copy(fontSize = 13.sp), color = Muted,
                modifier = Modifier.padding(top = 6.dp).rise(seg(t, 3000f, 400f)))
            Spacer(Modifier.height(76.dp))
        }
    }
}

/** Paid in full: the contract burns, the chains burst and the captive comes home. */
@Composable
internal fun LoanRepaidScene(m: SystemMessage.LoanRepaid, onDone: () -> Unit) {
    val art = rememberDevilArt()
    val t = rememberTimeline(6000)
    val clock = rememberTimeline(600_000)
    val shake = remember { ShakeState() }
    val s = m.hostage
    val parts = rememberParticles(80, 12)
    LaunchedEffect(Unit) {
        SoundFx.play(Sfx.COIN); Haptics.tick()
        delay(700); SoundFx.play(Sfx.SEAL, rate = .8f)
        delay(1000)
        if (s != null) { SoundFx.play(Sfx.BOSS_SHATTER, gain = .7f); Haptics.heavy(); launch { shake.shake(1f, 500) }; delay(600); SoundFx.play(Sfx.EYES_IGNITE) }
        SoundFx.play(Sfx.REWARD)
    }
    val broken = seg(t, 1750f, 900f)
    Overlay(.94f * seg(t, 0f, 300f), t > 2000f, onDone, shake) {
        FullScreenCanvas {
            vignette(DevilEmber, .30f * (1 - seg(t, 900f, 1200f)))
            sparks(clock, 1 - .6f * seg(t, 1200f, 1500f))
            val gone = easeIn(seg(t, 900f, 1300f))
            drawDevil(Offset(center.x, size.height * .66f), size.height * .46f, clock, 1f - gone, (1 - seg(t, 1300f, 500f)), .0f, art = art)
            if (broken > 0f) { shockwave(seg(t, 1750f, 900f), Success); particleBurst(parts, seg(t, 1750f, 1300f), if (s != null) Void else Success) }
        }
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("[ SYSTEM ]", style = label, color = Success, modifier = Modifier.rise(seg(t, 150f, 300f)))
            Text("DEBT SETTLED", style = big(30.sp, Success).copy(letterSpacing = 3.sp), color = Ice, modifier = Modifier.padding(top = 8.dp).slam(seg(t, 1750f, 240f), 1.7f))
            Spacer(Modifier.weight(1f))
            if (s != null) ChainedShadow(s, Modifier.size(210.dp, 280.dp).alpha(seg(t, 900f, 600f)), k = 1f, broken = broken, free = seg(t, 2100f, 600f))
            Contract(listOf("Paid in full."), sign = 1f, burn = seg(t, 600f, 1300f), appear = seg(t, 100f, 300f), modifier = Modifier.fillMaxWidth().height(86.dp))
            RewardLine("Paid back", "${m.paid} G", Gold, seg(t, 2000f, 300f))
            Text(if (s != null) "${s.name} walks out of the fire and returns to your army." else "He tips his head, and sinks back into the dark.", style = body.copy(fontSize = 13.sp), color = Muted,
                modifier = Modifier.padding(top = 8.dp).rise(seg(t, 2300f, 400f)))
            Spacer(Modifier.height(76.dp))
        }
    }
}
