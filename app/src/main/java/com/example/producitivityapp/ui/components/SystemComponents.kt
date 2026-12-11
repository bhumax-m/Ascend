package com.example.producitivityapp.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import com.example.producitivityapp.fx.Haptics
import com.example.producitivityapp.fx.RisingMotes
import com.example.producitivityapp.fx.ScanLines
import com.example.producitivityapp.fx.Sfx
import com.example.producitivityapp.fx.SoundFx
import com.example.producitivityapp.fx.materialize
import com.example.producitivityapp.ui.theme.Abyss
import com.example.producitivityapp.ui.theme.Deep
import com.example.producitivityapp.ui.theme.Glow
import com.example.producitivityapp.ui.theme.GlowSoft
import com.example.producitivityapp.ui.theme.Ice
import com.example.producitivityapp.ui.theme.Muted
import kotlinx.coroutines.delay

private val PanelColor = Color(0xFF0B1730)

/** Glowing rectangular frame with heavier corner brackets — the look of a System window. */
fun Modifier.systemFrame(accent: Color = Glow, glow: Dp = 14.dp): Modifier = this
    .shadow(glow, RectangleShape, ambientColor = accent, spotColor = accent)
    .background(PanelColor)
    .border(1.dp, accent.copy(alpha = 0.65f))
    .drawWithContent {
        drawContent()
        val len = 14.dp.toPx()
        val w = 3.dp.toPx()
        val (r, b) = size.width to size.height
        listOf(
            Offset(0f, 0f) to Offset(len, 0f), Offset(0f, 0f) to Offset(0f, len),
            Offset(r, 0f) to Offset(r - len, 0f), Offset(r, 0f) to Offset(r, len),
            Offset(0f, b) to Offset(len, b), Offset(0f, b) to Offset(0f, b - len),
            Offset(r, b) to Offset(r - len, b), Offset(r, b) to Offset(r, b - len),
        ).forEach { (s, e) -> drawLine(accent, s, e, w) }
    }

@Composable
fun SystemPanel(
    modifier: Modifier = Modifier,
    title: String? = null,
    accent: Color = Glow,
    appearDelayMs: Int = 0,
    animate: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.materialize(appearDelayMs, animate).systemFrame(accent).padding(16.dp)) {
        if (title != null) {
            SectionTitle(title, accent)
            Spacer(Modifier.height(10.dp))
        }
        content()
    }
}

/** A panel's title: a short label on the left with a fading rule after it. The same on every page. */
@Composable
fun SectionTitle(text: String, accent: Color = Glow, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text.uppercase(), style = MaterialTheme.typography.labelLarge, color = accent, maxLines = 1)
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f).height(1.dp).background(Brush.horizontalGradient(listOf(accent.copy(alpha = .45f), Color.Transparent))))
    }
}

/**
 * The one switcher used everywhere a page has parts (Quests | Habits, Calendar | Courses | Exams,
 * Pomodoro | Timer | Stopwatch). [dots] marks parts with something running; [itemModifier] lets the
 * guide point at a part.
 */
@Composable
fun Segmented(
    options: List<String>,
    selected: Int,
    onPick: (Int) -> Unit,
    modifier: Modifier = Modifier,
    dots: Set<Int> = emptySet(),
    itemModifier: (Int) -> Modifier = { Modifier },
) {
    Row(modifier.fillMaxWidth().height(40.dp).border(1.dp, Glow.copy(alpha = .35f)).background(Abyss.copy(alpha = .5f))) {
        options.forEachIndexed { i, o ->
            val on = i == selected
            if (i > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(Glow.copy(alpha = .2f)))
            Box(
                Modifier.weight(1f).fillMaxHeight().background(if (on) Glow.copy(alpha = .18f) else Color.Transparent)
                    .then(itemModifier(i))
                    .clickable { if (!on) SoundFx.play(Sfx.WHOOSH); onPick(i) },
                contentAlignment = Alignment.Center,
            ) {
                Text(o.uppercase() + if (i in dots) " •" else "", style = MaterialTheme.typography.labelLarge, color = if (on) Ice else Muted, maxLines = 1)
            }
        }
    }
}

/** Small boxed caption, e.g. "[ STATUS ]". */
@Composable
fun SystemHeader(text: String, accent: Color = Glow, modifier: Modifier = Modifier) {
    Box(
        modifier
            .border(1.dp, accent.copy(alpha = 0.8f))
            .background(accent.copy(alpha = 0.08f))
            .padding(horizontal = 14.dp, vertical = 6.dp)
    ) {
        Text(text.uppercase(), style = MaterialTheme.typography.titleMedium, color = Ice)
    }
}

@Composable
fun SystemButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accent: Color = Glow,
    playSound: Boolean = true,
) {
    val c = if (enabled) accent else Muted.copy(alpha = 0.4f)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.94f else 1f, tween(90), label = "press")
    Box(
        modifier
            .scale(scale)
            .shadow(if (pressed && enabled) 16.dp else 0.dp, RectangleShape, ambientColor = c, spotColor = c)
            .border(1.dp, c)
            .background(c.copy(alpha = if (!enabled) 0.04f else if (pressed) 0.3f else 0.12f))
            .clickable(interaction, indication = null, enabled = enabled) {
                if (playSound) SoundFx.play(Sfx.CLICK)
                Haptics.tick()
                onClick()
            }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text.uppercase(), style = MaterialTheme.typography.labelLarge, color = if (enabled) Ice else Muted)
    }
}

@Composable
fun XpBar(progress: Float, modifier: Modifier = Modifier, accent: Color = Glow, height: Dp = 8.dp) {
    val animated by animateFloatAsState(progress.coerceIn(0f, 1f), tween(700, easing = FastOutSlowInEasing), label = "xp")
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .background(Abyss)
            .border(1.dp, accent.copy(alpha = 0.4f))
    ) {
        Box(
            Modifier
                .fillMaxWidth(animated)
                .height(height)
                .background(Brush.horizontalGradient(listOf(accent.copy(alpha = 0.5f), accent)))
        )
    }
}

/** Text that types itself out, character by character. */
@Composable
fun TypewriterText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Ice,
    charDelayMs: Long = 28,
    textAlign: TextAlign? = null,
    sound: Boolean = true,
    onDone: () -> Unit = {},
) {
    var shown by remember(text) { mutableStateOf(0) }
    LaunchedEffect(text) {
        while (shown < text.length) {
            delay(charDelayMs)
            shown++
            if (sound && shown % 2 == 0 && !text[shown - 1].isWhitespace()) SoundFx.play(Sfx.TYPE)
        }
        onDone()
    }
    Text(text.take(shown), modifier, color = color, style = MaterialTheme.typography.bodyLarge, textAlign = textAlign)
}

/** Modal System window with a pop-in animation. */
@Composable
fun SystemDialog(
    title: String,
    onDismiss: () -> Unit,
    accent: Color = Glow,
    confirmText: String = "Confirm",
    onConfirm: () -> Unit = onDismiss,
    confirmEnabled: Boolean = true,
    dismissText: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        LaunchedEffect(Unit) { SoundFx.play(Sfx.SYSTEM_OPEN) }
        SystemPanel(
            modifier = Modifier
                .padding(24.dp)
                .widthIn(max = 420.dp)
                .fillMaxWidth(),
            title = title,
            accent = accent,
        ) {
            // Long dialogs scroll; the buttons stay pinned below.
            Column(Modifier.weight(1f, fill = false).verticalScroll(androidx.compose.foundation.rememberScrollState())) { content() }
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
                if (dismissText != null) SystemButton(dismissText, onDismiss, accent = Muted)
                SystemButton(confirmText, onConfirm, enabled = confirmEnabled, accent = accent)
            }
        }
    }
}

/** Dark gradient with a faint, slowly drifting grid behind every screen. */
@Composable
fun SystemBackground(content: @Composable BoxScope.() -> Unit) {
    val drift by rememberInfiniteTransition(label = "bg").animateFloat(
        0f, 1f, infiniteRepeatable(tween(12000), RepeatMode.Restart), label = "drift"
    )
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Abyss, Deep, Abyss)))) {
        Canvas(Modifier.fillMaxSize()) {
            val step = 36.dp.toPx()
            val offset = drift * step
            val line = GlowSoft.copy(alpha = 0.07f)
            var x = 0f
            while (x < size.width) { drawLine(line, Offset(x, 0f), Offset(x, size.height)); x += step }
            var y = -step + offset
            while (y < size.height) { drawLine(line, Offset(0f, y), Offset(size.width, y)); y += step }
        }
        RisingMotes(Glow.copy(alpha = 0.5f), count = 28, speed = 16000)
        ScanLines(alpha = 0.025f)
        content()
    }
}

@Composable
fun LabelValue(label: String, value: String, valueColor: Color = Ice, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = Muted)
        Text(value, style = MaterialTheme.typography.titleMedium, color = valueColor)
    }
}
