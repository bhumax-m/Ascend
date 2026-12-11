package com.example.producitivityapp.guard

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.Animatable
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.producitivityapp.MainActivity
import com.example.producitivityapp.fx.Haptics
import com.example.producitivityapp.fx.Sfx
import com.example.producitivityapp.fx.SoundFx
import com.example.producitivityapp.ui.components.SystemBackground
import com.example.producitivityapp.ui.components.SystemButton
import com.example.producitivityapp.ui.theme.Danger
import com.example.producitivityapp.ui.theme.Gold
import com.example.producitivityapp.ui.theme.Ice
import com.example.producitivityapp.ui.theme.Muted
import com.example.producitivityapp.ui.theme.ProducitivityAppTheme

/** Shown over YouTube when the lock closes it. */
class BlockActivity : ComponentActivity() {
    companion object {
        const val EXTRA_EXPIRED = "expired"
        const val EXTRA_APP = "app"
        const val EXTRA_FOCUS = "focus"
        const val EXTRA_ADULT = "adult"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val expired = intent.getBooleanExtra(EXTRA_EXPIRED, false)
        val focus = intent.getBooleanExtra(EXTRA_FOCUS, false)
        val appName = runCatching { com.example.producitivityapp.data.GuardedApp.valueOf(intent.getStringExtra(EXTRA_APP) ?: "") }
            .getOrDefault(com.example.producitivityapp.data.GuardedApp.YOUTUBE).label
        setContent {
            ProducitivityAppTheme {
                SystemBackground {
                    BackHandler { goHome() }
                    Sealed(expired, focus, appName, onShop = ::openShop, onLeave = ::goHome, adult = intent.getBooleanExtra(EXTRA_ADULT, false))
                }
            }
        }
    }

    private fun goHome() {
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    private fun openShop() {
        startActivity(
            Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, "shop")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        )
        finish()
    }
}

@Composable
private fun Sealed(expired: Boolean, focus: Boolean, appName: String, onShop: () -> Unit, onLeave: () -> Unit, adult: Boolean = false) {
    val appear = remember { Animatable(0f) }
    val pulse by rememberInfiniteTransition(label = "seal").animateFloat(
        .4f, 1f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse), label = "p"
    )
    LaunchedEffect(Unit) {
        SoundFx.play(Sfx.SEAL)
        Haptics.heavy()
        appear.animateTo(1f, tween(700))
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension * .38f
            // a sealed gate: crossed bars inside a ring
            drawCircle(Danger.copy(alpha = .35f * pulse * appear.value), r, style = Stroke(10.dp.toPx()))
            drawCircle(Danger.copy(alpha = .8f * appear.value), r, style = Stroke(2.dp.toPx()))
            val d = r * .62f
            drawLine(Danger.copy(alpha = .5f * appear.value), Offset(center.x - d, center.y - d), Offset(center.x + d, center.y + d), 3.dp.toPx())
            drawLine(Danger.copy(alpha = .5f * appear.value), Offset(center.x + d, center.y - d), Offset(center.x - d, center.y + d), 3.dp.toPx())
        }
        Column(
            Modifier.fillMaxWidth().padding(32.dp).alpha(appear.value),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text("[ SYSTEM ]", style = MaterialTheme.typography.labelLarge, color = Danger)
            Spacer(Modifier.height(12.dp))
            Text(
                when { adult -> "FORBIDDEN GATE"; focus -> "FOCUS LOCK"; else -> "GATE SEALED" },
                style = MaterialTheme.typography.headlineMedium.copy(fontSize = 34.sp, shadow = Shadow(Danger, blurRadius = 30f)),
                color = Ice,
            )
            Spacer(Modifier.height(14.dp))
            Text(
                when {
                    adult -> "That site is sealed by the System.\nClose the tab. A hunter guards their focus."
                    focus -> "You are in a focus session.\n$appName stays shut until it ends."
                    expired -> "Your $appName time is spent.\nThe System has closed the gate."
                    else -> "$appName is locked.\nEarn gold and buy $appName time in the Shop to enter."
                },
                style = MaterialTheme.typography.bodyLarge, color = Muted, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(32.dp))
            if (!adult) {
                SystemButton("Open Shop", onShop, Modifier.fillMaxWidth(), accent = Gold)
                Spacer(Modifier.height(10.dp))
            }
            SystemButton("Return to the dungeon", onLeave, Modifier.fillMaxWidth(), accent = Danger)
        }
    }
}
