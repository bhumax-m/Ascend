package com.example.producitivityapp.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import com.example.producitivityapp.data.Rank
import com.example.producitivityapp.ui.theme.Muted
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * A hunter-rank emblem that evolves as the rank rises: E is a plain square, D a diamond, C a
 * ringed hexagon, B an octagon with rays, A a crowned star, S a burning star inside a turning
 * magic circle. [locked] draws a silhouette for ranks not reached yet.
 */
@Composable
fun RankEmblem(rank: Rank, size: Dp, modifier: Modifier = Modifier, locked: Boolean = false, animate: Boolean = true) {
    val tier = rank.ordinal
    val c = if (locked) Muted.copy(alpha = .35f) else rankColor(rank).let { if (rank == Rank.E) Color(0xFFB8C4D9) else it }
    val inf = rememberInfiniteTransition(label = "emblem")
    val spin by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(16_000, easing = LinearEasing)), label = "spin")
    val pulse by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Reverse), label = "pulse")
    val rot = if (animate && !locked) spin else 0f
    val p = if (animate && !locked) pulse else .5f

    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r = this.size.minDimension / 2
            val stroke = r * .07f
            if (!locked && tier >= 1) {
                drawCircle(Brush.radialGradient(listOf(c.copy(alpha = (.12f + .06f * tier) * (.6f + .4f * p)), Color.Transparent), center, r * 1.05f), r * 1.05f)
            }
            // S: a turning dashed magic circle with runes.
            if (tier >= 5) rotate(rot) {
                drawCircle(c.copy(alpha = .7f), r * .96f, style = Stroke(stroke * .5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(r * .12f, r * .06f))))
                for (i in 0 until 12) {
                    val a = (i * PI / 6).toFloat()
                    drawCircle(c, r * .035f, Offset(center.x + cos(a) * r * .96f, center.y + sin(a) * r * .96f))
                }
            }
            // B and up: rays.
            if (tier >= 3) rotate(-rot * .5f) {
                val n = if (tier >= 5) 16 else 8
                for (i in 0 until n) {
                    val a = (i * 2 * PI / n).toFloat()
                    val len = r * (.12f + .06f * p)
                    drawLine(c.copy(alpha = .8f), Offset(center.x + cos(a) * r * .78f, center.y + sin(a) * r * .78f),
                        Offset(center.x + cos(a) * (r * .78f + len), center.y + sin(a) * (r * .78f + len)), stroke * .6f)
                }
            }
            // The frame itself.
            val frame = when (tier) {
                0 -> polygon(4, r * .62f, 45f)
                1 -> polygon(4, r * .7f, 0f)
                2 -> polygon(6, r * .7f, 0f)
                3 -> polygon(8, r * .72f, 22.5f)
                4 -> star(6, r * .76f, r * .58f)
                else -> star(8, r * .8f, r * .6f)
            }
            if (!locked) drawPath(frame, c.copy(alpha = .14f + .04f * tier))
            drawPath(frame, c, style = Stroke(stroke))
            // C and up: an inner ring.
            if (tier >= 2) drawCircle(c.copy(alpha = .7f), r * .44f, style = Stroke(stroke * .5f))
            // A and up: a crown.
            if (tier >= 4) crown(c, r)
        }
        Text(
            if (locked) "?" else rank.name,
            style = TextStyle(
                fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black,
                fontSize = (size.value * .34f).sp, shadow = if (locked) null else Shadow(c, blurRadius = 8f + tier * 4f),
            ),
            color = if (locked) Muted.copy(alpha = .5f) else Color.White.copy(alpha = .95f),
        )
    }
}

private fun DrawScope.polygon(n: Int, r: Float, startDeg: Float) = Path().apply {
    for (i in 0 until n) {
        val a = Math.toRadians((startDeg - 90 + i * 360.0 / n)).toFloat()
        val x = center.x + cos(a) * r
        val y = center.y + sin(a) * r
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

private fun DrawScope.star(points: Int, outer: Float, inner: Float) = Path().apply {
    for (i in 0 until points * 2) {
        val a = (-PI / 2 + i * PI / points).toFloat()
        val rr = if (i % 2 == 0) outer else inner
        val x = center.x + cos(a) * rr
        val y = center.y + sin(a) * rr
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

private fun DrawScope.crown(c: Color, r: Float) {
    val base = center.y - r * .86f
    val w = r * .36f
    val path = Path().apply {
        moveTo(center.x - w, base + r * .16f)
        lineTo(center.x - w, base)
        lineTo(center.x - w * .5f, base + r * .08f)
        lineTo(center.x, base - r * .08f)
        lineTo(center.x + w * .5f, base + r * .08f)
        lineTo(center.x + w, base)
        lineTo(center.x + w, base + r * .16f)
        close()
    }
    drawPath(path, c)
}
