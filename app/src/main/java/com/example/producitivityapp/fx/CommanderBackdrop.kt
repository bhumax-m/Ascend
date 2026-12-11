package com.example.producitivityapp.fx

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.example.producitivityapp.data.Army
import com.example.producitivityapp.ui.theme.AppTheme
import com.example.producitivityapp.ui.theme.Themes
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Behind the main pages: the theme's commander standing large and faint in the lower right, with
 * its class's weather around it: embers for a Knight, wards for a Guardian, drifting smoke for an
 * Assassin, turning runes for a Mage, wind for a Scout, crowned light for the Monarch.
 */
@Composable
fun CommanderBackdrop(theme: AppTheme, army: Army, modifier: Modifier = Modifier) {
    if (theme == AppTheme.SYSTEM) return
    val s = Themes.commander(theme, army) ?: return
    val c = Color(theme.glow)
    val t by rememberInfiniteTransition(label = "backdrop").animateFloat(0f, 600f, infiniteRepeatable(tween(600_000, easing = LinearEasing)), label = "t")
    BoxWithConstraints(modifier.fillMaxSize()) {
        val h = maxHeight * .58f
        val w = h * .72f
        // The commander's place on screen: lower right, partly off the edge.
        Canvas(Modifier.fillMaxSize()) { weather(theme, c, t, Offset(size.width - w.toPx() * .38f, size.height - h.toPx() * .52f), h.toPx()) }
        ShadowFigure(s.form, s.grade, s.seed, Modifier.align(Alignment.BottomEnd).offset(x = w * .22f, y = h * .02f).size(w, h).alpha(.22f), aura = 1.4f)
    }
}

private fun DrawScope.weather(theme: AppTheme, c: Color, t: Float, at: Offset, h: Float) {
    drawCircle(Brush.radialGradient(listOf(c.copy(alpha = .10f), Color.Transparent), at, h * .7f), h * .7f, at)
    val r = Random(theme.ordinal * 17 + 3)
    when (theme) {
        AppTheme.KNIGHT -> repeat(26) {
            val x = at.x + (r.nextFloat() - .5f) * h * .9f
            val life = (t * (.05f + r.nextFloat() * .06f) + r.nextFloat()) % 1f
            val p = Offset(x + sin(life * 9f + it) * 14.dp.toPx(), at.y + h * .45f - life * h * 1.2f)
            drawCircle(c.copy(alpha = .35f * (1 - life)), (1.5f + r.nextFloat() * 2f).dp.toPx(), p)
        }
        AppTheme.GUARDIAN -> repeat(3) { i ->
            val k = (t * .12f + i / 3f) % 1f
            val rad = h * (.18f + .42f * k)
            val path = Path()
            for (j in 0..6) {
                val a = (PI / 3 * j - PI / 2).toFloat()
                val p = Offset(at.x + cos(a) * rad, at.y + sin(a) * rad)
                if (j == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
            }
            drawPath(path, c.copy(alpha = .22f * (1 - k)), style = Stroke(2.dp.toPx()))
        }
        AppTheme.ASSASSIN -> repeat(9) {
            val y = at.y - h * .5f + r.nextFloat() * h
            val life = (t * (.03f + r.nextFloat() * .03f) + r.nextFloat()) % 1f
            val p = Offset(size.width * (1.1f - 1.3f * life), y + sin(life * 6f + it) * 20.dp.toPx())
            val rad = h * (.10f + r.nextFloat() * .12f)
            drawCircle(Brush.radialGradient(listOf(c.copy(alpha = .10f * sin(life * PI.toFloat())), Color.Transparent), p, rad), rad, p)
        }
        AppTheme.MAGE -> {
            magicCircle(h * .36f, t * 8f, c, .14f, center = at)
            magicCircle(h * .22f, -t * 14f, c, .10f, center = at)
            repeat(5) { i ->
                val a = t * .35f + i * 1.2566f
                val p = Offset(at.x + cos(a) * h * .42f, at.y + sin(a) * h * .16f)
                drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = .35f), c.copy(alpha = .25f), Color.Transparent), p, 10.dp.toPx()), 10.dp.toPx(), p)
            }
        }
        AppTheme.SCOUT -> repeat(10) {
            val y = size.height * (.25f + r.nextFloat() * .7f)
            val life = (t * (.08f + r.nextFloat() * .08f) + r.nextFloat()) % 1f
            val x0 = size.width * (-.3f + 1.6f * life)
            val len = size.width * (.12f + r.nextFloat() * .15f)
            drawLine(c.copy(alpha = .16f * sin(life * PI.toFloat())), Offset(x0, y), Offset(x0 + len, y - len * .08f), 1.5.dp.toPx(), StrokeCap.Round)
        }
        AppTheme.MONARCH -> {
            lightRays(c, t * .4f, .10f, count = 10, center = Offset(at.x, at.y - h * .3f))
            repeat(20) {
                val life = (t * (.04f + r.nextFloat() * .04f) + r.nextFloat()) % 1f
                val p = Offset(at.x + (r.nextFloat() - .5f) * h, at.y + h * .4f - life * h)
                drawCircle(c.copy(alpha = .3f * (1 - life)), 1.8.dp.toPx(), p)
            }
        }
        AppTheme.SYSTEM -> {}
    }
}
