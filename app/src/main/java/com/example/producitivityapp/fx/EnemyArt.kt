package com.example.producitivityapp.fx

import android.content.res.Resources
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.example.producitivityapp.R
import com.example.producitivityapp.data.Stat
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

private val Ember = Color(0xFFFF3B4E)

/** One enemy's picture: the body, and its red light as a layer of its own. */
internal class EnemySprite(val body: List<ImageBitmap>, val glow: List<ImageBitmap>, /** Where the light comes from (0..1 of the picture). */ val core: Offset)

/** The enemy pictures (cut out by tools/gen_enemy_sprites.py), one per boss. */
internal object EnemySprites {
    fun of(res: Resources, stat: Stat): EnemySprite {
        val (body, glow, core) = when (stat) {
            Stat.STR -> Triple(R.drawable.enemy_golem_body, R.drawable.enemy_golem_glow, Offset(.50f, .24f))
            Stat.VIT -> Triple(R.drawable.enemy_wraith_body, R.drawable.enemy_wraith_glow, Offset(.52f, .33f))
            Stat.AGI -> Triple(R.drawable.enemy_hound_body, R.drawable.enemy_hound_glow, Offset(.44f, .36f))
            Stat.INT -> Triple(R.drawable.enemy_lich_body, R.drawable.enemy_lich_glow, Offset(.48f, .16f))
            Stat.SEN -> Triple(R.drawable.enemy_watcher_body, R.drawable.enemy_watcher_glow, Offset(.50f, .31f))
        }
        return EnemySprite(ShadowSprites.load(res, body), ShadowSprites.load(res, glow), core)
    }
}

/**
 * An enemy standing on [ground], [h] tall.
 *
 * [rise] 0..1 lifts it out of its rift, [shatter] 0..1 breaks it into shards and embers, [hurt] 0..1
 * flashes it white when struck, [fury] brightens its light (weekly bosses, and the wind-up before a
 * blow). [t] is a running clock in milliseconds.
 */
internal fun DrawScope.drawEnemy(
    s: EnemySprite, ground: Offset, h: Float, t: Float, rise: Float, shatter: Float = 0f, seed: Int = 1, hurt: Float = 0f, fury: Float = 0f,
) {
    if (rise <= 0f) return
    val w = h * 512f / 768f
    val a = (1 - shatter * 1.15f).coerceIn(0f, 1f)
    val wave = sin(t * .0021f)
    val flicker = .5f * sin(t * .017f) + .5f * sin(t * .031f)
    val top = Offset(ground.x - w / 2, ground.y - h * .985f)
    val core = Offset(top.x + s.core.x * w, top.y + s.core.y * h)

    // Red aura, and the pool it stands in.
    val auraA = (.22f + .06f * wave + .22f * fury) * a * rise
    drawCircle(Brush.radialGradient(listOf(Ember.copy(alpha = auraA.coerceIn(0f, 1f)), Color.Transparent), core, h * .72f), h * .72f, core)
    softOval(listOf(Color.Black.copy(alpha = .9f * a), Color(0xFF3A0710).copy(alpha = .55f * a), Color(0x003A0710)), ground, w * .66f, h * .065f)
    val body = ShadowSprites.pick(s.body, h) ?: return
    val glow = ShadowSprites.pick(s.glow, h)

    if (shatter <= 0f) {
        val dst = IntSize(w.toInt().coerceAtLeast(1), h.toInt().coerceAtLeast(1))
        val org = IntOffset(top.x.toInt(), top.y.toInt())
        clipRect(left = -w, top = -h, right = size.width + w, bottom = ground.y + h * .01f) {
            withTransform({
                translate(top = (1 - rise) * h)
                scale(1f, 1f + wave * .007f, pivot = ground)
                rotate(wave * .35f, pivot = ground)
            }) {
                drawImage(body, dstOffset = org, dstSize = dst, filterQuality = FilterQuality.Medium)
                glow?.let {
                    val lit = seg(rise, .6f, .4f)
                    drawImage(it, dstOffset = org, dstSize = dst, alpha = lit, filterQuality = FilterQuality.Medium)
                    drawImage(it, dstOffset = org, dstSize = dst, alpha = (lit * (.32f + .18f * flicker + .6f * fury)).coerceIn(0f, 1f), blendMode = BlendMode.Plus, filterQuality = FilterQuality.Medium)
                }
                if (hurt > 0f) drawImage(body, dstOffset = org, dstSize = dst, alpha = hurt.coerceIn(0f, 1f) * .75f,
                    colorFilter = ColorFilter.tint(Color.White, BlendMode.SrcAtop), filterQuality = FilterQuality.Medium)
            }
        }
        return
    }

    // Shattering: the picture itself breaks into tiles that tumble away, light first.
    val cols = 8
    val rows = 12
    val r = Random(seed)
    val sw = body.width / cols
    val sh = body.height / rows
    val cw = w / cols
    val ch = h / rows
    for (y in 0 until rows) for (x in 0 until cols) {
        val c = Offset(top.x + (x + .5f) * cw, top.y + (y + .5f) * ch)
        val away = c - core
        val late = r.nextFloat() * .22f
        val k = ((shatter - late) / (1 - late)).coerceIn(0f, 1f)
        val e = easeOut(k)
        val push = .5f + r.nextFloat() * 1.1f
        val spin = (r.nextFloat() - .5f) * 260f
        val drift = Offset(away.x * e * push + (r.nextFloat() - .5f) * h * .12f * e, away.y * e * push * .7f - h * .06f * e + h * .55f * k * k)
        val alpha = (1 - k * 1.15f).coerceIn(0f, 1f)
        if (alpha <= 0f) continue
        withTransform({
            translate(drift.x, drift.y)
            rotate(spin * e, c)
            val z = 1f - .45f * e
            scale(z, z, c)
        }) {
            val src = IntOffset(x * sw, y * sh)
            val srcSize = IntSize(sw, sh)
            val dstO = IntOffset((c.x - cw / 2).toInt(), (c.y - ch / 2).toInt())
            val dstS = IntSize(cw.toInt() + 1, ch.toInt() + 1)
            drawImage(body, src, srcSize, dstO, dstS, alpha = alpha, filterQuality = FilterQuality.Low)
            glow?.let { drawImage(it, src, srcSize, dstO, dstS, alpha = alpha, blendMode = BlendMode.Plus, filterQuality = FilterQuality.Low) }
        }
    }
    repeat(70) {
        val from = Offset(top.x + r.nextFloat() * w, top.y + r.nextFloat() * h)
        val ang = r.nextFloat() * 2 * PI.toFloat()
        val d = easeOut(shatter) * h * (.2f + r.nextFloat() * .6f)
        val p = Offset(from.x + kotlin.math.cos(ang) * d, from.y + sin(ang) * d * .7f - d * .35f)
        val rad = h * (.003f + r.nextFloat() * .006f)
        drawCircle(Ember.copy(alpha = (1 - shatter) * .22f), rad * 2.6f, p)
        drawCircle(Color(0xFFFFB0A0).copy(alpha = (1 - shatter) * .95f), rad, p)
    }
}
