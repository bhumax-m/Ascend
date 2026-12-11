package com.example.producitivityapp.fx

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

fun easeOut(x: Float) = 1f - (1f - x.coerceIn(0f, 1f)).pow(3)
fun easeIn(x: Float) = x.coerceIn(0f, 1f).pow(3)

/** 0→1 over [start, start+len] of a timeline value. */
fun seg(t: Float, start: Float, len: Float) = ((t - start) / len).coerceIn(0f, 1f)

/** Shakes its content; call [ShakeState.shake] to trigger. */
class ShakeState {
    internal val amount = Animatable(0f)
    suspend fun shake(strength: Float = 1f, durationMs: Int = 500) {
        amount.snapTo(strength)
        amount.animateTo(0f, tween(durationMs, easing = LinearEasing))
    }
}

fun Modifier.shake(state: ShakeState): Modifier = this.offset {
    val a = state.amount.value
    if (a <= 0.001f) IntOffset.Zero
    else IntOffset(((Random.nextFloat() - .5f) * 40f * a).roundToInt(), ((Random.nextFloat() - .5f) * 40f * a).roundToInt())
}

/**
 * System-window entrance: a thin horizontal line of light expands sideways, then unfolds
 * vertically, flickering as it stabilises.
 */
fun Modifier.materialize(delayMs: Int = 0, enabled: Boolean = true): Modifier = composed {
    if (!enabled) return@composed this
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(delayMs.toLong())
        p.animateTo(1f, tween(520, easing = LinearEasing))
    }
    this.graphicsLayer {
        val v = p.value
        scaleX = easeOut(seg(v, 0f, .45f)).coerceAtLeast(0.02f)
        scaleY = (0.015f + 0.985f * easeOut(seg(v, .4f, .6f)))
        val flicker = if (v in .55f..0.9f && ((v * 40).toInt() % 3 == 0)) .55f else 1f
        alpha = (seg(v, 0f, .15f) * flicker)
        transformOrigin = TransformOrigin.Center
    }
}

/** Rotating wedge rays from the centre. */
fun DrawScope.lightRays(color: Color, rotationDeg: Float, alpha: Float, count: Int = 18, center: Offset = this.center) {
    if (alpha <= 0f) return
    val r = size.maxDimension * 1.2f
    rotate(rotationDeg, center) {
        for (i in 0 until count) {
            val a0 = (i * 2 * PI / count).toFloat()
            val a1 = a0 + (PI / count * .55f).toFloat()
            val path = Path().apply {
                moveTo(center.x, center.y)
                lineTo(center.x + r * cos(a0), center.y + r * sin(a0))
                lineTo(center.x + r * cos(a1), center.y + r * sin(a1))
                close()
            }
            drawPath(
                path,
                Brush.radialGradient(listOf(color.copy(alpha = .55f * alpha), Color.Transparent), center, r * .6f),
            )
        }
    }
}

/** An oval that fades out on every side (a plain oval with a gradient keeps a hard rim). */
fun DrawScope.softOval(colors: List<Color>, center: Offset, rx: Float, ry: Float) {
    if (rx <= 0f || ry <= 0f) return
    drawContext.canvas.save()
    drawContext.transform.scale(1f, ry / rx, center)
    drawCircle(Brush.radialGradient(colors, center, rx), rx, center)
    drawContext.canvas.restore()
}

/** Expanding ring of light. */
fun DrawScope.shockwave(progress: Float, color: Color, maxRadius: Float = size.maxDimension * .75f, center: Offset = this.center) {
    if (progress <= 0f || progress >= 1f) return
    val e = easeOut(progress)
    drawCircle(
        color.copy(alpha = (1f - progress) * .9f),
        radius = maxRadius * e,
        center = center,
        style = Stroke(width = 28.dp.toPx() * (1f - e) + 2f),
    )
}

class Particle(val angle: Float, val speed: Float, val size: Float, val hue: Float)

@Composable
fun rememberParticles(count: Int, seed: Int) = remember(seed) {
    val r = Random(seed)
    List(count) { Particle(r.nextFloat() * 2 * PI.toFloat(), .25f + r.nextFloat() * .9f, 1.5f + r.nextFloat() * 4f, r.nextFloat()) }
}

/** Streaking burst outward from the centre (or inward when [inward]). */
fun DrawScope.particleBurst(particles: List<Particle>, progress: Float, color: Color, inward: Boolean = false, center: Offset = this.center) {
    if (progress <= 0f || progress >= 1f) return
    val reach = size.maxDimension * .65f
    val e = if (inward) 1f - easeIn(progress) else easeOut(progress)
    val fade = if (inward) seg(progress, 0f, .3f) else 1f - progress
    particles.forEach { p ->
        val dx = cos(p.angle); val dy = sin(p.angle)
        val d = reach * p.speed * e
        val tail = reach * .06f * p.speed
        val head = Offset(center.x + dx * d, center.y + dy * d)
        val back = Offset(center.x + dx * (d - tail), center.y + dy * (d - tail))
        val c = if (p.hue > .7f) Color.White else color
        drawLine(c.copy(alpha = fade), back, head, strokeWidth = p.size.dp.toPx() * .6f, cap = StrokeCap.Round)
    }
}

/** Concentric rotating rings with tick marks and rune blocks. */
fun DrawScope.magicCircle(radius: Float, rotationDeg: Float, color: Color, alpha: Float, center: Offset = this.center) {
    if (alpha <= 0f) return
    val c = color.copy(alpha = alpha)
    val thin = Stroke(1.5.dp.toPx())
    drawCircle(c, radius, center, style = Stroke(2.5.dp.toPx()))
    drawCircle(c.copy(alpha = alpha * .6f), radius * .82f, center, style = thin)
    drawCircle(c.copy(alpha = alpha * .5f), radius * .55f, center, style = thin)
    rotate(rotationDeg, center) {
        for (i in 0 until 72) {
            val a = (i * 5f) * (PI / 180f).toFloat()
            val len = if (i % 6 == 0) radius * .08f else radius * .03f
            val o = Offset(center.x + cos(a) * radius, center.y + sin(a) * radius)
            val inner = Offset(center.x + cos(a) * (radius - len), center.y + sin(a) * (radius - len))
            drawLine(c, o, inner, 1.5.dp.toPx())
        }
    }
    rotate(-rotationDeg * 1.6f, center) {
        for (i in 0 until 12) {
            val a = (i * 30f) * (PI / 180f).toFloat()
            val p = Offset(center.x + cos(a) * radius * .685f, center.y + sin(a) * radius * .685f)
            val s = radius * .07f
            rotate(i * 30f + 45f, p) {
                drawRect(c, Offset(p.x - s / 2, p.y - s / 2), Size(s, s), style = thin)
            }
        }
        // inner hexagram
        for (k in 0 until 2) {
            val path = Path()
            for (i in 0..3) {
                val a = ((i * 120f + k * 60f) * PI / 180f).toFloat()
                val p = Offset(center.x + cos(a) * radius * .55f, center.y + sin(a) * radius * .55f)
                if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
            }
            drawPath(path, c.copy(alpha = alpha * .7f), style = thin)
        }
    }
}

/** Vertical beams of energy rising from the bottom edge. */
fun DrawScope.energyPillars(progress: Float, color: Color, seed: Int = 3, count: Int = 9) {
    if (progress <= 0f) return
    val r = Random(seed)
    repeat(count) {
        val x = r.nextFloat() * size.width
        val w = (6 + r.nextFloat() * 30).dp.toPx()
        val delay = r.nextFloat() * .4f
        val p = easeOut(seg(progress, delay, .6f))
        val h = size.height * p
        drawRect(
            Brush.verticalGradient(listOf(Color.Transparent, color.copy(alpha = .45f), Color.White.copy(alpha = .5f)), size.height - h, size.height),
            Offset(x - w / 2, size.height - h),
            Size(w, h),
            blendMode = BlendMode.Plus,
        )
    }
}

/** Motes of light drifting upward, forever. */
@Composable
fun RisingMotes(color: Color, modifier: Modifier = Modifier, count: Int = 40, seed: Int = 11, speed: Int = 9000) {
    val t by rememberInfiniteTransition(label = "motes").animateFloat(
        0f, 1f, infiniteRepeatable(tween(speed, easing = LinearEasing), RepeatMode.Restart), label = "t"
    )
    val motes = remember(seed) {
        val r = Random(seed)
        List(count) { floatArrayOf(r.nextFloat(), r.nextFloat(), .6f + r.nextFloat() * 1.6f, r.nextFloat()) }
    }
    Canvas(modifier.fillMaxSize()) {
        motes.forEach { (x, phase, s, sway) ->
            val y = 1f - ((t * (0.6f + sway * .8f) + phase) % 1f)
            val px = size.width * x + sin((t * 6.28f * 2) + sway * 10) * 12.dp.toPx()
            val a = sin(y * PI.toFloat()).coerceAtLeast(0f)
            drawCircle(color.copy(alpha = .6f * a), s.dp.toPx(), Offset(px, size.height * y))
            drawCircle(color.copy(alpha = .15f * a), s.dp.toPx() * 4, Offset(px, size.height * y))
        }
    }
}

/** Faint moving CRT scanlines. */
@Composable
fun ScanLines(modifier: Modifier = Modifier, color: Color = Color.White, alpha: Float = .035f) {
    val t by rememberInfiniteTransition(label = "scan").animateFloat(
        0f, 1f, infiniteRepeatable(tween(4000, easing = LinearEasing)), label = "s"
    )
    Canvas(modifier.fillMaxSize()) {
        val step = 4.dp.toPx()
        var y = (t * step * 4) % step
        while (y < size.height) {
            drawLine(color.copy(alpha = alpha), Offset(0f, y), Offset(size.width, y))
            y += step
        }
        val bandY = size.height * t
        drawRect(
            Brush.verticalGradient(listOf(Color.Transparent, color.copy(alpha = alpha * 2), Color.Transparent), bandY - 60.dp.toPx(), bandY),
            Offset(0f, bandY - 60.dp.toPx()), Size(size.width, 60.dp.toPx()),
        )
    }
}

/**
 * Text with chromatic-aberration glitching: red/cyan copies jitter around the main text while
 * [intensity] > 0. A soft glow copy sits behind it.
 */
@Composable
fun GlitchText(
    text: String,
    style: TextStyle,
    color: Color,
    intensity: Float,
    modifier: Modifier = Modifier,
    glow: Color = color,
) {
    var jx by remember { mutableFloatStateOf(0f) }
    var jy by remember { mutableFloatStateOf(0f) }
    var slice by remember { mutableStateOf(false) }
    LaunchedEffect(intensity > 0.01f) {
        while (intensity > 0.01f) {
            jx = (Random.nextFloat() - .5f) * 2f
            jy = (Random.nextFloat() - .5f) * 2f
            slice = Random.nextFloat() < .25f
            delay(45)
        }
        jx = 0f; jy = 0f; slice = false
    }
    val k = intensity.coerceIn(0f, 1f)
    Box(modifier) {
        Text(text, style = style, color = glow.copy(alpha = .35f), textAlign = TextAlign.Center,
            modifier = Modifier.graphicsLayer { scaleX = 1.04f; scaleY = 1.08f; alpha = .7f })
        if (k > 0f) {
            Text(text, style = style, color = Color(0xFFFF2D55).copy(alpha = .75f * k), textAlign = TextAlign.Center,
                modifier = Modifier.offset((jx * 10 * k).dp, (jy * 3 * k).dp))
            Text(text, style = style, color = Color(0xFF00E5FF).copy(alpha = .75f * k), textAlign = TextAlign.Center,
                modifier = Modifier.offset((-jx * 10 * k).dp, (-jy * 3 * k).dp))
        }
        Text(text, style = style, color = color, textAlign = TextAlign.Center,
            modifier = Modifier.offset(if (slice) (jx * 14 * k).dp else 0.dp, 0.dp))
    }
}

/** Full-screen radial vignette, used for coloured pulses (red alarm, blue charge-up). */
fun DrawScope.vignette(color: Color, alpha: Float) {
    if (alpha <= 0f) return
    drawRect(
        Brush.radialGradient(
            listOf(Color.Transparent, color.copy(alpha = alpha)),
            center, size.maxDimension * .75f,
        )
    )
}

/** Swirling elliptical gate. [open] 0 = closed line, 1 = fully open. */
fun DrawScope.portal(open: Float, rotationDeg: Float, color: Color, accent: Color, scale: Float = 1f) {
    if (open <= 0f) return
    val w = size.width * .55f * scale
    val h = size.height * .5f * scale * open
    val tl = Offset(center.x - w / 2, center.y - h / 2)
    drawOval(Brush.radialGradient(listOf(Color.White.copy(alpha = .9f), accent, color, Color.Transparent), center, w * .75f), tl, Size(w, h))
    rotate(rotationDeg, center) {
        for (i in 0 until 6) {
            val inset = i * w * .06f
            drawOval(
                Brush.sweepGradient(listOf(Color.Transparent, accent.copy(alpha = .9f), Color.Transparent, color, Color.Transparent), center),
                Offset(tl.x + inset, tl.y + inset * (h / w)),
                Size(w - inset * 2, (h - inset * 2 * (h / w)).coerceAtLeast(1f)),
                style = Stroke(3.dp.toPx()),
            )
        }
    }
    drawOval(accent.copy(alpha = .9f), tl, Size(w, h), style = Stroke(4.dp.toPx()))
}

@Composable
fun FullScreenCanvas(modifier: Modifier = Modifier, onDraw: DrawScope.() -> Unit) =
    Canvas(modifier.fillMaxSize(), onDraw)

/** Animates a 0→[durationMs] linear timeline once; returns the current millis. */
@Composable
fun rememberTimeline(durationMs: Int, key: Any? = Unit): Float {
    val a = remember(key) { Animatable(0f) }
    LaunchedEffect(key) { a.animateTo(durationMs.toFloat(), tween(durationMs, easing = LinearEasing)) }
    return a.value
}

/** Simple count-up for numbers shown in overlays. */
fun countUp(from: Int, to: Int, progress: Float): Int = (from + (to - from) * FastOutSlowInEasing.transform(progress.coerceIn(0f, 1f))).roundToInt()
