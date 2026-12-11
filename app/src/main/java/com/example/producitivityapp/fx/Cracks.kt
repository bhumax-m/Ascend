package com.example.producitivityapp.fx

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** One fracture: a jagged line that is widest where the blow landed. Points are fractions of the area. */
class Crack(val pts: List<Offset>, val width: Float, /** 0..1: when it starts to spread. */ val start: Float)

/** A piece between fractures, knocked out of line: it catches more light ([shade] > 0) or less. */
class Shard(val pts: List<Offset>, val shade: Float)

/** A whole broken surface: fractures, tilted shards, and splinters missing altogether. */
class CrackPattern(val variant: Int, val cracks: List<Crack>, val shards: List<Shard>, val chips: List<List<Offset>>)

/**
 * Fractures for a fallen shadow. A seed always gives the same break, so a small card on the Fallen
 * Wall and its full card are broken in the same way. There are several kinds of break.
 */
object Cracks {
    const val VARIANTS = 6
    /** Everything is laid out on a card 1 wide and [TALL] tall, so angles look right. */
    private const val TALL = 1.6f
    private val cache = object : LinkedHashMap<Int, CrackPattern>(64, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, CrackPattern>?) = size > 120
    }
    private val bodies = object : LinkedHashMap<Int, CrackPattern>(8, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, CrackPattern>?) = size > 12
    }

    /** The break of a card. */
    fun of(seed: Int): CrackPattern = synchronized(cache) { cache.getOrPut(seed) { build(seed) } }

    /** Light breaking through a dying body: from the chest outward, then the legs. */
    fun body(seed: Int): CrackPattern = synchronized(bodies) {
        bodies.getOrPut(seed) {
            val b = Builder(Random(seed * 13 + 5))
            b.impact(Offset(.5f, .48f), 7, .62f, .011f, 2, shards = false)
            b.impact(Offset(.5f, .92f), 5, .5f, .010f, 1, shards = false, start = .3f)
            CrackPattern(-1, b.cracks, emptyList(), emptyList())
        }
    }

    private class Builder(val r: Random) {
        val cracks = ArrayList<Crack>()
        val shards = ArrayList<Shard>()
        val chips = ArrayList<List<Offset>>()

        fun out(p: Offset) = Offset(p.x, p.y / TALL)
        private fun inside(p: Offset) = p.x > -.04f && p.x < 1.04f && p.y > -.04f && p.y < TALL + .04f

        /** A jagged line of straight pieces from [from] heading [angle], with a few splits. Returns its points. */
        fun line(from: Offset, angle: Float, length: Float, width: Float, depth: Int = 1, wander: Float = .34f, start: Float = 0f, split: Float = .26f): List<Offset> {
            val pts = arrayListOf(from)
            var p = from
            var gone = 0f
            var side = if (r.nextBoolean()) 1 else -1
            while (gone < length && inside(p)) {
                val step = .045f + r.nextFloat() * .09f
                // Sharp kinks, mostly left then right, so it reads as glass and not as a root.
                val a = angle + side * wander * (.25f + r.nextFloat() * .75f)
                side = -side
                p = Offset(p.x + cos(a) * step, p.y + sin(a) * step)
                gone += step
                pts += p
                if (depth > 0 && gone < length * .85f && r.nextFloat() < split) {
                    val turn = (.5f + r.nextFloat() * .45f) * side
                    val left = (1 - gone / length).coerceAtLeast(.2f)
                    line(p, a + turn, length * (.2f + .25f * r.nextFloat()) * (.5f + left), width * (.35f + .25f * left), depth - 1, wander, start + (1 - start) * gone / length * .7f, split)
                }
            }
            if (pts.size >= 2) cracks += Crack(pts.map(::out), width, start)
            return pts
        }

        fun shard(shade: Float, vararg p: List<Offset>) { shards += Shard(p.flatMap { it }.map(::out), shade) }
        private fun tilt() = if (r.nextFloat() < .42f) .05f + r.nextFloat() * .07f else -(.14f + r.nextFloat() * .26f)

        fun impact(c: Offset, rays: Int, reach: Float, width: Float, rings: Int, shards: Boolean = true, start: Float = 0f) {
            val base = r.nextFloat() * 6.28f
            val ends = List(rays) { i ->
                val a = base + (i + (r.nextFloat() - .5f) * .55f) * (2 * PI.toFloat() / rays)
                line(c, a, reach * (.5f + r.nextFloat() * .65f), width * (.65f + r.nextFloat() * .5f), depth = 1, wander = .2f, start = start, split = .16f)
            }
            for (i in 0 until rays) {
                val one = ends[i]
                val two = ends[(i + 1) % rays]
                // Shards: an inner splinter, and the bigger piece behind it.
                if (shards && one.size > 2 && two.size > 2) {
                    shard(tilt(), listOf(c, one[1], two[1]))
                    if (r.nextFloat() < .8f) shard(tilt(), listOf(one[1], one[2], two[2], two[1]))
                    if (r.nextFloat() < .16f) chips += listOf(c, one[1], Offset((one[1].x + two[1].x) / 2, (one[1].y + two[1].y) / 2)).map(::out)
                }
                // Broken rings joining the rays.
                for (ring in 1..rings) {
                    val p = one.getOrNull(ring) ?: continue
                    val q = two.getOrNull(ring) ?: continue
                    if (r.nextFloat() < .2f) continue
                    cracks += Crack(listOf(p, Offset((p.x + q.x) / 2 + (r.nextFloat() - .5f) * .025f, (p.y + q.y) / 2 + (r.nextFloat() - .5f) * .025f), q).map(::out), width * .38f, start + .12f * ring)
                }
            }
        }

        fun chip(p: List<Offset>) { chips += p.map(::out) }
    }

    private fun build(seed: Int): CrackPattern {
        val r = Random(seed * 31 + 17)
        // Scrambled first: neighbouring soldiers have neighbouring seeds, and must not all break alike.
        var h = seed * -0x61c88647
        h = h xor (h ushr 15)
        h *= 0x2c1b3c6d
        h = h xor (h ushr 12)
        val variant = (h ushr 1) % VARIANTS
        val b = Builder(r)
        val pi = PI.toFloat()
        val flip = r.nextBoolean()
        fun x(v: Float) = if (flip) 1 - v else v
        fun ang(v: Float) = if (flip) pi - v else v
        /** The piece of card on one side of a crack that runs from edge to edge. */
        fun side(line: List<Offset>, corners: List<Offset>) = b.shard(-.24f, line, corners)
        when (variant) {
            // A blow to the chest.
            0 -> b.impact(Offset(x(.36f + r.nextFloat() * .26f), .5f + r.nextFloat() * .3f), 8 + r.nextInt(3), .75f, .017f, 2)
            // Split from side to side: the lower half has slipped.
            1 -> {
                val from = Offset(x(-.02f), .22f + r.nextFloat() * .25f)
                val main = b.line(from, ang(.72f), 2.2f, .026f, wander = .42f)
                side(main, listOf(Offset(x(1.05f), TALL * 1.05f), Offset(x(-.05f), TALL * 1.05f)))
                b.line(Offset(x(.02f), from.y + .03f), ang(.05f), .55f, .011f)
                main.getOrNull(main.size / 2)?.let { p -> b.impact(p, 5, .3f, .012f, 1) }
            }
            // A corner knocked in.
            2 -> {
                val c = Offset(x(1.0f), 0f)
                b.chip(listOf(c, Offset(x(.84f - r.nextFloat() * .06f), -.01f), Offset(x(.91f), .09f), Offset(x(1.01f), .17f + r.nextFloat() * .06f)))
                val l1 = b.line(Offset(x(.93f), .06f), ang(pi * .62f), 1.3f, .022f, wander = .3f)
                val l2 = b.line(Offset(x(.90f), .05f), ang(pi * .82f), 1.1f, .019f, wander = .3f)
                val l3 = b.line(Offset(x(.95f), .10f), ang(pi * .5f), .9f, .015f, wander = .26f)
                b.shard(-.20f, l1, l2.reversed())
                b.shard(.07f, l1, l3.reversed())
                b.line(Offset(x(.86f), .01f), ang(pi * .96f), .6f, .011f)
            }
            // Struck twice.
            3 -> {
                b.impact(Offset(x(.28f + r.nextFloat() * .08f), .36f + r.nextFloat() * .12f), 6 + r.nextInt(2), .48f, .014f, 1)
                b.impact(Offset(x(.68f + r.nextFloat() * .08f), 1.0f + r.nextFloat() * .16f), 6 + r.nextInt(2), .5f, .015f, 1)
            }
            // Split from the top like lightning: one half hangs back.
            4 -> {
                val top = Offset(x(.4f + r.nextFloat() * .22f), -.01f)
                val main = b.line(top, pi / 2, 1.75f, .025f, wander = .55f)
                side(main, listOf(Offset(x(1.05f), TALL * 1.05f), Offset(x(1.05f), -.05f)))
                main.getOrNull(main.size / 3)?.let { b.line(it, ang(pi * .22f), .7f, .013f, wander = .3f) }
                main.getOrNull(main.size * 2 / 3)?.let { b.line(it, ang(pi * .78f), .6f, .012f, wander = .3f) }
                b.chip(listOf(Offset(top.x - .035f, -.01f), Offset(top.x + .04f, -.01f), Offset(top.x + .005f, .08f)))
            }
            // Crushed from both sides.
            else -> {
                val left = listOf(.30f, .78f, 1.2f).map { y -> b.line(Offset(-.015f, y + r.nextFloat() * .1f), (r.nextFloat() - .5f) * .7f, .42f + r.nextFloat() * .28f, .019f, wander = .36f) }
                val right = listOf(.45f, .95f, 1.35f).map { y -> b.line(Offset(1.015f, y + r.nextFloat() * .08f), pi + (r.nextFloat() - .5f) * .7f, .42f + r.nextFloat() * .28f, .017f, wander = .36f) }
                b.shard(-.22f, left[0].take(4), left[1].take(4).reversed())
                b.shard(.06f, right[0].take(4), right[1].take(4).reversed())
                val l = left[1][0]
                val q = right[1][0]
                b.chip(listOf(Offset(-.015f, l.y - .07f), Offset(.06f, l.y - .01f), Offset(-.015f, l.y + .06f)))
                b.chip(listOf(Offset(1.015f, q.y - .06f), Offset(.945f, q.y + .01f), Offset(1.015f, q.y + .07f)))
            }
        }
        return CrackPattern(variant, b.cracks, b.shards, b.chips)
    }

    /** Outline of a tapering crack, as a filled shape. [upTo] 0..1 draws only its first part. */
    internal fun shape(c: Crack, size: Size, upTo: Float = 1f): Path? {
        val all = c.pts
        if (all.size < 2 || upTo <= 0f) return null
        val total = (all.size - 1) * upTo.coerceAtMost(1f)
        val whole = total.toInt()
        val px = ArrayList<Offset>()
        for (i in 0..whole.coerceAtMost(all.size - 1)) px += Offset(all[i].x * size.width, all[i].y * size.height)
        if (whole < all.size - 1 && total > whole) {
            val p = all[whole]
            val q = all[whole + 1]
            val k = total - whole
            px += Offset((p.x + (q.x - p.x) * k) * size.width, (p.y + (q.y - p.y) * k) * size.height)
        }
        if (px.size < 2) return null
        val left = ArrayList<Offset>()
        val right = ArrayList<Offset>()
        val n = px.size - 1
        for (i in px.indices) {
            val before = px[(i - 1).coerceAtLeast(0)]
            val after = px[(i + 1).coerceAtMost(n)]
            val dir = atan2(after.y - before.y, after.x - before.x)
            val taper = (1f - i / (all.size - 1f)).coerceIn(0f, 1f)
            // Uneven edges, so it looks broken rather than drawn.
            val jag = .7f + .6f * (((i * 37) % 11) / 10f)
            val hw = (c.width * size.width * .5f * taper * jag).let { if (i == n) 0f else it.coerceAtLeast(.35f) }
            val nx = -sin(dir) * hw
            val ny = cos(dir) * hw
            left += Offset(px[i].x + nx, px[i].y + ny)
            right += Offset(px[i].x - nx * .8f, px[i].y - ny * .8f)
        }
        return path(left + right.reversed())
    }

    internal fun area(pts: List<Offset>, size: Size) = path(pts.map { Offset(it.x * size.width, it.y * size.height) })

    private fun path(pts: List<Offset>) = Path().apply {
        pts.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }
        close()
    }
}

/**
 * Breaks whatever is drawn: shards tilted out of line, dark gaps with a lit lower edge, missing
 * splinters, and (if [ember] is given) a last thread of light deep in the widest gaps.
 */
fun Modifier.cracked(seed: Int, ember: Color? = Color(0xFFFF4D6A)): Modifier = drawWithCache {
    val p = Cracks.of(seed)
    val paths = p.cracks.mapNotNull { c -> Cracks.shape(c, size) }
    // A thread of light deep in the wider gaps.
    val threads = if (ember == null) emptyList() else p.cracks.filter { it.width >= .008f }.mapNotNull { c -> Cracks.shape(Crack(c.pts, c.width * .30f, 0f), size, .8f) }
    val shards = p.shards.map { Cracks.area(it.pts, size) to it.shade }
    val chips = p.chips.map { Cracks.area(it, size) }
    val lip = (size.width * .0045f).coerceAtLeast(.7f)
    val gap = Color(0xFF010102)
    onDrawWithContent {
        drawContent()
        clipRect {
            shards.forEach { (s, shade) -> drawPath(s, if (shade > 0) Color.White.copy(alpha = shade) else Color.Black.copy(alpha = -shade)) }
            // The lit edge, a hair below and to the right of each gap.
            translate(lip, lip) {
                chips.forEach { drawPath(it, Color.White.copy(alpha = .34f)) }
                paths.forEach { drawPath(it, Color.White.copy(alpha = .38f)) }
            }
            chips.forEach { drawPath(it, gap) }
            paths.forEach { drawPath(it, gap); drawPath(it, gap, style = Stroke(lip * .6f)) }
            if (ember != null) threads.forEach { drawPath(it, ember.copy(alpha = .75f)) }
        }
    }
}

/**
 * Light breaking through whatever is already drawn (and only there). [progress] 0..1 spreads it.
 * Used on a dying shadow, inside an offscreen layer.
 */
fun DrawScope.crackOver(seed: Int, progress: Float, color: Color) {
    if (progress <= 0f) return
    Cracks.body(seed).cracks.forEach { c ->
        val k = ((progress - c.start * .7f) / (1 - c.start * .7f)).coerceIn(0f, 1f)
        Cracks.shape(c, size, k)?.let {
            drawPath(it, color.copy(alpha = .30f), style = Stroke(size.width * .016f), blendMode = BlendMode.SrcAtop)
            drawPath(it, color, style = Stroke(size.width * .004f), blendMode = BlendMode.SrcAtop)
            drawPath(it, Color.White, blendMode = BlendMode.SrcAtop)
        }
    }
}
