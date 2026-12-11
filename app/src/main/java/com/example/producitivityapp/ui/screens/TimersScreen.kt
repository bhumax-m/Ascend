package com.example.producitivityapp.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.producitivityapp.data.GameLogic
import com.example.producitivityapp.fx.Sfx
import com.example.producitivityapp.fx.SoundFx
import com.example.producitivityapp.fx.magicCircle
import com.example.producitivityapp.timer.CountdownState
import com.example.producitivityapp.timer.PomoPhase
import com.example.producitivityapp.timer.PomodoroState
import com.example.producitivityapp.timer.RaidLink
import com.example.producitivityapp.data.RaidMode
import com.example.producitivityapp.timer.StopwatchState
import com.example.producitivityapp.timer.TimerEngine
import com.example.producitivityapp.ui.components.KeypadDialog
import com.example.producitivityapp.ui.components.KeypadMode
import com.example.producitivityapp.ui.components.SystemButton
import com.example.producitivityapp.ui.components.SystemPanel
import com.example.producitivityapp.ui.theme.Danger
import com.example.producitivityapp.ui.theme.Glow
import com.example.producitivityapp.ui.theme.Gold
import com.example.producitivityapp.ui.theme.Ice
import com.example.producitivityapp.ui.theme.Muted
import com.example.producitivityapp.ui.theme.Success
import com.example.producitivityapp.ui.theme.Violet
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private enum class Mode(val label: String) { POMODORO("Pomodoro"), TIMER("Timer"), STOPWATCH("Stopwatch") }

private val clockStyle = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 46.sp, letterSpacing = 2.sp)

private fun fmt(ms: Long, centis: Boolean = false): String {
    val total = if (centis) ms / 1000 else (ms + 999) / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    val base = if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
    return if (centis) base + ".%02d".format((ms % 1000) / 10) else base
}

@Composable
fun TimersScreen(
    onClearDungeon: () -> Unit,
    requestedMode: RaidMode?,
    onRequestHandled: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ts by TimerEngine.state.collectAsState()
    var mode by rememberSaveable { mutableStateOf(Mode.POMODORO) }
    androidx.compose.runtime.LaunchedEffect(requestedMode) {
        requestedMode?.let {
            mode = Mode.valueOf(it.name)
            onRequestHandled()
        }
    }
    val now by produceState(System.currentTimeMillis()) {
        while (true) { value = System.currentTimeMillis(); delay(40) }
    }

    // Ask for notification permission the first time a clock is started (Android 13+).
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val ensureNotif: () -> Unit = {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    Column(
        modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        com.example.producitivityapp.ui.components.Segmented(
            Mode.entries.map { it.label }, mode.ordinal, { mode = Mode.entries[it] },
            dots = Mode.entries.filter { m ->
                when (m) { Mode.POMODORO -> ts.pomodoro.running; Mode.TIMER -> ts.countdown.running; Mode.STOPWATCH -> ts.stopwatch.running }
            }.map { it.ordinal }.toSet(),
        )

        ts.raid?.let { raid ->
            RaidCard(raid, onClearDungeon, onShow = {
                val target = Mode.valueOf(raid.mode)
                if (target != mode) { SoundFx.play(Sfx.WHOOSH); mode = target }
            })
        }

        when (mode) {
            Mode.POMODORO -> PomodoroPane(ts.pomodoro, now, ensureNotif)
            Mode.TIMER -> CountdownPane(ts.countdown, now, ensureNotif)
            Mode.STOPWATCH -> StopwatchPane(ts.stopwatch, now, ensureNotif)
        }

        TimerMusicPanel()

        Text(
            "Running clocks stay live in your notifications, with pause and reset buttons.",
            style = MaterialTheme.typography.labelSmall,
            color = Muted,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
    }
}

@Composable
private fun PieceRow(name: String, mood: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp)
            .border(1.dp, if (selected) Violet else Violet.copy(alpha = .2f))
            .background(if (selected) Violet.copy(alpha = .12f) else androidx.compose.ui.graphics.Color.Transparent)
            .clickable { SoundFx.play(Sfx.CLICK, gain = .6f); onClick() }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(if (selected) "♪" else "·", color = if (selected) Violet else Muted, modifier = Modifier.width(18.dp))
        Column(Modifier.weight(1f)) {
            Text(name.uppercase(), style = MaterialTheme.typography.labelLarge, color = if (selected) Ice else Muted)
            Text(mood, style = MaterialTheme.typography.labelSmall, color = Muted)
        }
    }
}

/** What plays while a clock runs: nothing, a built-in track, your own file, or Spotify / YouTube. */
@Composable
private fun TimerMusicPanel() {
    val context = LocalContext.current
    val source by com.example.producitivityapp.prefs.UserPrefs.timerSource.collectAsState()
    val track by com.example.producitivityapp.prefs.UserPrefs.timerTrack.collectAsState()
    val file by com.example.producitivityapp.prefs.UserPrefs.timerFile.collectAsState()
    val spotify by com.example.producitivityapp.prefs.UserPrefs.spotifyLink.collectAsState()
    val youtube by com.example.producitivityapp.prefs.UserPrefs.youtubeLink.collectAsState()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            val name = runCatching {
                context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
            }.getOrNull() ?: "Audio file"
            com.example.producitivityapp.prefs.UserPrefs.setTimerFile(uri.toString(), name)
            com.example.producitivityapp.prefs.UserPrefs.setTimerSource(com.example.producitivityapp.prefs.MusicSource.FILE)
            SoundFx.play(Sfx.SELECT)
        }
    }
    SystemPanel(Modifier.fillMaxWidth(), title = "Soundtrack", accent = Violet, animate = false) {
        Text("Plays while a focus session, timer or stopwatch runs, and stops on breaks.", style = MaterialTheme.typography.labelSmall, color = Muted)
        Spacer(Modifier.height(8.dp))
        com.example.producitivityapp.prefs.MusicSource.entries.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { s -> Choice(s.label.uppercase(), s == source, Violet) { com.example.producitivityapp.prefs.UserPrefs.setTimerSource(s) } }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Spacer(Modifier.height(6.dp))
        when (source) {
            com.example.producitivityapp.prefs.MusicSource.BUILT_IN -> {
                PieceRow("Shuffle all", "Every piece in turn, short pauses between", track !in com.example.producitivityapp.fx.PIECES.indices) {
                    com.example.producitivityapp.prefs.UserPrefs.setTimerTrack(-1)
                }
                com.example.producitivityapp.fx.PIECES.forEachIndexed { i, piece ->
                    PieceRow(piece.name, piece.mood, i == track) {
                        com.example.producitivityapp.prefs.UserPrefs.setTimerTrack(i)
                        com.example.producitivityapp.fx.Music.preview(i)
                    }
                }
                Text("Tap a piece to hear it. Each one is composed fresh every time it plays.",
                    style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 4.dp))
            }
            com.example.producitivityapp.prefs.MusicSource.FILE -> {
                Text(file?.second?.let { "♪ $it" } ?: "No file chosen yet.", style = MaterialTheme.typography.labelLarge, color = if (file != null) Ice else Muted)
                Spacer(Modifier.height(6.dp))
                SystemButton(if (file == null) "Choose an audio file" else "Choose a different file", { picker.launch(arrayOf("audio/*")) }, Modifier.fillMaxWidth(), accent = Violet)
                Text("It loops for the whole session.", style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 4.dp))
            }
            com.example.producitivityapp.prefs.MusicSource.SPOTIFY -> {
                SystemTextField(spotify, { com.example.producitivityapp.prefs.UserPrefs.setSpotifyLink(it) }, "Playlist link (optional)")
                Text("When a clock starts, Spotify opens on this playlist (or just opens, if empty). Press play there and come back.",
                    style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 4.dp))
            }
            com.example.producitivityapp.prefs.MusicSource.YOUTUBE -> {
                SystemTextField(youtube, { com.example.producitivityapp.prefs.UserPrefs.setYoutubeLink(it) }, "Video or playlist link (optional)")
                Text("When a clock starts, YouTube opens on this link. During focus, YouTube counts as study use, and Shorts stay blocked.",
                    style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 4.dp))
            }
            com.example.producitivityapp.prefs.MusicSource.OFF -> {}
        }
    }
}

/** The dungeon currently being raided, with the button to clear it. */
@Composable
private fun RaidCard(raid: RaidLink, onClear: () -> Unit, onShow: () -> Unit) {
    val pulse by rememberInfiniteTransition(label = "raid").animateFloat(
        .05f, .16f, infiniteRepeatable(tween(1200, easing = LinearEasing), androidx.compose.animation.core.RepeatMode.Reverse), label = "p"
    )
    Row(
        Modifier
            .fillMaxWidth()
            .border(1.dp, Gold.copy(alpha = .6f))
            .background(Gold.copy(alpha = pulse))
            .clickable(onClick = onShow)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("IN DUNGEON · ${RaidMode.valueOf(raid.mode).label.uppercase()}", style = MaterialTheme.typography.labelSmall, color = Gold)
            Text(raid.title, style = MaterialTheme.typography.bodyLarge, color = Ice)
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SystemButton("Clear", { SoundFx.play(Sfx.SHING); onClear() }, accent = Gold, playSound = false)
            Text("LEAVE", style = MaterialTheme.typography.labelSmall, color = Muted,
                modifier = Modifier.clickable { SoundFx.play(Sfx.PANEL_CLOSE); TimerEngine.unlinkQuest() }.padding(4.dp))
        }
    }
}

// ------------------------------------------------------------------ ring

@Composable
private fun TimerRing(progress: Float, accent: Color, running: Boolean, content: @Composable () -> Unit) {
    val spin by rememberInfiniteTransition(label = "spin").animateFloat(
        0f, 360f, infiniteRepeatable(tween(24000, easing = LinearEasing)), label = "s"
    )
    Box(Modifier.fillMaxWidth(0.86f).aspectRatio(1f), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxWidth().aspectRatio(1f)) {
            val r = size.minDimension / 2 * .82f
            val tl = Offset(center.x - r, center.y - r)
            val arc = Size(r * 2, r * 2)
            magicCircle(size.minDimension / 2 * .98f, if (running) spin else 0f, accent, if (running) .35f else .15f)
            drawCircle(accent.copy(alpha = .12f), r, style = Stroke(10.dp.toPx()))
            val sweep = 360f * progress.coerceIn(0f, 1f)
            // layered strokes fake a bloom
            listOf(26.dp to .08f, 18.dp to .15f, 10.dp to 1f).forEach { (w, a) ->
                drawArc(accent.copy(alpha = a), -90f, sweep, false, tl, arc, style = Stroke(w.toPx(), cap = StrokeCap.Round))
            }
            if (progress > 0f) {
                val ang = ((-90f + sweep) * PI / 180f).toFloat()
                val head = Offset(center.x + cos(ang) * r, center.y + sin(ang) * r)
                drawCircle(Color.White, 6.dp.toPx(), head)
                drawCircle(accent.copy(alpha = .4f), 14.dp.toPx(), head)
            }
        }
        content()
    }
}

@Composable
private fun Clock(text: String, accent: Color, sub: String? = null) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text, style = clockStyle.copy(shadow = Shadow(accent, blurRadius = 28f)), color = Ice)
        if (sub != null) Text(sub, style = MaterialTheme.typography.labelLarge, color = accent)
    }
}

@Composable
private fun Stepper(label: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit, enabled: Boolean = true, onType: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.weight(1f))
        StepBtn("−", enabled, onMinus)
        // Tap the number to type it on the keypad.
        Text(
            value, style = MaterialTheme.typography.titleMedium, color = Ice,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.width(72.dp).padding(horizontal = 4.dp)
                .then(if (onType != null) Modifier.border(1.dp, Glow.copy(alpha = .25f)).clickable { SoundFx.play(Sfx.CLICK); onType() } else Modifier)
                .padding(vertical = 4.dp),
        )
        StepBtn("+", enabled, onPlus)
    }
}

/** Which setting the keypad is editing. */
private enum class KeyTarget(val title: String) {
    FOCUS("Focus length"), SHORT("Short break"), LONG("Long break"), TIMER("Set timer")
}

@Composable
private fun StepBtn(t: String, enabled: Boolean, onClick: () -> Unit) {
    val c = if (enabled) Glow else Muted.copy(alpha = .3f)
    Box(
        Modifier.size(34.dp).border(1.dp, c).clickable(enabled = enabled) { SoundFx.play(Sfx.CLICK); onClick() },
        contentAlignment = Alignment.Center,
    ) { Text(t, color = c, style = MaterialTheme.typography.titleMedium) }
}

// ------------------------------------------------------------------ pomodoro

@Composable
private fun PomodoroPane(p: PomodoroState, now: Long, ensureNotif: () -> Unit) {
    val accent = if (p.phase == PomoPhase.FOCUS) Violet else Success
    val len = p.length(p.phase)
    val rem = p.remaining(now)

    SystemPanel(Modifier.fillMaxWidth(), title = p.phase.label, accent = accent) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            TimerRing(1f - rem / len.toFloat(), accent, p.running) {
                Clock(fmt(rem), accent, if (p.phase == PomoPhase.FOCUS) "ROUND ${p.round}/${p.roundsUntilLong}" else "RECOVER")
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            repeat(p.roundsUntilLong) { i ->
                val filled = i < p.completedFocus % p.roundsUntilLong || (p.completedFocus > 0 && p.completedFocus % p.roundsUntilLong == 0 && p.phase == PomoPhase.LONG_BREAK)
                Box(Modifier.padding(4.dp).size(12.dp).border(1.dp, Violet).background(if (filled) Violet else Color.Transparent))
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SystemButton(
                if (p.running) "Pause" else if (p.atPhaseStart) "Start" else "Resume",
                {
                    if (!p.running) { ensureNotif(); SoundFx.play(Sfx.TIMER_START) }
                    TimerEngine.pomoToggle()
                },
                Modifier.weight(1.4f), accent = accent, playSound = p.running,
            )
            SystemButton("Skip", { SoundFx.play(Sfx.WHOOSH); TimerEngine.pomoSkip() }, Modifier.weight(1f), playSound = false)
            SystemButton("Reset", { SoundFx.play(Sfx.TIMER_RESET); TimerEngine.pomoReset() }, Modifier.weight(1f), accent = Danger, playSound = false)
        }
    }

    var keypad by remember { mutableStateOf<KeyTarget?>(null) }
    SystemPanel(Modifier.fillMaxWidth(), title = "Raid Settings", appearDelayMs = 120) {
        Stepper("Focus", "${p.focusMin}m", { TimerEngine.pomoConfigure(p.focusMin - 5, p.shortMin, p.longMin, p.roundsUntilLong) },
            { TimerEngine.pomoConfigure(p.focusMin + 5, p.shortMin, p.longMin, p.roundsUntilLong) }, onType = { keypad = KeyTarget.FOCUS })
        Stepper("Short break", "${p.shortMin}m", { TimerEngine.pomoConfigure(p.focusMin, p.shortMin - 1, p.longMin, p.roundsUntilLong) },
            { TimerEngine.pomoConfigure(p.focusMin, p.shortMin + 1, p.longMin, p.roundsUntilLong) }, onType = { keypad = KeyTarget.SHORT })
        Stepper("Long break", "${p.longMin}m", { TimerEngine.pomoConfigure(p.focusMin, p.shortMin, p.longMin - 5, p.roundsUntilLong) },
            { TimerEngine.pomoConfigure(p.focusMin, p.shortMin, p.longMin + 5, p.roundsUntilLong) }, onType = { keypad = KeyTarget.LONG })
        Stepper("Rounds", "${p.roundsUntilLong}", { TimerEngine.pomoConfigure(p.focusMin, p.shortMin, p.longMin, p.roundsUntilLong - 1) },
            { TimerEngine.pomoConfigure(p.focusMin, p.shortMin, p.longMin, p.roundsUntilLong + 1) })
        Spacer(Modifier.height(8.dp))
        Text(
            "Tap a number to type it. Every focus session completed: +${GameLogic.FOCUS_XP} EXP, +${GameLogic.FOCUS_GOLD} G. " +
                "Tap ▶ FOCUS on a dungeon to raid it with the timer.",
            style = MaterialTheme.typography.labelSmall, color = Muted,
        )
    }

    keypad?.let { k ->
        val (current, max) = when (k) {
            KeyTarget.FOCUS -> p.focusMin to 180
            KeyTarget.SHORT -> p.shortMin to 60
            else -> p.longMin to 90
        }
        KeypadDialog(
            title = k.title, mode = KeypadMode.MINUTES, current = current * 60_000L, accent = accent,
            minMs = 60_000L, maxMs = max * 60_000L,
            onDismiss = { keypad = null },
            onSet = { ms ->
                val m = (ms / 60_000).toInt()
                SoundFx.play(Sfx.STAT_UP)
                when (k) {
                    KeyTarget.FOCUS -> TimerEngine.pomoConfigure(m, p.shortMin, p.longMin, p.roundsUntilLong)
                    KeyTarget.SHORT -> TimerEngine.pomoConfigure(p.focusMin, m, p.longMin, p.roundsUntilLong)
                    else -> TimerEngine.pomoConfigure(p.focusMin, p.shortMin, m, p.roundsUntilLong)
                }
            },
        )
    }
}

// ------------------------------------------------------------------ countdown

private val presets = listOf(1, 3, 5, 10, 15, 25, 45, 60)

@Composable
private fun CountdownPane(cd: CountdownState, now: Long, ensureNotif: () -> Unit) {
    val rem = cd.remaining(now)
    val editing = !cd.running && !cd.active
    val accent = if (rem in 1..10_000 && cd.running) Danger else Glow

    var typing by remember { mutableStateOf(false) }
    SystemPanel(Modifier.fillMaxWidth(), title = "Timer", accent = accent) {
        Box(
            Modifier.fillMaxWidth().then(
                if (editing || rem == 0L) Modifier.clickable { SoundFx.play(Sfx.CLICK); typing = true } else Modifier
            ),
            contentAlignment = Alignment.Center,
        ) {
            TimerRing(if (cd.duration > 0) rem / cd.duration.toFloat() else 0f, accent, cd.running) {
                Clock(fmt(if (editing) cd.duration else rem), accent, if (rem == 0L) "TIME'S UP" else if (editing) "TAP TO TYPE" else null)
            }
        }
        Spacer(Modifier.height(8.dp))
        if (editing || rem == 0L) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                presets.take(4).forEach { PresetChip(it, cd.duration) }
            }
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                presets.drop(4).forEach { PresetChip(it, cd.duration) }
            }
            Spacer(Modifier.height(8.dp))
            SystemButton("⌨  Type a time", { typing = true }, Modifier.fillMaxWidth())
            Spacer(Modifier.height(4.dp))
            val mins = cd.duration / 60_000
            val secs = (cd.duration % 60_000) / 1000
            Stepper("Minutes", "$mins", { TimerEngine.cdSetDuration(cd.duration - 60_000) }, { TimerEngine.cdSetDuration(cd.duration + 60_000) }, onType = { typing = true })
            Stepper("Seconds", "%02d".format(secs), { TimerEngine.cdSetDuration(cd.duration - 10_000) }, { TimerEngine.cdSetDuration(cd.duration + 10_000) }, onType = { typing = true })
            Spacer(Modifier.height(8.dp))
        }
        if (typing) KeypadDialog(
            title = KeyTarget.TIMER.title, mode = KeypadMode.HMS, current = cd.duration, accent = Glow,
            onDismiss = { typing = false },
            onSet = { ms -> SoundFx.play(Sfx.STAT_UP); if (cd.active) TimerEngine.cdReset(); TimerEngine.cdSetDuration(ms) },
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SystemButton(
                if (cd.running) "Pause" else if (cd.active) "Resume" else "Start",
                {
                    if (!cd.running) { ensureNotif(); SoundFx.play(Sfx.TIMER_START) }
                    TimerEngine.cdToggle()
                },
                Modifier.weight(1.4f), accent = accent, playSound = cd.running,
            )
            SystemButton("+1 min", { TimerEngine.cdAdd(60_000) }, Modifier.weight(1f), enabled = cd.active)
            SystemButton("Reset", { SoundFx.play(Sfx.TIMER_RESET); TimerEngine.cdReset() }, Modifier.weight(1f), accent = Danger, playSound = false)
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.PresetChip(min: Int, current: Long) {
    val sel = current == min * 60_000L
    Box(
        Modifier
            .weight(1f)
            .border(1.dp, if (sel) Glow else Glow.copy(alpha = .25f))
            .background(if (sel) Glow.copy(alpha = .15f) else Color.Transparent)
            .clickable { SoundFx.play(Sfx.CLICK); TimerEngine.cdSetDuration(min * 60_000L) }
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) { Text("${min}m", style = MaterialTheme.typography.labelLarge, color = if (sel) Ice else Muted) }
}

// ------------------------------------------------------------------ stopwatch

@Composable
private fun StopwatchPane(sw: StopwatchState, now: Long, ensureNotif: () -> Unit) {
    val elapsed = sw.elapsed(now)

    SystemPanel(Modifier.fillMaxWidth(), title = "Stopwatch") {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            TimerRing((elapsed % 60_000) / 60_000f, Glow, sw.running) {
                Clock(fmt(elapsed, centis = true), Glow, if (sw.laps.isNotEmpty()) "LAP ${sw.laps.size + 1}" else null)
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SystemButton(
                if (sw.running) "Pause" else if (sw.active) "Resume" else "Start",
                {
                    if (!sw.running) { ensureNotif(); SoundFx.play(Sfx.TIMER_START) }
                    TimerEngine.swToggle()
                },
                Modifier.weight(1.4f), playSound = sw.running,
            )
            SystemButton("Lap", { SoundFx.play(Sfx.LAP); TimerEngine.swLap() }, Modifier.weight(1f), enabled = sw.running, playSound = false)
            SystemButton("Reset", { SoundFx.play(Sfx.TIMER_RESET); TimerEngine.swReset() }, Modifier.weight(1f), accent = Danger, playSound = false)
        }
    }

    if (sw.laps.isNotEmpty()) {
        val splits = sw.laps.mapIndexed { i, t -> t - (sw.laps.getOrNull(i - 1) ?: 0L) }
        val best = splits.minOrNull()
        val worst = splits.maxOrNull()
        SystemPanel(Modifier.fillMaxWidth(), title = "Laps", animate = false) {
            splits.indices.reversed().forEach { i ->
                val c = when {
                    splits.size > 1 && splits[i] == best -> Success
                    splits.size > 1 && splits[i] == worst -> Danger
                    else -> Ice
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text("LAP %02d".format(i + 1), style = MaterialTheme.typography.labelLarge, color = Muted, modifier = Modifier.weight(1f))
                    Text(fmt(splits[i], true), style = MaterialTheme.typography.bodyLarge, color = c, modifier = Modifier.weight(1f))
                    Text(fmt(sw.laps[i], true), style = MaterialTheme.typography.bodyMedium, color = Muted)
                }
            }
        }
    }
}
