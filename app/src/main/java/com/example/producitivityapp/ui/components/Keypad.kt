package com.example.producitivityapp.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.producitivityapp.fx.Haptics
import com.example.producitivityapp.fx.Sfx
import com.example.producitivityapp.fx.SoundFx
import com.example.producitivityapp.ui.theme.Glow
import com.example.producitivityapp.ui.theme.Ice
import com.example.producitivityapp.ui.theme.Muted

/** What the keypad edits: a full h/m/s duration, or a whole number of minutes. */
enum class KeypadMode(val maxDigits: Int) { HMS(6), MINUTES(3) }

/** Pure keypad maths, kept separate so it can be unit-tested. */
object KeypadMath {
    /** Typed digits -> milliseconds. Digits fill from the right like a clock app ("130" = 1m 30s). */
    fun toMillis(digits: String, mode: KeypadMode): Long = when (mode) {
        KeypadMode.MINUTES -> (digits.toLongOrNull() ?: 0L) * 60_000L
        KeypadMode.HMS -> {
            val p = digits.padStart(6, '0')
            (p.substring(0, 2).toLong() * 3600 + p.substring(2, 4).toLong() * 60 + p.substring(4, 6).toLong()) * 1000L
        }
    }

    fun press(digits: String, key: String, mode: KeypadMode): String = when (key) {
        "⌫" -> digits.dropLast(1)
        else -> (digits + key).trimStart('0').take(mode.maxDigits)
    }
}

/**
 * Clock-app style number pad: type digits and they fill the display from the right.
 * Calls [onSet] with the duration in milliseconds.
 */
@Composable
fun KeypadDialog(
    title: String,
    mode: KeypadMode,
    current: Long,
    onDismiss: () -> Unit,
    onSet: (Long) -> Unit,
    accent: Color = Glow,
    minMs: Long = 1_000L,
    maxMs: Long = 24 * 3_600_000L,
) {
    var digits by remember { mutableStateOf("") }
    val value = KeypadMath.toMillis(digits, mode)
    val ok = digits.isNotEmpty() && value in minMs..maxMs

    SystemDialog(
        title = title,
        accent = accent,
        onDismiss = onDismiss,
        confirmText = "Set",
        dismissText = "Cancel",
        confirmEnabled = ok,
        onConfirm = { onSet(value); onDismiss() },
    ) {
        // Display: typed digits glow, untyped places stay dim.
        val big = MaterialTheme.typography.displayLarge.copy(
            fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 40.sp,
            shadow = Shadow(accent, blurRadius = 20f),
        )
        val unit = SpanStyle(fontSize = 16.sp, color = Muted)
        val text = buildAnnotatedString {
            val pad = digits.padStart(mode.maxDigits, '0')
            val firstTyped = mode.maxDigits - digits.length
            fun digit(i: Int) = withStyle(SpanStyle(color = if (i >= firstTyped) Ice else Muted.copy(alpha = .45f))) { append(pad[i]) }
            when (mode) {
                KeypadMode.HMS -> {
                    digit(0); digit(1); withStyle(unit) { append("h ") }
                    digit(2); digit(3); withStyle(unit) { append("m ") }
                    digit(4); digit(5); withStyle(unit) { append("s") }
                }
                KeypadMode.MINUTES -> {
                    digit(0); digit(1); digit(2); withStyle(unit) { append(" min") }
                }
            }
        }
        Text(text, style = big, modifier = Modifier.align(Alignment.CenterHorizontally))
        Text(
            "Current: ${describe(current, mode)}" + if (digits.isNotEmpty() && !ok) "  ·  out of range" else "",
            style = MaterialTheme.typography.labelSmall, color = Muted,
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp),
        )
        Spacer(Modifier.height(14.dp))
        listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("00", "0", "⌫")).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { key ->
                    val enabled = key == "⌫" && digits.isNotEmpty() || key != "⌫" && digits.length < mode.maxDigits && !(digits.isEmpty() && key.startsWith("0"))
                    Box(
                        Modifier
                            .weight(1f)
                            .aspectRatio(1.9f)
                            .border(1.dp, if (enabled) accent.copy(alpha = .55f) else Muted.copy(alpha = .2f))
                            .background(if (key == "⌫") accent.copy(alpha = .08f) else Color.Transparent)
                            .clickable(enabled = enabled) {
                                SoundFx.play(Sfx.TYPE, gain = .5f)
                                Haptics.tick()
                                digits = KeypadMath.press(digits, key, mode)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(key, style = MaterialTheme.typography.headlineMedium, color = if (enabled) Ice else Muted.copy(alpha = .4f))
                    }
                }
            }
        }
    }
}

private fun describe(ms: Long, mode: KeypadMode): String = when (mode) {
    KeypadMode.MINUTES -> "${ms / 60_000} min"
    KeypadMode.HMS -> {
        val s = ms / 1000
        if (s >= 3600) "%dh %02dm %02ds".format(s / 3600, (s % 3600) / 60, s % 60) else "%dm %02ds".format(s / 60, s % 60)
    }
}
