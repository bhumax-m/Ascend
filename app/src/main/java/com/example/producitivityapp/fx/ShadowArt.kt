package com.example.producitivityapp.fx

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.example.producitivityapp.R
import com.example.producitivityapp.data.ShadowForm
import com.example.producitivityapp.data.ShadowGrade
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/** Glow by grade, used for auras and names: cold blue for Soldiers up to violet-white for the Marshal. */
fun shadowEyes(g: ShadowGrade): Color = when (g) {
    ShadowGrade.SOLDIER -> Color(0xFF7C8CFF)
    ShadowGrade.ELITE -> Color(0xFF8F7BFF)
    ShadowGrade.KNIGHT -> Color(0xFFA67BFF)
    ShadowGrade.COMMANDER -> Color(0xFFC38BFF)
    ShadowGrade.MARSHAL -> Color(0xFFE9D2FF)
}

/** The colour of a class's flames, eyes and runes. */
fun shadowGlow(f: ShadowForm): Color = when (f) {
    ShadowForm.KNIGHT -> Color(0xFF9C72FF)
    ShadowForm.GUARDIAN -> Color(0xFF5BEA6E)
    ShadowForm.ASSASSIN -> Color(0xFFB66CFF)
    ShadowForm.MAGE -> Color(0xFF4FA3FF)
    ShadowForm.SCOUT -> Color(0xFF3FE0D0)
}

private val SMOKE = Color(0xFF0B0717)
private val HURT = Color(0xFFFF5A6A)
private const val ART_W = 512f
private const val ART_H = 768f

/**
 * The soldier pictures (cut out by tools/gen_shadow_sprites.py): a body and a white glow layer per
 * rank. Each is kept at three sizes so small soldiers stay crisp. Loaded once, shared by every figure.
 */
internal object ShadowSprites {
    /** [painted]: a class picture with its own eyes and orb, so nothing is drawn over it. */
    class Art(val body: List<ImageBitmap>, val glow: List<ImageBitmap>, val painted: Boolean = false)

    private val cache = HashMap<Int, List<ImageBitmap>>()

    internal fun load(res: Resources, id: Int): List<ImageBitmap> = cache.getOrPut(id) {
        val full = BitmapFactory.decodeResource(res, id, BitmapFactory.Options().apply { inScaled = false }) ?: return@getOrPut emptyList()
        listOf(full, scaled(full, 2), scaled(full, 4)).map { it.asImageBitmap() }
    }

    private fun scaled(b: Bitmap, by: Int): Bitmap {
        // Halving step by step keeps thin outlines smooth.
        var out = b
        var k = 1
        while (k < by) { k *= 2; out = Bitmap.createScaledBitmap(out, (b.width / k).coerceAtLeast(1), (b.height / k).coerceAtLeast(1), true) }
        return out
    }

    /** Guardians, Assassins, Mages and Scouts have their own pictures at three tiers; Knights keep theirs. */
    fun of(res: Resources, form: ShadowForm, grade: ShadowGrade): Art {
        if (form == ShadowForm.KNIGHT) return of(res, grade)
        val tier = when (grade) { ShadowGrade.SOLDIER, ShadowGrade.ELITE -> 0; ShadowGrade.KNIGHT, ShadowGrade.COMMANDER -> 1; ShadowGrade.MARSHAL -> 2 }
        val ids = when (form) {
            ShadowForm.GUARDIAN -> listOf(R.drawable.shadow_guardian_general_body to R.drawable.shadow_guardian_general_glow,
                R.drawable.shadow_guardian_high_body to R.drawable.shadow_guardian_high_glow, R.drawable.shadow_guardian_marshal_body to R.drawable.shadow_guardian_marshal_glow)
            ShadowForm.ASSASSIN -> listOf(R.drawable.shadow_assassin_general_body to R.drawable.shadow_assassin_general_glow,
                R.drawable.shadow_assassin_high_body to R.drawable.shadow_assassin_high_glow, R.drawable.shadow_assassin_marshal_body to R.drawable.shadow_assassin_marshal_glow)
            ShadowForm.MAGE -> listOf(R.drawable.shadow_mage_general_body to R.drawable.shadow_mage_general_glow,
                R.drawable.shadow_mage_high_body to R.drawable.shadow_mage_high_glow, R.drawable.shadow_mage_marshal_body to R.drawable.shadow_mage_marshal_glow)
            // No Marshal Scout picture yet: the high one stands in (it is drawn bigger and brighter).
            else -> listOf(R.drawable.shadow_scout_general_body to R.drawable.shadow_scout_general_glow,
                R.drawable.shadow_scout_high_body to R.drawable.shadow_scout_high_glow, R.drawable.shadow_scout_high_body to R.drawable.shadow_scout_high_glow)
        }
        val (b, g) = ids[tier]
        return Art(load(res, b), load(res, g), painted = true)
    }

    fun of(res: Resources, grade: ShadowGrade): Art = when (grade) {
        ShadowGrade.SOLDIER -> Art(load(res, R.drawable.shadow_soldier_body), emptyList())
        ShadowGrade.ELITE, ShadowGrade.KNIGHT -> Art(load(res, R.drawable.shadow_knight_body), load(res, R.drawable.shadow_knight_glow))
        ShadowGrade.COMMANDER -> Art(load(res, R.drawable.shadow_commander_body), load(res, R.drawable.shadow_commander_glow))
        ShadowGrade.MARSHAL -> Art(load(res, R.drawable.shadow_marshal_body), load(res, R.drawable.shadow_marshal_glow))
    }

    /** The smallest copy that is still at least as big as it will be drawn. */
    fun pick(sizes: List<ImageBitmap>, height: Float): ImageBitmap? = sizes.lastOrNull { it.height >= height } ?: sizes.firstOrNull()
}

/** What makes one soldier of a class and rank different from the next, fixed by its seed. */
internal class Look(seed: Int, form: ShadowForm, grade: ShadowGrade) {
    private val r = Random(seed)
    val mirrored = r.nextBoolean()
    val height = .95f + r.nextFloat() * .07f
    /** Guardians are broad, Assassins and Scouts lean. */
    val width = when (form) {
        ShadowForm.GUARDIAN -> 1.10f; ShadowForm.ASSASSIN -> .91f; ShadowForm.SCOUT -> .94f; ShadowForm.MAGE -> .97f; ShadowForm.KNIGHT -> 1.02f
    } * (.98f + r.nextFloat() * .04f)
    val shade = .9f + r.nextFloat() * .2f
    val lean = (r.nextFloat() - .5f) * 1.6f
    val phase = r.nextFloat()
    /** How much of the flame burns: none for Soldiers, embers for Elites, all of it from Knight up. */
    val flame = when (grade) { ShadowGrade.SOLDIER -> 0f; ShadowGrade.ELITE -> .42f; else -> 1f }
    val wisps = List(9) { floatArrayOf(r.nextFloat(), (r.nextFloat() - .5f) * .55f, .025f + r.nextFloat() * .045f, .6f + r.nextFloat() * .8f) }

    /** Armour tinted slightly toward the class colour, lighter or darker by seed. */
    val armour: ColorMatrix = run {
        val g = shadowGlow(form)
        val k = .22f
        val tone = if (grade == ShadowGrade.SOLDIER) .92f else 1.04f
        fun m(c: Float) = (1f - k + k * 1.7f * c) * shade * tone
        ColorMatrix(floatArrayOf(
            m(g.red), 0f, 0f, 0f, 0f,
            0f, m(g.green), 0f, 0f, 0f,
            0f, 0f, m(g.blue), 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        ))
    }
    val dormant = ColorMatrix().apply { setToSaturation(.15f) }
    val hurt = ColorMatrix(floatArrayOf(
        1.15f, .12f, .05f, 0f, 14f,
        .02f, .62f, .02f, 0f, 0f,
        .02f, .02f, .66f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f,
    ))
}

/**
 * A soldier of the shadow army, drawn from the player's own pictures.
 *
 * Rank picks the picture (plain soldier, horned General, sword-bearing Marshal, crowned Grand
 * Marshal), class picks the flame colour, build and a signature effect, and [seed] varies the rest.
 *
 * [rise] 0..1 lifts it out of a black pool in the ground (the ARISE moment). [eyes] 0..1 lights
 * its eyes and flames. [dim] draws it dormant (no glow); [injured] tints it red. [animate] adds
 * idle sway, breathing, flickering flames and drifting smoke.
 */
@Composable
fun ShadowFigure(
    form: ShadowForm,
    grade: ShadowGrade,
    seed: Int,
    modifier: Modifier = Modifier,
    rise: Float = 1f,
    eyes: Float = 1f,
    dim: Boolean = false,
    injured: Boolean = false,
    animate: Boolean = true,
    aura: Float = 1f,
    /** Floods the body with one colour: black for a silhouette, white for a flash. 0 = none. */
    tint: Color = Color.Black,
    tintAmount: Float = 0f,
) {
    val look = remember(seed, form, grade) { Look(seed, form, grade) }
    val res = LocalContext.current.resources
    val art = remember(form, grade) { ShadowSprites.of(res, form, grade) }
    val t = if (animate) {
        val inf = rememberInfiniteTransition(label = "shadow")
        val v by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(6000, easing = LinearEasing)), label = "t")
        v
    } else .25f
    Canvas(modifier) { drawShadow(look, art, form, grade, t, rise.coerceIn(0f, 1f), eyes.coerceIn(0f, 1f), dim, injured, aura, tint, tintAmount.coerceIn(0f, 1f)) }
}

private fun DrawScope.drawShadow(
    k: Look, art: ShadowSprites.Art, form: ShadowForm, grade: ShadowGrade, t0: Float,
    rise: Float, eyes: Float, dim: Boolean, injured: Boolean, aura: Float, tint: Color = Color.Black, tintAmount: Float = 0f,
) {
    val t = (t0 + k.phase) % 1f
    val wave = sin(t * 2 * PI).toFloat()
    val flicker = sin(t * 2 * PI * 5).toFloat() * .5f + sin(t * 2 * PI * 8).toFloat() * .5f
    val gradeScale = when (grade) { ShadowGrade.COMMANDER -> 1.04f; ShadowGrade.MARSHAL -> 1.08f; else -> 1f }
    // Narrow boxes (a battle line) let the cape spill over a little rather than shrinking the soldier.
    val h = minOf(size.height * .93f, size.width * 1.5f * 1.28f) * k.height * gradeScale
    val w = h * ART_W / ART_H
    val cx = size.width / 2
    val gy = size.height * .955f
    val alpha = if (dim) .55f else 1f
    val glow = if (injured) HURT else shadowGlow(form)
    val lit = if (dim) 0f else eyes
    fun at(x: Float, y: Float) = Offset(cx + (x / ART_W - .5f) * w, gy - h * .985f + y / ART_H * h)

    // Aura behind the body, stronger for higher grades.
    if (!dim && grade >= ShadowGrade.ELITE && rise > .3f) {
        val a = (.07f + .05f * grade.ordinal) * (.8f + .2f * wave) * aura * rise
        val c = Offset(cx, gy - h * .5f)
        drawCircle(Brush.radialGradient(listOf(glow.copy(alpha = a.coerceIn(0f, 1f)), Color.Transparent), c, h * .6f), h * .6f, c)
    }
    // The black pool it stands in (wider while rising).
    val poolW = h * (.36f + .22f * (1 - rise))
    softOval(listOf(Color.Black.copy(alpha = .95f * alpha), SMOKE.copy(alpha = .6f * alpha), SMOKE.copy(alpha = 0f)), Offset(cx, gy), poolW, h * .06f)

    val body = ShadowSprites.pick(art.body, h)
    val fire = ShadowSprites.pick(art.glow, h)
    val dst = IntSize(w.toInt().coerceAtLeast(1), h.toInt().coerceAtLeast(1))
    val org = IntOffset((cx - w / 2).toInt(), (gy - h * .985f).toInt())
    val paint = ColorFilter.colorMatrix(when { injured -> k.hurt; dim -> k.dormant; else -> k.armour })

    clipRect(left = -w, top = -h, right = size.width + w, bottom = gy + h * .012f) {
        withTransform({
            translate(top = (1 - rise) * h * 1.03f)
            rotate(degrees = k.lean + wave * .45f, pivot = Offset(cx, gy))
            scale(k.width * (if (k.mirrored) -1f else 1f), 1f + wave * .006f, pivot = Offset(cx, gy))
        }) {
            // An Assassin moves faster than its own image.
            if (form == ShadowForm.ASSASSIN && !dim && body != null) listOf(-1f, 1f).forEach { s ->
                drawImage(body, dstOffset = org + IntOffset((s * w * (.07f + .03f * wave)).toInt(), 0), dstSize = dst, alpha = .16f * rise * lit,
                    colorFilter = ColorFilter.tint(glow, BlendMode.SrcAtop), filterQuality = FilterQuality.Medium)
            }
            body?.let { drawImage(it, dstOffset = org, dstSize = dst, alpha = alpha, colorFilter = paint, filterQuality = FilterQuality.Medium) }
            if (tintAmount > 0f) body?.let { drawImage(it, dstOffset = org, dstSize = dst, alpha = alpha * tintAmount, colorFilter = ColorFilter.tint(tint, BlendMode.SrcIn), filterQuality = FilterQuality.Medium) }
            // Flames, runes, halo and burning eyes.
            val burn = lit * (if (injured) .35f else 1f) * (if (art.painted) maxOf(k.flame, .75f) else k.flame)
            if (fire != null && burn > 0f) {
                val tint = ColorFilter.tint(glow, BlendMode.Modulate)
                drawImage(fire, dstOffset = org, dstSize = dst, alpha = (burn * (.9f + .1f * flicker)).coerceIn(0f, 1f), colorFilter = tint, filterQuality = FilterQuality.Medium)
                val lift = (h * (.006f + .004f * flicker)).toInt()
                drawImage(fire, dstOffset = org - IntOffset(0, lift), dstSize = IntSize(dst.width, dst.height), alpha = (burn * (.28f + .12f * flicker)).coerceIn(0f, 1f),
                    colorFilter = tint, blendMode = BlendMode.Plus, filterQuality = FilterQuality.Medium)
            }
            // The General's helm is dark inside: its eyes are lit here. Higher ranks have painted ones.
            if (!art.painted && grade <= ShadowGrade.KNIGHT && lit > 0f) {
                val on = lit * (.85f + .15f * wave)
                listOf(at(241f, 113.5f) to at(252f, 118.5f), at(264.5f, 117.5f) to at(277f, 112f)).forEach { (a, b) ->
                    val m = (a + b) / 2f
                    drawCircle(Brush.radialGradient(listOf(glow.copy(alpha = .6f * on), Color.Transparent), m, h * .034f), h * .034f, m)
                    drawLine(glow.copy(alpha = on), a, b, h * .0085f, StrokeCap.Round)
                    drawLine(Color.White.copy(alpha = .9f * on), a, b, h * .004f, StrokeCap.Round)
                }
            }
            // Each class's signature.
            // Painted classes carry their own orb and smoke; only the stand-in Marshal Scout gets the wind.
            val sig = !art.painted || (form == ShadowForm.SCOUT && grade == ShadowGrade.MARSHAL)
            if (sig && !dim && rise > .6f && lit > .05f) signature(form, glow, t, wave, lit * (rise - .6f) / .4f, h, ::at)
        }
    }
    // Smoke curling up around the feet.
    k.wisps.forEach { s ->
        val life = (t * s[3] + s[0]) % 1f
        val pos = Offset(cx + s[1] * (1f + life * .3f) * h, gy - life * .4f * rise.coerceAtLeast(.3f) * h)
        val rad = h * s[2] * (1.3f + life * 1.3f)
        drawCircle(Brush.radialGradient(listOf(SMOKE.copy(alpha = (1 - life) * .6f * alpha), SMOKE.copy(alpha = 0f)), pos, rad), rad, pos)
    }
}

/** A Guardian's ward, a Mage's void orb, a Scout's wind. Knights need none; Assassins leave after-images. */
private fun DrawScope.signature(form: ShadowForm, glow: Color, t: Float, wave: Float, on: Float, h: Float, at: (Float, Float) -> Offset) {
    when (form) {
        ShadowForm.GUARDIAN -> {
            val c = at(256f, 400f)
            val r = h * .40f
            listOf(0f, 1f).forEach { i ->
                val a = (.30f - .12f * i + .06f * wave) * on
                listOf(-46f, 134f).forEach { from ->
                    drawArc(glow.copy(alpha = a), from + i * 8f, 92f - i * 16f, false, topLeft = Offset(c.x - r * (.72f + .06f * i), c.y - r * (1f + .04f * i)),
                        size = Size(r * 2 * (.72f + .06f * i), r * 2 * (1f + .04f * i)), style = Stroke(h * (.008f - .003f * i), cap = StrokeCap.Round))
                }
            }
        }
        ShadowForm.MAGE -> {
            val c = at(430f, 300f + 14f * wave)
            drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = .9f * on), glow.copy(alpha = .75f * on), Color.Transparent), c, h * .058f), h * .058f, c)
            repeat(3) { i ->
                val ang = (t * 2 * PI * 2 + i * 2.094).toFloat()
                drawCircle(glow.copy(alpha = .8f * on), h * .006f, Offset(c.x + kotlin.math.cos(ang) * h * .075f, c.y + sin(ang) * h * .03f))
            }
        }
        ShadowForm.SCOUT -> repeat(3) { i ->
            val life = (t * 2 + i / 3f) % 1f
            val y = 640f - life * 420f
            val c = at(256f, y)
            val rx = h * (.16f + .10f * life)
            drawArc(glow.copy(alpha = .4f * on * sin(life * PI).toFloat()), 20f + life * 260f, 150f, false, topLeft = Offset(c.x - rx, c.y - rx * .22f),
                size = Size(rx * 2, rx * .44f), style = Stroke(h * .006f, cap = StrokeCap.Round))
        }
        ShadowForm.KNIGHT, ShadowForm.ASSASSIN -> {}
    }
}
