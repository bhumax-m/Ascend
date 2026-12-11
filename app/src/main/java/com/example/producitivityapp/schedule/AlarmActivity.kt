package com.example.producitivityapp.schedule

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.producitivityapp.ui.components.SystemBackground
import com.example.producitivityapp.ui.components.SystemButton
import com.example.producitivityapp.ui.theme.Ice
import com.example.producitivityapp.ui.theme.Muted
import com.example.producitivityapp.ui.theme.ProducitivityAppTheme
import kotlinx.coroutines.delay
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** Full-screen alarm shown over the lock screen while a schedule alarm rings. */
class AlarmActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContent {
            ProducitivityAppTheme {
                SystemBackground {
                    val info by AlarmRingService.ringing.collectAsState()
                    // Close once the alarm stops (dismissed from the notification, or timed out).
                    LaunchedEffect(info) { if (info == null) { delay(300); if (AlarmRingService.ringing.value == null) finish() } }
                    BackHandler { /* an alarm must be answered */ }
                    val ring = info ?: RingInfo("", "", 0xFF3FA9FF.toInt())
                    val accent = Color(ring.color)
                    val pulse by rememberInfiniteTransition(label = "alarm").animateFloat(
                        .3f, 1f, infiniteRepeatable(tween(600, easing = LinearEasing), RepeatMode.Reverse), label = "p"
                    )
                    val now by produceState(LocalTime.now()) { while (true) { value = LocalTime.now(); delay(1000) } }
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Canvas(Modifier.fillMaxSize()) {
                            val r = size.minDimension * .42f
                            drawCircle(accent.copy(alpha = .25f * pulse), r * (1f + .08f * pulse), style = Stroke(14.dp.toPx()))
                            drawCircle(accent.copy(alpha = .7f), r, style = Stroke(2.dp.toPx()))
                        }
                        Column(
                            Modifier.fillMaxWidth().padding(32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text("[ SYSTEM ALARM ]", style = MaterialTheme.typography.labelLarge, color = accent)
                            Spacer(Modifier.height(12.dp))
                            Text(
                                com.example.producitivityapp.prefs.UserPrefs.clock(now.hour * 60 + now.minute),
                                style = MaterialTheme.typography.displayLarge.copy(fontSize = 64.sp, shadow = Shadow(accent, blurRadius = 30f)),
                                color = Ice,
                            )
                            Spacer(Modifier.height(16.dp))
                            Text(ring.title, style = MaterialTheme.typography.headlineMedium, color = Ice, textAlign = TextAlign.Center)
                            Text(ring.text, style = MaterialTheme.typography.bodyLarge, color = Muted, textAlign = TextAlign.Center,
                                modifier = Modifier.padding(top = 6.dp))
                            Spacer(Modifier.height(40.dp))
                            val ctx = this@AlarmActivity
                            val habits = com.example.producitivityapp.nudge.HabitReminders
                            if (ring.habitId > 0) {
                                SystemButton("✓ Done", { habits.act(ctx, habits.ACTION_DONE, ring.habitId); AlarmRingService.dismiss(ctx); finish() },
                                    Modifier.fillMaxWidth(), accent = accent, playSound = false)
                                Spacer(Modifier.height(10.dp))
                                SystemButton("Snooze 5 min", { AlarmRingService.snooze(ctx); finish() },
                                    Modifier.fillMaxWidth(), accent = Muted, playSound = false)
                                Spacer(Modifier.height(10.dp))
                                SystemButton("Not today", { habits.act(ctx, habits.ACTION_MUTE_TODAY, ring.habitId); AlarmRingService.dismiss(ctx); finish() },
                                    Modifier.fillMaxWidth(), accent = Muted, playSound = false)
                                Spacer(Modifier.height(10.dp))
                                SystemButton("Stop this habit's reminders", { habits.act(ctx, habits.ACTION_MUTE_HABIT, ring.habitId); AlarmRingService.dismiss(ctx); finish() },
                                    Modifier.fillMaxWidth(), accent = Muted, playSound = false)
                            } else {
                                SystemButton("Dismiss", { AlarmRingService.dismiss(ctx); finish() },
                                    Modifier.fillMaxWidth(), accent = accent, playSound = false)
                                Spacer(Modifier.height(10.dp))
                                SystemButton("Snooze 5 min", { AlarmRingService.snooze(ctx); finish() },
                                    Modifier.fillMaxWidth(), accent = Muted, playSound = false)
                            }
                        }
                    }
                }
            }
        }
    }
}
