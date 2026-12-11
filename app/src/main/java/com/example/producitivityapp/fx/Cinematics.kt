package com.example.producitivityapp.fx

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.producitivityapp.data.GameLogic
import com.example.producitivityapp.data.Rank
import com.example.producitivityapp.data.SystemMessage
import com.example.producitivityapp.ui.screens.gradeColor
import com.example.producitivityapp.ui.screens.rankColor
import com.example.producitivityapp.ui.theme.Danger
import com.example.producitivityapp.ui.theme.Glow
import com.example.producitivityapp.ui.theme.Gold
import com.example.producitivityapp.ui.theme.Ice
import com.example.producitivityapp.ui.theme.Muted
import com.example.producitivityapp.ui.theme.Success
import com.example.producitivityapp.ui.theme.Violet
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

// ------------------------------------------------------------------ shared pieces

internal fun big(size: TextUnit, glow: Color) = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontWeight = FontWeight.Black,
    fontSize = size,
    lineHeight = size * 1.1f,
    letterSpacing = 4.sp,
    textAlign = TextAlign.Center,
    shadow = Shadow(glow, blurRadius = 32f),
)

internal val label = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 13.sp, letterSpacing = 3.sp, textAlign = TextAlign.Center)
internal val body = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 15.sp, letterSpacing = 1.sp, textAlign = TextAlign.Center)

@Composable
internal fun Overlay(
    dim: Float,
    canDismiss: Boolean,
    onDismiss: () -> Unit,
    shake: ShakeState,
    hint: String = "TAP TO CONTINUE",
    content: @Composable BoxScope.() -> Unit,
) {
    BackHandler(enabled = true) { if (canDismiss) onDismiss() }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = dim.coerceIn(0f, 1f)))
            .pointerInput(canDismiss) { detectTapGestures { if (canDismiss) onDismiss() } }
            .shake(shake),
        contentAlignment = Alignment.Center,
    ) {
        content()
        // Pinned to the bottom (not inside the centred content) so big text or bright effects can't hide it.
        TapHint(canDismiss, hint, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
internal fun TapHint(visible: Boolean, text: String, modifier: Modifier = Modifier) {
    val pulse by rememberInfiniteTransition(label = "tap").animateFloat(
        .45f, 1f, infiniteRepeatable(tween(700, easing = LinearEasing), RepeatMode.Reverse), label = "p"
    )
    val appear by androidx.compose.animation.core.animateFloatAsState(if (visible) 1f else 0f, tween(300), label = "a")
    Text(
        "▸ $text ◂",
        style = label.copy(fontSize = 13.sp, shadow = Shadow(Glow, blurRadius = 14f)),
        color = Ice,
        modifier = modifier
            .navigationBarsPadding()
            .padding(bottom = 40.dp)
            .alpha(appear * pulse)
            .background(Color.Black.copy(alpha = .55f))
            .border(1.dp, Glow.copy(alpha = .5f))
            .padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

@Composable
internal fun RewardLine(name: String, value: String, color: Color, progress: Float) {
    val e = easeOut(progress)
    Row(
        Modifier
            .width(260.dp)
            .padding(vertical = 4.dp)
            .graphicsLayer { translationX = (1f - e) * -120f; alpha = e },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(name.uppercase(), style = label, color = Muted)
        Spacer(Modifier.weight(1f))
        Text(value, style = label.copy(fontSize = 18.sp, shadow = Shadow(color, blurRadius = 16f)), color = color)
    }
}

internal fun Modifier.slam(progress: Float, from: Float = 2.4f) = graphicsLayer {
    val e = easeIn(progress)
    val s = from - (from - 1f) * e
    scaleX = s; scaleY = s
    alpha = progress.coerceIn(0f, 1f)
}

internal fun Modifier.rise(progress: Float) = graphicsLayer {
    val e = easeOut(progress)
    translationY = (1f - e) * 40f
    alpha = e
}

// ------------------------------------------------------------------ host

/** Plays the right cinematic for a System message. */
@Composable
fun CinematicHost(message: SystemMessage, onDone: () -> Unit) {
    // A scene can end by timer and by tap in the same frame; only the first counts, or the
    // next queued message would be skipped too.
    val latest by androidx.compose.runtime.rememberUpdatedState(onDone)
    val fired = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    @Suppress("NAME_SHADOWING")
    val onDone: () -> Unit = remember { { if (fired.compareAndSet(false, true)) latest() } }
    // Quick mode: routine rewards become a small banner instead of a full scene.
    val full by com.example.producitivityapp.prefs.UserPrefs.fullCinematics.collectAsState()
    if (!full || (message as? SystemMessage.QuestCleared)?.quick == true) {
        val banner: Triple<String, String, Color>? = when (message) {
            is SystemMessage.QuestCleared -> Triple("DUNGEON CLEARED · ${message.title}", "+${message.xp} EXP · +${message.gold} G · ${message.stat.label}", gradeColor(message.difficulty).let { if (it == Muted) Glow else it })
            is SystemMessage.RewardClaimed -> Triple("REWARD CLAIMED · ${message.title}", "-${message.cost} G" + (message.penaltyStat?.let { " · -${message.penaltyPoints} ${it.label}" } ?: ""), Gold)
            is SystemMessage.CleanHours -> Triple("DISCIPLINE REWARD", "+${message.gold} G · ${message.hours} social-free hour${if (message.hours == 1) "" else "s"}", Success)
            is SystemMessage.FocusComplete -> Triple("FOCUS COMPLETE", "+${message.xp} EXP · +${message.gold} G · ${message.nextPhase}", Violet)
            is SystemMessage.BundleUnlocked -> Triple("${message.habit.uppercase()} ✓", "Now enjoy: ${message.want}", Color(message.argb))
            is SystemMessage.DailyCleared -> Triple("DAILY QUEST COMPLETE", "+${message.xp} EXP · +${message.gold} G · streak ${message.streak}", Success)
            else -> null
        }
        if (banner != null) { Banner(banner.first, banner.second, banner.third, onDone); return }
    }
    when (message) {
        is SystemMessage.LoanTaken -> LoanTakenScene(message, onDone)
        is SystemMessage.LoanLate -> LoanLateScene(message, onDone)
        is SystemMessage.LoanRepaid -> LoanRepaidScene(message, onDone)
        is SystemMessage.LoanDue -> Banner("THE DEVIL IS WAITING", "${message.owed} G due ${if (message.days == 0) "today" else "tomorrow"}", DevilEmber, onDone)
        is SystemMessage.DevilCut -> Banner("THE DEVIL TOOK ${message.amount} G", if (message.owed > 0) "${message.owed} G still owed" else "Nothing left to take", DevilEmber, onDone)
        SystemMessage.ArmyAwakened -> ArmyAwakenedScene(onDone)
        // Played by the app itself (it needs the army); never reaches here in practice.
        is SystemMessage.Extraction -> LaunchedEffect(Unit) { onDone() }
        is SystemMessage.ShadowPromoted -> ShadowPromotedScene(message, onDone)
        is SystemMessage.ShadowsFaded -> ShadowsFadedScene(message, onDone)
        is SystemMessage.ShadowBattle -> BattleAndMourning(message, onDone)
        is SystemMessage.ShadowNamed -> ShadowNamedScene(message.shadow, message.name, onDone)
        is SystemMessage.ShadowRevived -> ShadowRevivedScene(message.shadow, message.mana, onDone)
        is SystemMessage.SanctuaryRaid -> SanctuaryRaidScene(message, onDone)
        is SystemMessage.FirstRaid -> FirstRaidScene(message, onDone)
        is SystemMessage.ArmyReview -> ArmyReviewScene(message, onDone)
        is SystemMessage.HabitSlips -> HabitSlipsScene(message, onDone)
        is SystemMessage.IntensityUp -> IntensityUpScene(message, onDone)
        is SystemMessage.BundleUnlocked -> BundleScene(message, onDone)
        is SystemMessage.VacationStarted -> InfoScene(
            "[ VACATION MODE ]", "REST GRANTED", Success,
            listOf(
                "Until ${java.time.LocalDate.ofEpochDay(message.to).format(java.time.format.DateTimeFormatter.ofPattern("EEEE d MMM"))}.",
                "Streaks are frozen. Penalties are paused.", "Recover well, hunter.",
            ),
            Sfx.CHIME, onDone,
        )
        is SystemMessage.WelcomeBack -> InfoScene(
            "[ SYSTEM ]", "WELCOME BACK", Glow,
            listOf("${message.days} day${if (message.days == 1) "" else "s"} of rest complete.", "Today is a recovery day: no daily penalty.", "Your streaks were kept safe. Resume training."),
            Sfx.SYSTEM_OPEN, onDone,
        )
        is SystemMessage.QuestCleared -> DungeonCleared(message, onDone)
        is SystemMessage.DailyCleared -> DailyComplete(message, onDone)
        is SystemMessage.LevelUp -> LevelUp(message, onDone)
        is SystemMessage.RankUp -> RankUp(message, onDone)
        is SystemMessage.Penalty -> Penalty(message, onDone)
        is SystemMessage.RewardClaimed -> RewardClaimed(message, onDone)
        is SystemMessage.RaidEntry -> RaidEntry(message, onDone)
        is SystemMessage.FocusComplete -> FocusComplete(message, onDone)
        is SystemMessage.TimerAlert -> TimerAlert(message, onDone)
        is SystemMessage.DailyQuote -> DailyQuote(message, onDone)
        is SystemMessage.CleanHours -> CleanHoursScene(message, onDone)
        is SystemMessage.HabitMilestone -> HabitMilestoneScene(message, onDone)
        is SystemMessage.WeeklyReport -> WeeklyReportScene(message.report, onDone)
    }
}

// ------------------------------------------------------------------ dungeon cleared

@Composable
private fun DungeonCleared(m: SystemMessage.QuestCleared, onDone: () -> Unit) {
    val t = rememberTimeline(3600)
    val shake = remember { ShakeState() }
    val parts = rememberParticles(110, 1)
    val accent = gradeColor(m.difficulty).let { if (it == Muted) Glow else it }
    LaunchedEffect(Unit) {
        SoundFx.play(Sfx.GLITCH, gain = .5f)
        delay(420)
        SoundFx.play(Sfx.clearFor(m.difficulty))
        launch { ShadowSound.layer(500, if (m.difficulty >= com.example.producitivityapp.data.Difficulty.B) 1f else .6f) }
        Haptics.impact()
        launch { shake.shake(if (m.difficulty >= com.example.producitivityapp.data.Difficulty.A) 1.4f else .9f, 450) }
        delay(830)
        repeat(7) { SoundFx.play(Sfx.COUNT_TICK, 1f + it * .05f); delay(80) }
        SoundFx.play(Sfx.COIN)
        delay(250); SoundFx.play(Sfx.COIN, 1.25f)
    }
    LaunchedEffect(Unit) { delay(4600); onDone() }

    Overlay(.9f * seg(t, 0f, 200f), t > 200, onDone, shake, hint = if (t < 1900) "TAP TO SKIP" else "TAP TO CONTINUE") {
        FullScreenCanvas {
            portal(1f - easeIn(seg(t, 0f, 450f)), t * .4f, Violet, accent)
            if (t >= 450f) drawRect(Color.White.copy(alpha = .85f * (1f - seg(t, 450f, 380f))))
            lightRays(accent, t * .02f, seg(t, 450f, 300f) * (1f - seg(t, 2800f, 800f)) * .7f)
            shockwave(seg(t, 450f, 900f), accent)
            shockwave(seg(t, 620f, 900f), Color.White)
            particleBurst(parts, seg(t, 450f, 1300f), accent)
        }
        RisingMotes(accent, Modifier.alpha(seg(t, 500f, 500f)))
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("[ ${m.difficulty.name}-RANK DUNGEON ]", style = label, color = accent, modifier = Modifier.rise(seg(t, 700f, 300f)))
            Spacer(Modifier.height(10.dp))
            GlitchText(
                "DUNGEON\nCLEARED", big(44.sp, accent), Ice,
                intensity = 1f - seg(t, 520f, 900f), glow = accent,
                modifier = Modifier.slam(seg(t, 470f, 260f)),
            )
            Spacer(Modifier.height(10.dp))
            Text(m.title, style = body, color = Ice, modifier = Modifier.padding(horizontal = 32.dp).rise(seg(t, 900f, 300f)))
            Spacer(Modifier.height(24.dp))
            RewardLine("EXP", "+${countUp(0, m.xp, seg(t, 1250f, 600f))}", Glow, seg(t, 1150f, 250f))
            RewardLine("Gold", "+${countUp(0, m.gold, seg(t, 1450f, 500f))} G", Gold, seg(t, 1400f, 250f))
            RewardLine(m.stat.full, "TRAINED", Violet, seg(t, 1650f, 250f))
        }
    }
}

// ------------------------------------------------------------------ daily complete

@Composable
private fun DailyComplete(m: SystemMessage.DailyCleared, onDone: () -> Unit) {
    val t = rememberTimeline(3400)
    val shake = remember { ShakeState() }
    val parts = rememberParticles(90, 2)
    LaunchedEffect(Unit) {
        SoundFx.play(Sfx.REWARD)
        Haptics.impact()
        launch { shake.shake(.5f, 300) }
        delay(500); SoundFx.play(Sfx.STAT_UP)
        delay(700); SoundFx.play(Sfx.COIN)
    }
    LaunchedEffect(Unit) { delay(5000); onDone() }

    Overlay(.9f * seg(t, 0f, 200f), t > 1200, onDone, shake) {
        FullScreenCanvas {
            val r = size.minDimension * .42f
            magicCircle(r * (.7f + .3f * easeOut(seg(t, 0f, 600f))), t * .04f, Success, .6f * seg(t, 0f, 500f))
            lightRays(Success, -t * .015f, seg(t, 100f, 400f) * .6f)
            if (t < 400f) drawRect(Color.White.copy(alpha = .6f * (1f - seg(t, 0f, 400f))))
            shockwave(seg(t, 0f, 900f), Success)
            particleBurst(parts, seg(t, 50f, 1400f), Success)
        }
        RisingMotes(Success, Modifier.alpha(seg(t, 300f, 600f)), seed = 5)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("[ DAILY QUEST ]", style = label, color = Success, modifier = Modifier.rise(seg(t, 200f, 300f)))
            Spacer(Modifier.height(10.dp))
            GlitchText("ALL GOALS\nACHIEVED", big(38.sp, Success), Ice, 1f - seg(t, 0f, 800f), glow = Success,
                modifier = Modifier.slam(seg(t, 0f, 260f), 1.8f))
            Spacer(Modifier.height(24.dp))
            Text(
                "STREAK  ${countUp(maxOf(0, m.streak - 1), m.streak, seg(t, 900f, 500f))} DAY${if (m.streak == 1) "" else "S"}",
                style = big(26.sp, Gold), color = Gold, modifier = Modifier.rise(seg(t, 800f, 300f)),
            )
            Spacer(Modifier.height(16.dp))
            RewardLine("Bonus EXP", "+${m.xp}", Glow, seg(t, 1100f, 250f))
            RewardLine("Bonus Gold", "+${m.gold} G", Gold, seg(t, 1300f, 250f))
        }
    }
}

// ------------------------------------------------------------------ level up

@Composable
private fun LevelUp(m: SystemMessage.LevelUp, onDone: () -> Unit) {
    val t = rememberTimeline(3200)
    val shake = remember { ShakeState() }
    val inParts = rememberParticles(80, 3)
    val outParts = rememberParticles(160, 4)
    val from = m.level - m.points / GameLogic.POINTS_PER_LEVEL
    LaunchedEffect(Unit) {
        SoundFx.play(Sfx.LEVEL_UP, gain = .75f)
        Haptics.tick()
        delay(900)
        SoundFx.play(Sfx.LEVEL_UP_HIT)
        Haptics.heavy()
        launch { shake.shake(1.4f, 700) }
        launch { ShadowSound.layer(250) }
        delay(800); SoundFx.play(Sfx.STAT_UP)
    }

    Overlay(.94f * seg(t, 0f, 250f), t > 2200, onDone, shake) {
        FullScreenCanvas {
            val charge = seg(t, 0f, 900f)
            val r = size.minDimension * .4f
            vignette(Glow, .55f * charge * (1f - seg(t, 900f, 300f)))
            if (t < 900f) particleBurst(inParts, charge, Glow, inward = true)
            magicCircle(r * (.55f + .45f * easeOut(charge)), t * .05f + easeIn(charge) * 360f, Glow, .85f * charge)
            if (t >= 900f) drawRect(Color.White.copy(alpha = 1f - seg(t, 900f, 450f)))
            lightRays(Glow, t * .015f, seg(t, 900f, 300f) * .95f)
            shockwave(seg(t, 900f, 800f), Glow)
            shockwave(seg(t, 1050f, 900f), Color.White)
            shockwave(seg(t, 1250f, 1000f), Violet)
            particleBurst(outParts, seg(t, 900f, 1500f), Glow)
            energyPillars(seg(t, 950f, 1200f), Glow)
        }
        RisingMotes(Glow, Modifier.alpha(seg(t, 900f, 400f)), count = 60)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "[ SYSTEM ] EXP THRESHOLD REACHED",
                style = label, color = Glow,
                modifier = Modifier.alpha(seg(t, 100f, 200f) * (1f - seg(t, 850f, 100f))),
            )
            GlitchText(
                "LEVEL UP!", big(52.sp, Glow), Ice, 1f - seg(t, 900f, 1000f), glow = Glow,
                modifier = Modifier.slam(seg(t, 900f, 300f), 3f),
            )
            Spacer(Modifier.height(18.dp))
            Text(
                "LV. ${countUp(from, m.level, seg(t, 1300f, 700f))}",
                style = big(72.sp, Glow), color = Ice,
                modifier = Modifier.rise(seg(t, 1200f, 300f)),
            )
            Spacer(Modifier.height(18.dp))
            Text(
                "+${m.points} ATTRIBUTE POINTS",
                style = label.copy(fontSize = 16.sp, shadow = Shadow(Gold, blurRadius = 18f)),
                color = Gold, modifier = Modifier.rise(seg(t, 1700f, 300f)),
            )
            Text("Allocate them in STATUS.", style = body.copy(fontSize = 12.sp), color = Muted, modifier = Modifier.padding(top = 6.dp).rise(seg(t, 1900f, 300f)))
        }
    }
}

// ------------------------------------------------------------------ rank up

@Composable
private fun RankUp(m: SystemMessage.RankUp, onDone: () -> Unit) {
    val t = rememberTimeline(3800)
    val shake = remember { ShakeState() }
    val parts = rememberParticles(200, 6)
    val c = rankColor(m.rank).let { if (it == Muted) Glow else it }
    val prev = Rank.entries.getOrNull(m.rank.ordinal - 1)
    LaunchedEffect(Unit) {
        SoundFx.play(Sfx.GLITCH)
        delay(250)
        SoundFx.play(Sfx.RANK_UP)
        launch { ShadowSound.layer(1100) }
        delay(100); Haptics.heartbeat()
        delay(400); Haptics.heartbeat()
        delay(500)
        Haptics.heavy()
        launch { shake.shake(2f, 900) }
        delay(450); Haptics.impact()
    }

    Overlay(.97f * seg(t, 0f, 150f), t > 3000, onDone, shake) {
        FullScreenCanvas {
            val pulse = (sin(t / 90f) * .5f + .5f)
            vignette(c, (.25f + .35f * pulse) * seg(t, 0f, 300f) * (1f - seg(t, 1250f, 200f)))
            energyPillars(seg(t, 200f, 1100f), c, seed = 9, count = 14)
            if (t >= 1250f) {
                drawRect(c.copy(alpha = 1f - seg(t, 1250f, 250f)))
                drawRect(Color.White.copy(alpha = .9f * (1f - seg(t, 1300f, 500f))))
            }
            val r = size.minDimension * .46f
            magicCircle(r * (.4f + .6f * easeOut(seg(t, 1250f, 600f))), t * .06f, c, .9f * seg(t, 1250f, 300f))
            lightRays(c, -t * .02f, seg(t, 1250f, 300f))
            shockwave(seg(t, 1250f, 800f), c)
            shockwave(seg(t, 1400f, 900f), Color.White)
            shockwave(seg(t, 1600f, 1000f), c)
            particleBurst(parts, seg(t, 1250f, 1700f), c)
        }
        RisingMotes(c, Modifier.alpha(seg(t, 1250f, 400f)), count = 70, seed = 21)
        // charge-up warnings
        Column(
            Modifier.alpha(1f - seg(t, 1150f, 100f)),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // The old emblem, trembling as the power builds.
            prev?.let {
                com.example.producitivityapp.ui.screens.RankEmblem(
                    it, 96.dp,
                    Modifier.alpha(seg(t, 0f, 200f)).graphicsLayer {
                        val s = 1f + .12f * seg(t, 300f, 850f)
                        scaleX = s; scaleY = s
                        translationX = sin(t / 18f) * 6f * seg(t, 400f, 700f)
                    },
                )
                Spacer(Modifier.height(16.dp))
            }
            GlitchText("WARNING", big(30.sp, c), c, 1f, glow = c, modifier = Modifier.alpha(seg(t, 0f, 150f)))
            Spacer(Modifier.height(12.dp))
            Text("Abnormal surge of power detected.", style = body, color = Ice, modifier = Modifier.alpha(seg(t, 300f, 200f)))
            Text("Re-evaluating Player rank...", style = body, color = Ice, modifier = Modifier.alpha(seg(t, 650f, 200f)))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            // The new, evolved emblem slams in.
            com.example.producitivityapp.ui.screens.RankEmblem(m.rank, 180.dp, Modifier.slam(seg(t, 1250f, 220f), 6f))
            Spacer(Modifier.height(8.dp))
            GlitchText("RANK UP", big(40.sp, c), Ice, 1f - seg(t, 1500f, 1200f), glow = c, modifier = Modifier.rise(seg(t, 1600f, 300f)))
            Spacer(Modifier.height(12.dp))
            Text(
                "${prev?.name ?: "?"}-RANK  ▸  ${m.rank.name}-RANK",
                style = label.copy(fontSize = 16.sp), color = c, modifier = Modifier.rise(seg(t, 1900f, 300f)),
            )
            Spacer(Modifier.height(10.dp))
            Text("Title acquired: ${m.rank.title}", style = body, color = Ice, modifier = Modifier.rise(seg(t, 2200f, 300f)))
        }
    }
}

// ------------------------------------------------------------------ penalty

@Composable
private fun Penalty(m: SystemMessage.Penalty, onDone: () -> Unit) {
    val t = rememberTimeline(3400)
    val shake = remember { ShakeState() }
    LaunchedEffect(Unit) {
        SoundFx.play(Sfx.PENALTY)
        Haptics.alarm()
        launch { shake.shake(1.1f, 600) }
        delay(1300)
        launch { shake.shake(.7f, 400) }
        SoundFx.play(Sfx.GLITCH)
    }

    Overlay(.92f * seg(t, 0f, 120f), t > 2000, onDone, shake) {
        FullScreenCanvas {
            vignette(Danger, .45f + .3f * sin(t / 110f))
            val blink = ((t / 250f).toInt() % 2 == 0)
            if (blink) drawRect(Danger, style = Stroke(10.dp.toPx()))
            val r = Random((t / 70f).toInt())
            repeat(5) {
                val y = r.nextFloat() * size.height
                drawRect(Danger.copy(alpha = .12f + r.nextFloat() * .15f), Offset(0f, y), Size(size.width, r.nextFloat() * 24.dp.toPx()))
            }
        }
        ScanLines(color = Danger, alpha = .06f)
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
            GlitchText("⚠ WARNING ⚠", big(24.sp, Danger), Danger, 1f - .7f * seg(t, 0f, 2500f), glow = Danger)
            Spacer(Modifier.height(12.dp))
            GlitchText("PENALTY", big(58.sp, Danger), Ice, 1f - .8f * seg(t, 200f, 1500f), glow = Danger,
                modifier = Modifier.slam(seg(t, 150f, 250f), 2.6f))
            Spacer(Modifier.height(18.dp))
            Text(
                "The daily quest was not completed" + if (m.missedDays > 1) " for ${m.missedDays} days." else ".",
                style = body, color = Ice, modifier = Modifier.rise(seg(t, 700f, 300f)),
            )
            Spacer(Modifier.height(16.dp))
            RewardLine("EXP", "-${countUp(0, m.xpLost, seg(t, 1000f, 500f))}", Danger, seg(t, 950f, 250f))
            RewardLine("Gold", "-${countUp(0, m.goldLost, seg(t, 1200f, 500f))} G", Danger, seg(t, 1150f, 250f))
            RewardLine("Streak", "RESET", Danger, seg(t, 1350f, 250f))
        }
    }
}

// ------------------------------------------------------------------ reward claimed

@Composable
private fun RewardClaimed(m: SystemMessage.RewardClaimed, onDone: () -> Unit) {
    val t = rememberTimeline(2400)
    val shake = remember { ShakeState() }
    val parts = rememberParticles(70, 7)
    LaunchedEffect(Unit) {
        SoundFx.play(Sfx.REWARD)
        Haptics.impact()
        delay(150); SoundFx.play(Sfx.COIN)
    }
    LaunchedEffect(Unit) { delay(3200); onDone() }

    Overlay(.85f * seg(t, 0f, 150f), t > 600, onDone, shake) {
        FullScreenCanvas {
            lightRays(Gold, t * .03f, seg(t, 0f, 300f) * (1f - seg(t, 2000f, 400f)) * .8f)
            shockwave(seg(t, 0f, 800f), Gold)
            particleBurst(parts, seg(t, 0f, 1300f), Gold)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            GlitchText("REWARD\nCLAIMED", big(40.sp, Gold), Ice, 1f - seg(t, 0f, 600f), glow = Gold, modifier = Modifier.slam(seg(t, 0f, 220f), 2f))
            Spacer(Modifier.height(16.dp))
            Text(m.title, style = body, color = Ice, modifier = Modifier.rise(seg(t, 300f, 300f)))
            Text("-${m.cost} G", style = label.copy(fontSize = 18.sp), color = Gold, modifier = Modifier.padding(top = 8.dp).rise(seg(t, 500f, 300f)))
            if (m.penaltyStat != null && m.penaltyPoints > 0) {
                Text(
                    "${m.penaltyStat.label} -${m.penaltyPoints}",
                    style = label.copy(fontSize = 18.sp, shadow = Shadow(Danger, blurRadius = 16f)), color = Danger,
                    modifier = Modifier.padding(top = 10.dp).rise(seg(t, 600f, 300f)),
                )
                Text("Indulgence has a price.", style = body.copy(fontSize = 12.sp), color = Muted, modifier = Modifier.padding(top = 4.dp).rise(seg(t, 700f, 300f)))
            }
            if (m.passMinutes > 0) {
                Text("${m.passApp.label.uppercase()} GATE OPEN · ${m.passMinutes} MIN", style = label, color = Color(m.passApp.argb), modifier = Modifier.padding(top = 10.dp).rise(seg(t, 650f, 300f)))
                Text("The clock runs only while ${m.passApp.label} is open.", style = body.copy(fontSize = 12.sp), color = Muted, modifier = Modifier.padding(top = 6.dp).rise(seg(t, 750f, 300f)))
            } else if (m.penaltyStat == null) {
                Text("You earned it.", style = body.copy(fontSize = 12.sp), color = Muted, modifier = Modifier.padding(top = 8.dp).rise(seg(t, 700f, 300f)))
            }
        }
    }
}

// ------------------------------------------------------------------ raid entry

@Composable
private fun RaidEntry(m: SystemMessage.RaidEntry, onDone: () -> Unit) {
    val t = rememberTimeline(2200)
    val shake = remember { ShakeState() }
    val accent = gradeColor(m.difficulty).let { if (it == Muted) Glow else it }
    LaunchedEffect(Unit) {
        SoundFx.play(Sfx.RAID_ENTER)
        launch { ShadowSound.marching(.7f) }
        launch { shake.shake(.25f, 1500) }
        delay(1600)
        Haptics.heavy()
        launch { shake.shake(1.2f, 400) }
        delay(600)
        onDone()
    }

    Overlay(seg(t, 0f, 200f), t > 200, onDone, shake, hint = "TAP TO SKIP") {
        FullScreenCanvas {
            val open = easeOut(seg(t, 0f, 700f))
            val zoom = 1f + 5f * easeIn(seg(t, 900f, 700f))
            portal(open, t * .3f, Violet, accent, zoom)
            vignette(accent, .4f * seg(t, 0f, 800f))
            if (t >= 1600f) drawRect(Color.White.copy(alpha = 1f - seg(t, 1600f, 500f)))
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.alpha(1f - seg(t, 1300f, 300f)),
        ) {
            Text("[ GATE RANK: ${m.difficulty.name} ]", style = label, color = accent, modifier = Modifier.rise(seg(t, 150f, 300f)))
            Spacer(Modifier.height(10.dp))
            GlitchText("ENTERING\nDUNGEON", big(40.sp, accent), Ice, .6f, glow = accent, modifier = Modifier.rise(seg(t, 250f, 300f)))
            Spacer(Modifier.height(10.dp))
            Text(m.title, style = body, color = Ice, modifier = Modifier.padding(horizontal = 32.dp).rise(seg(t, 450f, 300f)))
            Spacer(Modifier.height(10.dp))
            val how = when (m.mode) {
                com.example.producitivityapp.data.RaidMode.POMODORO -> "RAID METHOD: POMODORO"
                com.example.producitivityapp.data.RaidMode.TIMER -> "RAID METHOD: TIMER · ${m.minutes} MIN"
                com.example.producitivityapp.data.RaidMode.STOPWATCH -> "RAID METHOD: STOPWATCH"
            }
            Text(how, style = label, color = Violet, modifier = Modifier.rise(seg(t, 650f, 300f)))
        }
    }
}

// ------------------------------------------------------------------ morning quote

@Composable
private fun DailyQuote(m: SystemMessage.DailyQuote, onDone: () -> Unit) {
    val t = rememberTimeline(1600)
    val shake = remember { ShakeState() }
    var typed by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val text = "“${m.quote.text}”"
    val done = typed >= text.length
    LaunchedEffect(Unit) {
        SoundFx.play(Sfx.QUOTE, gain = .7f)
        delay(300)
        // Long quotes type faster: the whole line always finishes in about 1.4 s.
        val perChar = (1400L / text.length).coerceIn(10L, 26L)
        while (typed < text.length) {
            delay(perChar)
            if (typed >= text.length) break // a tap finished the line during the delay
            typed++
            if (!text[typed - 1].isWhitespace()) SoundFx.play(Sfx.TYPE, gain = .6f)
        }
    }
    // Leave it up long enough to read (scaled to length), then move on by itself.
    LaunchedEffect(done) {
        if (done) {
            delay(2500L + text.length * 25L)
            onDone()
        }
    }

    // The first tap shows the whole line; the next one closes it.
    Overlay(
        .9f * seg(t, 0f, 300f), t > 250, { if (typed < text.length) typed = text.length else onDone() }, shake,
        hint = if (done) "TAP TO CONTINUE" else "TAP TO SHOW ALL",
    ) {
        FullScreenCanvas {
            magicCircle(size.minDimension * .46f, t * .01f, Glow, .18f * seg(t, 0f, 900f))
            lightRays(Violet, t * .004f, .25f * seg(t, 200f, 1200f), count = 12)
        }
        RisingMotes(Glow, Modifier.alpha(seg(t, 0f, 900f)), count = 50, seed = 41, speed = 14000)
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(28.dp)) {
            Text("[ MESSAGE FROM THE SYSTEM ]", style = label, color = Glow, modifier = Modifier.rise(seg(t, 200f, 500f)))
            Spacer(Modifier.height(28.dp))
            Box(contentAlignment = Alignment.TopCenter) {
                // Invisible full text reserves the final height so the layout doesn't jump while typing.
                Text(text, style = body.copy(fontSize = 20.sp, lineHeight = 30.sp), color = Color.Transparent)
                Text(
                    text.take(typed),
                    style = body.copy(fontSize = 20.sp, lineHeight = 30.sp, shadow = Shadow(Glow, blurRadius = 18f)),
                    color = Ice,
                )
            }
            Spacer(Modifier.height(18.dp))
            Text(
                "— ${m.quote.author}",
                style = label, color = Violet,
                modifier = Modifier.alpha(if (typed >= text.length) 1f else 0f),
            )
        }
    }
}

// ------------------------------------------------------------------ decline

/** The player refused the System. It powers down, says goodbye, and the app closes. */
@Composable
fun DeclineCinematic(onDone: () -> Unit) {
    val t = rememberTimeline(4800)
    val shake = remember { ShakeState() }
    LaunchedEffect(Unit) {
        SoundFx.play(Sfx.GLITCH)
        delay(250)
        SoundFx.play(Sfx.POWER_DOWN)
        Haptics.fade()
        launch { shake.shake(.4f, 600) }
        delay(4700)
        onDone()
    }
    BackHandler(enabled = true) {}
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = seg(t, 0f, 400f))).shake(shake),
        contentAlignment = Alignment.Center,
    ) {
        FullScreenCanvas {
            vignette(Glow, .35f * (1f - seg(t, 300f, 2500f)))
            magicCircle(size.minDimension * .4f, 40f - t * .01f, Glow, .5f * (1f - seg(t, 200f, 2200f)))
        }
        ScanLines(color = Glow, alpha = .05f * (1f - seg(t, 2500f, 1000f)))
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(28.dp).alpha(1f - seg(t, 3900f, 700f)),
        ) {
            GlitchText("[ SYSTEM ]", label.copy(fontSize = 15.sp), Glow, .8f * (1f - seg(t, 0f, 1500f)), glow = Glow,
                modifier = Modifier.alpha(seg(t, 200f, 300f)))
            Spacer(Modifier.height(18.dp))
            Text("Very well.", style = body.copy(fontSize = 20.sp), color = Ice, modifier = Modifier.rise(seg(t, 700f, 400f)))
            Spacer(Modifier.height(10.dp))
            Text(
                "Come back when you are ready.",
                style = big(24.sp, Glow).copy(letterSpacing = 1.sp),
                color = Ice,
                modifier = Modifier.rise(seg(t, 1500f, 500f)),
            )
            Spacer(Modifier.height(14.dp))
            Text("The gate will remain open.", style = body.copy(fontSize = 12.sp), color = Muted, modifier = Modifier.rise(seg(t, 2500f, 500f)))
        }
        // final fade to pure black, like a screen switching off
        FullScreenCanvas {
            val off = seg(t, 4100f, 400f)
            if (off > 0f) {
                drawRect(Color.Black.copy(alpha = off))
                val h = size.height * (1f - off) * .5f
                drawRect(Color.White.copy(alpha = .6f * (1f - off)), Offset(0f, center.y - h / 2 - 1f), Size(size.width, h.coerceAtLeast(2f)))
            }
        }
    }
}

// ------------------------------------------------------------------ focus complete

@Composable
private fun FocusComplete(m: SystemMessage.FocusComplete, onDone: () -> Unit) {
    val t = rememberTimeline(3000)
    val shake = remember { ShakeState() }
    val parts = rememberParticles(100, 8)
    LaunchedEffect(Unit) {
        SoundFx.play(Sfx.ALARM)
        Haptics.alarm()
        delay(900)
        SoundFx.play(Sfx.DUNGEON_CLEAR, gain = .8f)
        launch { shake.shake(.7f, 400) }
        delay(1000); SoundFx.play(Sfx.COIN)
    }
    LaunchedEffect(Unit) { delay(6000); onDone() }

    Overlay(.9f * seg(t, 0f, 200f), t > 1000, onDone, shake) {
        FullScreenCanvas {
            val r = size.minDimension * .4f
            magicCircle(r, t * .05f, Violet, .7f * seg(t, 0f, 400f))
            if (t > 900f) drawRect(Color.White.copy(alpha = .7f * (1f - seg(t, 900f, 400f))))
            lightRays(Violet, t * .02f, seg(t, 900f, 300f) * .7f)
            shockwave(seg(t, 900f, 900f), Violet)
            particleBurst(parts, seg(t, 900f, 1400f), Glow)
        }
        RisingMotes(Violet, Modifier.alpha(seg(t, 900f, 400f)), seed = 31)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("[ RAID PROGRESS ]", style = label, color = Violet, modifier = Modifier.rise(seg(t, 0f, 300f)))
            Spacer(Modifier.height(10.dp))
            GlitchText("FOCUS\nCOMPLETE", big(42.sp, Violet), Ice, 1f - seg(t, 900f, 800f), glow = Violet, modifier = Modifier.slam(seg(t, 850f, 250f), 2.2f))
            Spacer(Modifier.height(20.dp))
            RewardLine("EXP", "+${countUp(0, m.xp, seg(t, 1300f, 500f))}", Glow, seg(t, 1200f, 250f))
            RewardLine("Gold", "+${m.gold} G", Gold, seg(t, 1400f, 250f))
            RewardLine(m.stat.full, "TRAINED", Violet, seg(t, 1600f, 250f))
            Spacer(Modifier.height(14.dp))
            Text("Next: ${m.nextPhase}", style = label, color = Success, modifier = Modifier.rise(seg(t, 1900f, 300f)))
        }
    }
}

// ------------------------------------------------------------------ timer alert

@Composable
private fun TimerAlert(m: SystemMessage.TimerAlert, onDone: () -> Unit) {
    val t = rememberTimeline(1600)
    val shake = remember { ShakeState() }
    val ring by rememberInfiniteTransition(label = "ring").animateFloat(
        0f, 1f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "r"
    )
    LaunchedEffect(Unit) {
        repeat(3) {
            SoundFx.play(Sfx.ALARM)
            Haptics.alarm()
            launch { shake.shake(.5f, 300) }
            delay(3000)
        }
    }

    Overlay(.9f * seg(t, 0f, 200f), t > 500, onDone, shake) {
        FullScreenCanvas {
            shockwave(ring, Glow, size.minDimension * .6f)
            shockwave((ring + .5f) % 1f, Violet, size.minDimension * .6f)
            vignette(Glow, .3f + .2f * abs(sin(t / 200f)))
        }
        ScanLines(color = Glow)
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text("[ SYSTEM ALERT ]", style = label, color = Glow)
            Spacer(Modifier.height(10.dp))
            GlitchText(m.title.uppercase(), big(46.sp, Glow), Ice, 1f - seg(t, 0f, 900f), glow = Glow, modifier = Modifier.slam(seg(t, 0f, 220f), 2f))
            Spacer(Modifier.height(14.dp))
            Text(m.subtitle, style = body, color = Ice, modifier = Modifier.padding(horizontal = 32.dp).rise(seg(t, 300f, 300f)))
        }
    }
}

// ------------------------------------------------------------------ awakening

/** Played once, when the player accepts the System. */
@Composable
fun AwakeningCinematic(name: String, onDone: () -> Unit) {
    val t = rememberTimeline(3000)
    val shake = remember { ShakeState() }
    val inParts = rememberParticles(100, 12)
    val outParts = rememberParticles(180, 13)
    LaunchedEffect(Unit) {
        SoundFx.play(Sfx.LEVEL_UP, gain = .75f)
        delay(900)
        SoundFx.play(Sfx.LEVEL_UP_HIT)
        Haptics.heavy()
        launch { shake.shake(1.5f, 800) }
    }

    Overlay(1f, t > 2600, onDone, shake) {
        FullScreenCanvas {
            val charge = seg(t, 0f, 900f)
            if (t < 900f) particleBurst(inParts, charge, Glow, inward = true)
            magicCircle(size.minDimension * .46f, t * .08f + easeIn(charge) * 540f, Glow, charge * (1f - .6f * seg(t, 1200f, 800f)))
            if (t >= 900f) drawRect(Color.White.copy(alpha = 1f - seg(t, 900f, 600f)))
            lightRays(Glow, t * .015f, seg(t, 900f, 400f) * (1f - .7f * seg(t, 1400f, 900f)))
            shockwave(seg(t, 900f, 900f), Glow)
            shockwave(seg(t, 1100f, 1000f), Color.White)
            particleBurst(outParts, seg(t, 900f, 1600f), Glow)
            energyPillars(seg(t, 900f, 1300f), Glow, seed = 17, count = 16)
        }
        RisingMotes(Glow, Modifier.alpha(seg(t, 900f, 400f)), count = 70)
        RegistrationWindow(name.trim(), t)
    }
}

/** The status window that unfolds after the awakening flash. */
@Composable
private fun RegistrationWindow(name: String, t: Float) {
    val open = easeOut(seg(t, 1000f, 350f))
    if (open <= 0f) return
    val frame = Glow.copy(alpha = .75f)
    Column(
        Modifier
            .padding(horizontal = 28.dp)
            .fillMaxWidth()
            .graphicsLayer { scaleY = open; alpha = open }
            .background(Color(0xEE050A16))
            .border(1.dp, frame)
            .drawWithContent {
                drawContent()
                // Corner brackets, like the System's windows.
                val l = 14.dp.toPx(); val w = 3.dp.toPx()
                listOf(Offset.Zero to Offset(1f, 1f), Offset(size.width, 0f) to Offset(-1f, 1f),
                    Offset(0f, size.height) to Offset(1f, -1f), Offset(size.width, size.height) to Offset(-1f, -1f)).forEach { (o, d) ->
                    drawLine(Glow, o, Offset(o.x + d.x * l, o.y), w)
                    drawLine(Glow, o, Offset(o.x, o.y + d.y * l), w)
                }
            }
            .padding(horizontal = 22.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("◆  SYSTEM NOTIFICATION  ◆", style = label.copy(fontSize = 11.sp), color = Glow, modifier = Modifier.rise(seg(t, 1250f, 250f)))
        Spacer(Modifier.height(12.dp))
        GlitchText(
            "PLAYER REGISTERED", big(26.sp, Glow).copy(letterSpacing = 3.sp), Ice, 1f - seg(t, 1200f, 900f), glow = Glow,
            modifier = Modifier.slam(seg(t, 1200f, 260f), 1.8f),
        )
        Spacer(Modifier.height(14.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(
            androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color.Transparent, Glow, Color.Transparent)))
            .graphicsLayer { scaleX = seg(t, 1400f, 400f) })
        Spacer(Modifier.height(16.dp))

        Row(Modifier.fillMaxWidth().rise(seg(t, 1550f, 300f)), verticalAlignment = Alignment.CenterVertically) {
            com.example.producitivityapp.ui.screens.RankEmblem(Rank.E, 58.dp)
            Spacer(Modifier.width(16.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SheetLine("NAME", name.uppercase(), Ice)
                SheetLine("LEVEL", "1", Ice)
                SheetLine("RANK", "E · ${Rank.E.title.uppercase()}", Color(0xFFB8C4D9))
                SheetLine("JOB", "NONE", Muted)
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            com.example.producitivityapp.data.Stat.entries.forEachIndexed { i, s ->
                val p = seg(t, 1800f + i * 90f, 260f)
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.rise(p)) {
                    Text(s.label, style = label.copy(fontSize = 11.sp, letterSpacing = 1.sp), color = Muted)
                    Text("${countUp(0, GameLogic.BASE_STAT, p)}", style = label.copy(fontSize = 18.sp, shadow = Shadow(Glow, blurRadius = 12f)), color = Ice)
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        Text("Welcome, $name. Your training begins now.", style = body.copy(fontSize = 13.sp), color = Muted,
            modifier = Modifier.rise(seg(t, 2400f, 300f)))
    }
}

@Composable
private fun SheetLine(key: String, value: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(key, style = label.copy(fontSize = 10.sp, letterSpacing = 2.sp, textAlign = TextAlign.Start), color = Muted, modifier = Modifier.width(56.dp))
        Text(value, style = label.copy(fontSize = 14.sp, letterSpacing = 1.sp, textAlign = TextAlign.Start), color = color, maxLines = 1)
    }
}

// ------------------------------------------------------------------ clean hours

/** A short reward for hours spent away from social apps. */
@Composable
private fun CleanHoursScene(m: SystemMessage.CleanHours, onDone: () -> Unit) {
    val t = rememberTimeline(1600)
    val shake = remember { ShakeState() }
    val parts = rememberParticles(40, 23)
    LaunchedEffect(Unit) {
        SoundFx.play(Sfx.CHIME)
        delay(250)
        repeat(minOf(m.gold, 6)) { SoundFx.play(Sfx.COIN, 1f + it * .06f); delay(90) }
    }
    LaunchedEffect(Unit) { delay(2800); onDone() }
    Overlay(.7f * seg(t, 0f, 200f), t > 500, onDone, shake) {
        FullScreenCanvas {
            shockwave(seg(t, 100f, 900f), Success)
            particleBurst(parts, seg(t, 150f, 1200f), Gold)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("[ DISCIPLINE REWARD ]", style = label, color = Success, modifier = Modifier.rise(seg(t, 0f, 300f)))
            Spacer(Modifier.height(12.dp))
            Text("+${countUp(0, m.gold, seg(t, 250f, 700f))} G", style = big(40.sp, Gold), color = Gold, modifier = Modifier.slam(seg(t, 200f, 220f), 1.8f))
            Spacer(Modifier.height(10.dp))
            Text(
                "${m.hours} hour${if (m.hours == 1) "" else "s"} free of social apps.",
                style = body, color = Ice, modifier = Modifier.rise(seg(t, 500f, 300f)),
            )
            Text("The System rewards restraint.", style = body.copy(fontSize = 12.sp), color = Muted, modifier = Modifier.padding(top = 4.dp).rise(seg(t, 700f, 300f)))
        }
    }
}

// ------------------------------------------------------------------ quick banner

/** A small System banner at the top for routine rewards (quick-cinematics mode). */
@Composable
private fun Banner(title: String, line: String, color: Color, onDone: () -> Unit) {
    val t = rememberTimeline(2200)
    LaunchedEffect(Unit) { SoundFx.play(Sfx.COIN); delay(2200); onDone() }
    val e = easeOut(seg(t, 0f, 260f)) * (1f - seg(t, 1900f, 300f))
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 56.dp, start = 16.dp, end = 16.dp)
                .graphicsLayer { translationY = (1f - e) * -80f; alpha = e }
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = .85f))
                .border(1.dp, color.copy(alpha = .8f))
                .pointerInput(Unit) { detectTapGestures { onDone() } }
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Text(title, style = label.copy(textAlign = TextAlign.Start, fontSize = 12.sp, shadow = Shadow(color, blurRadius = 12f)), color = color, maxLines = 1)
            Spacer(Modifier.height(2.dp))
            Text(line, style = body.copy(textAlign = TextAlign.Start, fontSize = 13.sp), color = Ice, maxLines = 2)
        }
    }
}

/** A simple System window: tag, headline, a few lines. */
@Composable
private fun InfoScene(tag: String, headline: String, color: Color, lines: List<String>, sfx: Sfx, onDone: () -> Unit) {
    val t = rememberTimeline(1800)
    val shake = remember { ShakeState() }
    val parts = rememberParticles(50, 41)
    LaunchedEffect(Unit) { SoundFx.play(sfx); Haptics.impact() }
    Overlay(.85f * seg(t, 0f, 200f), t > 700, onDone, shake) {
        FullScreenCanvas {
            magicCircle(size.minDimension * .4f * (.6f + .4f * easeOut(seg(t, 0f, 700f))), t * .03f, color, .5f * seg(t, 0f, 400f))
            shockwave(seg(t, 100f, 900f), color)
            particleBurst(parts, seg(t, 150f, 1200f), color)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 28.dp)) {
            Text(tag, style = label, color = color, modifier = Modifier.rise(seg(t, 0f, 300f)))
            Spacer(Modifier.height(12.dp))
            GlitchText(headline, big(34.sp, color), Ice, 1f - seg(t, 100f, 700f), glow = color, modifier = Modifier.slam(seg(t, 100f, 240f), 1.8f))
            Spacer(Modifier.height(18.dp))
            lines.forEachIndexed { i, l ->
                Text(l, style = body, color = if (i == 0) Ice else Muted, modifier = Modifier.padding(top = 4.dp).rise(seg(t, 500f + i * 180f, 300f)))
            }
        }
    }
}

@Composable
private fun HabitSlipsScene(m: SystemMessage.HabitSlips, onDone: () -> Unit) {
    val t = rememberTimeline(2200)
    val shake = remember { ShakeState() }
    val bad = m.slips.isNotEmpty()
    val c = if (bad) Danger else Gold
    LaunchedEffect(Unit) {
        SoundFx.play(if (bad) Sfx.PENALTY else Sfx.GLITCH, gain = if (bad) .7f else 1f)
        if (bad) { Haptics.alarm(); launch { shake.shake(.8f, 400) } } else Haptics.heartbeat()
    }
    Overlay(.9f * seg(t, 0f, 200f), t > 900, onDone, shake) {
        FullScreenCanvas { vignette(c, .35f * seg(t, 0f, 400f)) }
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 24.dp)) {
            Text("[ HABIT WARNING ]", style = label, color = c, modifier = Modifier.rise(seg(t, 0f, 300f)))
            Spacer(Modifier.height(10.dp))
            GlitchText("NEVER MISS\nTWICE", big(36.sp, c), Ice, 1f - seg(t, 100f, 800f), glow = c, modifier = Modifier.slam(seg(t, 100f, 240f), 1.8f))
            Spacer(Modifier.height(18.dp))
            m.slips.forEachIndexed { i, s ->
                RewardLine(s.name, "-${s.gold} G" + if (s.points > 0) " · -${s.points} ${s.stat.label}" else "", Danger, seg(t, 600f + i * 160f, 250f))
            }
            if (m.warned.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text(
                    "Missed yesterday: ${m.warned.joinToString(", ")}.\nNo cost yet. Miss again today and it will hurt.",
                    style = body.copy(fontSize = 13.sp), color = Gold, modifier = Modifier.rise(seg(t, 800f, 300f)),
                )
            }
            if (bad) {
                Spacer(Modifier.height(10.dp))
                Text("Missed twice in a row. Get back on track today.", style = body.copy(fontSize = 12.sp), color = Muted, modifier = Modifier.rise(seg(t, 1000f, 300f)))
            }
        }
    }
}

@Composable
private fun IntensityUpScene(m: SystemMessage.IntensityUp, onDone: () -> Unit) {
    val t = rememberTimeline(2400)
    val shake = remember { ShakeState() }
    val parts = rememberParticles(90, 47)
    val c = Color(m.argb)
    LaunchedEffect(Unit) {
        SoundFx.play(Sfx.STAT_UP); delay(250); SoundFx.play(Sfx.LEVEL_UP, gain = .7f)
        Haptics.heavy(); launch { shake.shake(.7f, 400) }
        delay(900); SoundFx.play(Sfx.COIN)
    }
    Overlay(.9f * seg(t, 0f, 200f), t > 1200, onDone, shake) {
        FullScreenCanvas {
            energyPillars(seg(t, 0f, 900f), c, seed = 13, count = 8)
            shockwave(seg(t, 300f, 900f), c)
            particleBurst(parts, seg(t, 300f, 1300f), c)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 24.dp)) {
            Text("[ ${m.name.uppercase()} ]", style = label, color = c, modifier = Modifier.rise(seg(t, 0f, 300f)))
            Spacer(Modifier.height(10.dp))
            GlitchText("INTENSITY\nUP", big(42.sp, c), Ice, 1f - seg(t, 300f, 800f), glow = c, modifier = Modifier.slam(seg(t, 300f, 240f), 2f))
            Spacer(Modifier.height(12.dp))
            Text("New target: ${m.newTarget}", style = big(20.sp, c), color = Ice, modifier = Modifier.rise(seg(t, 700f, 300f)))
            Spacer(Modifier.height(16.dp))
            RewardLine("Bonus", "+${m.gold} G", Gold, seg(t, 1000f, 250f))
            RewardLine("EXP", "+${m.xp}", Glow, seg(t, 1150f, 250f))
            Text("Every check-in now pays more. 1% better, every day.", style = body.copy(fontSize = 12.sp), color = Muted,
                modifier = Modifier.padding(top = 10.dp).rise(seg(t, 1400f, 300f)))
        }
    }
}

@Composable
private fun BundleScene(m: SystemMessage.BundleUnlocked, onDone: () -> Unit) {
    InfoScene("[ TEMPTATION BUNDLE ]", "REWARD\nUNLOCKED", Color(m.argb),
        listOf("${m.habit} ✓", "Now enjoy: ${m.want}", "You earned it."), Sfx.REWARD, onDone)
}

// ------------------------------------------------------------------ habit milestone

@Composable
private fun HabitMilestoneScene(m: SystemMessage.HabitMilestone, onDone: () -> Unit) {
    val t = rememberTimeline(2400)
    val shake = remember { ShakeState() }
    val parts = rememberParticles(90, 31)
    val c = Color(m.argb)
    LaunchedEffect(Unit) {
        SoundFx.play(Sfx.STAT_UP)
        delay(300)
        SoundFx.play(Sfx.DUNGEON_CLEAR_HIGH, gain = .8f)
        Haptics.heavy()
        launch { shake.shake(.8f, 400) }
    }
    LaunchedEffect(Unit) { delay(4200); onDone() }
    Overlay(.88f * seg(t, 0f, 200f), t > 1200, onDone, shake) {
        FullScreenCanvas {
            magicCircle(size.minDimension * .44f, t * .03f, c, .5f * seg(t, 0f, 700f))
            lightRays(c, t * .01f, .6f * seg(t, 300f, 500f) * (1f - seg(t, 2000f, 400f)))
            shockwave(seg(t, 300f, 900f), c)
            particleBurst(parts, seg(t, 300f, 1400f), c)
        }
        RisingMotes(c, Modifier.alpha(seg(t, 300f, 500f)), count = 50, seed = 29)
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
            Text("[ HABIT STREAK ]", style = label, color = c, modifier = Modifier.rise(seg(t, 0f, 300f)))
            Spacer(Modifier.height(12.dp))
            GlitchText("${m.streak}", big(72.sp, c), Ice, 1f - seg(t, 300f, 700f), glow = c, modifier = Modifier.slam(seg(t, 300f, 240f), 2.6f))
            Text("${m.unit.uppercase()}S IN A ROW", style = label.copy(fontSize = 16.sp), color = c, modifier = Modifier.rise(seg(t, 600f, 300f)))
            Spacer(Modifier.height(14.dp))
            Text(m.name, style = body.copy(fontSize = 18.sp), color = Ice, modifier = Modifier.rise(seg(t, 800f, 300f)))
            Text(
                when {
                    m.streak >= 100 -> "This is who you are now."
                    m.streak >= 30 -> "A habit forged. Keep the chain unbroken."
                    else -> "Small steps, every day. They compound."
                },
                style = body.copy(fontSize = 12.sp), color = Muted, modifier = Modifier.padding(top = 6.dp).rise(seg(t, 1000f, 300f)),
            )
        }
    }
}

// ------------------------------------------------------------------ weekly report

@Composable
private fun WeeklyReportScene(r: com.example.producitivityapp.data.WeekReport, onDone: () -> Unit) {
    val t = rememberTimeline(2600)
    val shake = remember { ShakeState() }
    LaunchedEffect(Unit) {
        SoundFx.play(Sfx.SYSTEM_OPEN)
        delay(400)
        repeat(6) { SoundFx.play(Sfx.COUNT_TICK, 1f + it * .05f); delay(150) }
        SoundFx.play(Sfx.REWARD, gain = .7f)
    }
    val start = java.time.LocalDate.ofEpochDay(r.weekStart)
    val fmt = java.time.format.DateTimeFormatter.ofPattern("d MMM")
    fun delta(now: Int, before: Int): Pair<String, Color> = when {
        before == 0 && now == 0 -> "" to Muted
        now > before -> "▲ ${now - before}" to Success
        now < before -> "▼ ${before - now}" to Danger
        else -> "= same" to Muted
    }
    val habitPct = if (r.habitsDue == 0) null else (r.habitsDone * 100 / r.habitsDue)
    val verdict = when {
        r.xp > r.prevXp && (habitPct ?: 100) >= 70 -> "You grew stronger than last week. Keep ascending." to Success
        r.xp >= r.prevXp -> "Steady. Push one step further this week." to Glow
        else -> "You slipped. The System expects more this week." to Danger
    }

    Overlay(.94f * seg(t, 0f, 300f), t > 1800, onDone, shake) {
        FullScreenCanvas {
            magicCircle(size.minDimension * .48f, t * .006f, Violet, .12f * seg(t, 0f, 800f))
        }
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("[ WEEKLY REPORT ]", style = label, color = Violet, modifier = Modifier.rise(seg(t, 0f, 300f)))
            Text("${start.format(fmt)} – ${start.plusDays(6).format(fmt)}".uppercase(), style = body.copy(fontSize = 12.sp), color = Muted,
                modifier = Modifier.padding(top = 4.dp).rise(seg(t, 100f, 300f)))
            Spacer(Modifier.height(18.dp))
            val rows = buildList {
                add(Triple("EXP", "+${countUp(0, r.xp, seg(t, 400f, 900f))}", delta(r.xp, r.prevXp)))
                add(Triple("Dungeons", "${countUp(0, r.quests, seg(t, 500f, 900f))}", delta(r.quests, r.prevQuests)))
                add(Triple("Gold", "+${countUp(0, r.gold, seg(t, 600f, 900f))} G", "" to Muted))
                if (r.focus > 0) add(Triple("Focus", "${r.focus} sessions", "" to Muted))
                if (habitPct != null) add(Triple("Habits", "${r.habitsDone}/${r.habitsDue} · $habitPct%", "" to Muted))
                if (r.cleanHours > 0) add(Triple("Clean hours", "${r.cleanHours} h", "" to Muted))
            }
            rows.forEachIndexed { i, (name, value, d) ->
                val p = seg(t, 300f + i * 120f, 300f)
                Row(Modifier.width(300.dp).padding(vertical = 4.dp).alpha(p), verticalAlignment = Alignment.CenterVertically) {
                    Text(name.uppercase(), style = label.copy(textAlign = TextAlign.Start), color = Muted, modifier = Modifier.weight(1f))
                    Text(value, style = label.copy(fontSize = 16.sp), color = Ice)
                    if (d.first.isNotEmpty()) {
                        Spacer(Modifier.width(8.dp))
                        Text(d.first, style = label.copy(fontSize = 11.sp), color = d.second)
                    }
                }
            }
            r.bestDay?.let { bd ->
                Text(
                    "Best day: ${java.time.LocalDate.ofEpochDay(bd).format(java.time.format.DateTimeFormatter.ofPattern("EEEE"))} (+${r.bestDayXp} EXP)",
                    style = body.copy(fontSize = 12.sp), color = Gold, modifier = Modifier.padding(top = 8.dp).alpha(seg(t, 1100f, 300f)),
                )
            }
            if (r.appMinutes.isNotEmpty() || r.prevAppMinutes.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                Text("SOCIAL APP TIME", style = label.copy(fontSize = 11.sp), color = Danger, modifier = Modifier.alpha(seg(t, 1200f, 300f)))
                (r.appMinutes.keys + r.prevAppMinutes.keys).distinct().forEach { a ->
                    val now = r.appMinutes[a] ?: 0
                    val before = r.prevAppMinutes[a] ?: 0
                    val (txt, col) = when {
                        now < before -> "▼ ${before - now}m" to Success
                        now > before -> "▲ ${now - before}m" to Danger
                        else -> "=" to Muted
                    }
                    Row(Modifier.width(300.dp).padding(vertical = 2.dp).alpha(seg(t, 1300f, 300f)), verticalAlignment = Alignment.CenterVertically) {
                        Text(a.label.uppercase(), style = label.copy(fontSize = 11.sp, textAlign = TextAlign.Start), color = Color(a.argb), modifier = Modifier.weight(1f))
                        Text("${now / 60}h ${now % 60}m", style = label.copy(fontSize = 12.sp), color = Ice)
                        Spacer(Modifier.width(8.dp))
                        Text(txt, style = label.copy(fontSize = 11.sp), color = col)
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            Text(verdict.first, style = body.copy(fontSize = 14.sp), color = verdict.second, modifier = Modifier.rise(seg(t, 1500f, 400f)))
        }
    }
}
