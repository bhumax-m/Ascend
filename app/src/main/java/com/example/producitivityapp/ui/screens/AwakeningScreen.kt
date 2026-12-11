package com.example.producitivityapp.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.draw.alpha
import com.example.producitivityapp.fx.AwakeningCinematic
import com.example.producitivityapp.fx.DeclineCinematic
import com.example.producitivityapp.fx.FullScreenCanvas
import com.example.producitivityapp.fx.GlitchText
import com.example.producitivityapp.fx.Haptics
import com.example.producitivityapp.fx.Sfx
import com.example.producitivityapp.fx.SoundFx
import com.example.producitivityapp.fx.vignette
import com.example.producitivityapp.ui.components.SystemButton
import com.example.producitivityapp.ui.components.SystemPanel
import com.example.producitivityapp.ui.components.TypewriterText
import com.example.producitivityapp.ui.theme.Glow
import com.example.producitivityapp.ui.theme.Muted
import kotlinx.coroutines.delay

private val bootLines = listOf(
    "[SYSTEM] Initializing...",
    "[SYSTEM] Scanning host...",
    "[SYSTEM] Latent potential detected.",
    "[SYSTEM] Compatibility: 100%",
)

@Composable
fun AwakeningScreen(onAwaken: (String, String) -> Unit, onDecline: () -> Unit) {
    // 0 = heartbeat, 1 = boot log, 2 = window, 3 = accept cinematic, 4 = decline cinematic
    var phase by remember { mutableIntStateOf(0) }
    var bootShown by remember { mutableIntStateOf(0) }
    var step by remember { mutableIntStateOf(0) }
    var name by remember { mutableStateOf("") }
    var avatar by remember { mutableStateOf(com.example.producitivityapp.ui.components.HunterPortrait.HUNTER_MAN.key) }
    val pulse = remember { Animatable(0f) }
    var glitch by remember { mutableStateOf(0f) }

    LaunchedEffect(Unit) {
        delay(600)
        repeat(2) {
            SoundFx.play(Sfx.HEARTBEAT)
            Haptics.heartbeat()
            pulse.snapTo(1f); pulse.animateTo(0f, tween(260))
            delay(30)
            pulse.snapTo(.7f); pulse.animateTo(0f, tween(500))
            delay(400)
        }
        SoundFx.play(Sfx.GLITCH)
        glitch = 1f
        phase = 1
        bootLines.indices.forEach {
            delay(420)
            bootShown = it + 1
            SoundFx.play(Sfx.TYPE, rate = 1.3f)
        }
        delay(500)
        glitch = 0f
        phase = 2
    }

    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (phase < 2) 0.85f else 0f))) {
        FullScreenCanvas { vignette(Glow, pulse.value * .5f) }

        if (phase == 1) {
            Column(Modifier.align(Alignment.Center).padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GlitchText("SYSTEM", MaterialTheme.typography.headlineMedium, Glow, glitch, glow = Glow)
                Spacer(Modifier.height(8.dp))
                bootLines.take(bootShown).forEach { Text(it, color = Muted, style = MaterialTheme.typography.bodyMedium) }
            }
        }

        if (phase >= 2) {
            Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding().verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(20.dp), contentAlignment = Alignment.Center) {
                LaunchedEffect(Unit) { SoundFx.play(Sfx.SYSTEM_OPEN) }
                SystemPanel(Modifier.fillMaxWidth(), title = "Notification") {
                    TypewriterText(
                        "You have met the conditions to become a Player.\n\n" +
                            "From this moment, every task you complete will make you stronger. " +
                            "Neglect your training, and you will pay the price.",
                        onDone = { step = 1 },
                    )
                    AnimatedVisibility(step >= 1, enter = fadeIn()) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Spacer(Modifier.height(8.dp))
                            TypewriterText("Do you accept? Identify yourself, Player.", onDone = { step = 2 })
                            if (step >= 2) {
                                SystemTextField(name, { name = it.take(20) }, "Player name")
                                Text("CHOOSE YOUR HUNTER", style = MaterialTheme.typography.labelSmall, color = Muted)
                                com.example.producitivityapp.ui.components.PortraitGrid(avatar) { avatar = it }
                                Text("You can change it, or use your own photo, in Status later.", style = MaterialTheme.typography.labelSmall, color = Muted)
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    SystemButton(
                                        "Decline",
                                        onClick = { phase = 4 },
                                        accent = Muted,
                                        modifier = Modifier.weight(1f),
                                        playSound = false,
                                    )
                                    SystemButton(
                                        "Accept",
                                        onClick = { phase = 3 },
                                        enabled = name.isNotBlank(),
                                        modifier = Modifier.weight(1.4f),
                                    )
                                }
                                Text(
                                    "Enter a name to accept.",
                                    color = Muted,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.align(Alignment.CenterHorizontally).alpha(if (name.isBlank()) 1f else 0f),
                                )
                            }
                        }
                    }
                }
            }
        }

        if (phase == 3) AwakeningCinematic(name) { onAwaken(name, avatar) }
        if (phase == 4) DeclineCinematic(onDone = onDecline)
    }
}
