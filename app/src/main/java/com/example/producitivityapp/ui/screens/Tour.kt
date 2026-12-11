package com.example.producitivityapp.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.producitivityapp.fx.Haptics
import com.example.producitivityapp.fx.Sfx
import com.example.producitivityapp.fx.SoundFx
import com.example.producitivityapp.ui.components.SystemButton
import com.example.producitivityapp.ui.theme.Glow
import com.example.producitivityapp.ui.theme.Gold
import com.example.producitivityapp.ui.theme.Ice
import com.example.producitivityapp.ui.theme.Muted
import com.example.producitivityapp.ui.theme.Success

/**
 * One step of a guide. [tab] is the page shown behind it. If [action] is set, the player does the
 * thing themselves ([ask] says what) and the guide moves on when it happens; NEXT skips ahead.
 */
data class TourStep(val tab: String, val title: String, val text: String, val action: String? = null, val ask: String = "")

const val TOUR_VERSION = 4

val TOUR = listOf(
    TourStep("today", "Your first quest", "Every task is a quest. Finish one and you grow stronger. You already finished your first: you awakened.", "claim", "Tap the circle to claim it"),
    TourStep("today", "Add anything", "Type it in plain words, like \"gym tomorrow 6pm alarm\". The day, time, rank and alarm are picked out for you.", "add", "Type something above and tap ADD"),
    TourStep("today", "One list", "This is Today: what to do now, then the rest of the day. Tap a circle to finish something; UNDO if you slipped. The full board is next door.", "tab:QUESTS", "Tap QUESTS below"),
    TourStep("dungeons", "Quests", "Swipe a quest right to clear it, left to snooze it until tomorrow. Dailies left open at midnight cost you. Habits share this page.", "habits", "Tap HABITS at the top"),
    TourStep("habits", "Habits", "Build them a day at a time. Miss once and you get a warning; miss twice in a row and it costs you.", "tab:FOCUS", "Tap FOCUS below"),
    TourStep("timers", "Focus", "Pomodoro, timer and stopwatch. Focused quests pay more, and distracting apps stay locked while you work.", "tab:PLAN", "Tap PLAN below"),
    TourStep("schedule", "Plan", "Your calendar, courses and exams. EXAMS plans your study and tracks your marks.", "tab:HUNTER", "Tap HUNTER below"),
    TourStep("more", "Hunter", "You as a player: your Shadow Army, the Sanctuary where your habits grow, the Shop and your Status. ✎ at the top writes a quick note, ⚙ opens Settings.", "tab:TODAY", "Tap TODAY to go home"),
)

/** The Shadow Army guide, shown inside the Shadow Realm the first time it opens after awakening. */
val ARMY_GUIDE = listOf(
    TourStep("ARMY", "Your Shadow Army", "Defeated foes can rise as your shadows. They stand here in formation and boost your EXP, gold, focus and mana while summoned. Your first soldier rose with the army, free."),
    TourStep("ARMY", "Shadow cards", "Every shadow has a card: its power, loyalty and story. Swipe between cards. Heal the injured, name Commanders.", "card", "Tap your first shadow, then close its card"),
    TourStep("ARMY", "Mana", "Max mana is how many shadows you can hold. Current mana keeps the strongest summoned. Clearing every daily pays mana; the army burns some each day.", "tab:AWAITING", "Tap AWAITING"),
    TourStep("AWAITING", "Extraction", "B-rank and harder dungeons, 21-day habits, perfect weeks and weekly bosses leave remains here. Hold ARISE and let go in the gold arc. Two can rise each day, and 20 can serve you.", "tab:FALLEN", "Tap FALLEN"),
    TourStep("FALLEN", "Loyalty & the Fallen", "Neglect wears loyalty down; at zero a shadow dies. Lost battles kill too. The fallen rest here and can return as Soldiers for mana."),
    TourStep("ARMY", "Your first battle", "Miss your dailies and the System sends a boss. A stray has slipped through a rift: drive it off. Nothing is lost or won here.", "fight", "Tap FIGHT"),
    TourStep("ARMY", "The way back", "From any page, tap HUNTER at the bottom, then ARMY, to return here. A gold dot on HUNTER means remains are waiting for ARISE.", "bar"),
    TourStep("ARMY", "Shadow Market", "The Shop sells Mana Crystals, Resupply, Healing Elixirs, Loyalty Tonics and Binding Runes."),
)

/** A soft pulsing frame around the thing the guide is asking for. */
fun Modifier.tourTarget(on: Boolean, color: Color = Gold): Modifier = if (!on) this else composed {
    val p by rememberInfiniteTransition(label = "target").animateFloat(0f, 1f, infiniteRepeatable(tween(650, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "p")
    drawWithContent {
        drawContent()
        drawRect(color.copy(alpha = .10f + .12f * p))
        drawRect(color.copy(alpha = .55f + .45f * p), style = Stroke((1.5f + 1.5f * p).dp.toPx()))
    }
}

/**
 * A guide card at the bottom of the screen; the app stays visible, and usable, behind it. [did] =
 * the step's action has just been done. [lift] keeps the card clear of the bottom bar. [practice] is
 * drawn above the card's buttons.
 */
@Composable
fun TourOverlay(
    step: Int, onNext: () -> Unit, onBack: () -> Unit, onSkip: () -> Unit,
    steps: List<TourStep> = TOUR, accent: Color = Glow, did: Boolean = false, lift: Dp = 0.dp,
    practice: (@Composable (TourStep) -> Unit)? = null,
) {
    val now = steps.getOrNull(step) ?: return
    BackHandler { if (step > 0) onBack() else onSkip() }
    val keyboard = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    Box(
        Modifier.fillMaxSize()
            // While something has to be tapped, touches pass through to the app.
            .then(if (now.action == null) Modifier
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .55f), Color.Black.copy(alpha = .85f))))
                .clickable(remember { MutableInteractionSource() }, null) {} else Modifier),
        contentAlignment = Alignment.BottomCenter,
    ) {
        AnimatedContent(
            step, Modifier.navigationBarsPadding().imePadding().padding(bottom = if (keyboard) 0.dp else lift),
            transitionSpec = { (slideInHorizontally { if (targetState > initialState) it / 3 else -it / 3 } + fadeIn()) togetherWith fadeOut() }, label = "tour",
        ) { i ->
            val st = steps[i]
            Column(
                Modifier.padding(12.dp).fillMaxWidth().background(Color(0xFF060B18)).border(1.dp, accent.copy(alpha = .7f))
                    .clickable(remember { MutableInteractionSource() }, null) {}.padding(14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("[ SYSTEM GUIDE ]", style = MaterialTheme.typography.labelSmall, color = accent, modifier = Modifier.weight(1f))
                    Text("${i + 1}/${steps.size}", style = MaterialTheme.typography.labelSmall, color = Muted)
                }
                Spacer(Modifier.height(6.dp))
                Text(st.title.uppercase(), style = MaterialTheme.typography.titleMedium.copy(shadow = Shadow(accent, blurRadius = 14f)), color = Ice)
                Spacer(Modifier.height(4.dp))
                Text(st.text, style = MaterialTheme.typography.bodyMedium, color = Ice.copy(alpha = .9f))
                if (practice != null) practice(st)
                if (st.action != null) {
                    val pulse by rememberInfiniteTransition(label = "ask").animateFloat(.55f, 1f, infiniteRepeatable(tween(650), RepeatMode.Reverse), label = "p")
                    Text(
                        if (did && i == step) "✓ Done" else "▸ ${st.ask}", style = MaterialTheme.typography.labelLarge, color = if (did && i == step) Success else Gold,
                        modifier = Modifier.padding(top = 8.dp).alpha(if (did && i == step) 1f else pulse),
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("◂ BACK", style = MaterialTheme.typography.labelLarge, color = if (i > 0) accent else Muted.copy(alpha = .3f),
                        modifier = Modifier.clickable(enabled = i > 0) { SoundFx.play(Sfx.CLICK, gain = .6f); onBack() }.padding(end = 10.dp, top = 10.dp, bottom = 10.dp))
                    steps.indices.forEach { d -> Box(Modifier.size(if (d == i) 8.dp else 5.dp).background(if (d <= i) accent else Muted.copy(alpha = .4f))) }
                    Spacer(Modifier.weight(1f))
                    Text("SKIP", style = MaterialTheme.typography.labelLarge, color = Muted,
                        modifier = Modifier.clickable { SoundFx.play(Sfx.PANEL_CLOSE); onSkip() }.padding(10.dp))
                    SystemButton(if (i == steps.lastIndex) "Done" else "Next", { SoundFx.play(Sfx.CLICK); onNext() }, accent = if (st.action == null) accent else Muted, playSound = false)
                }
            }
        }
    }
}

/** The very first quest: a real-looking row with a circle to tap. */
@Composable
fun FirstQuestRow(claimed: Boolean, onClaim: () -> Unit) {
    var tapped by remember { mutableStateOf(false) }
    val done = claimed || tapped
    Row(
        Modifier.padding(top = 10.dp).fillMaxWidth().background(Gold.copy(alpha = .07f)).border(1.dp, Gold.copy(alpha = .5f)).tourTarget(!done)
            .clickable(enabled = !done) { tapped = true; SoundFx.play(Sfx.SHING); Haptics.impact(); onClaim() }.padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(26.dp).border(2.dp, if (done) Success else Gold, CircleShape).background(if (done) Success.copy(alpha = .25f) else Color.Transparent, CircleShape), contentAlignment = Alignment.Center) {
            if (done) Text("✓", style = MaterialTheme.typography.labelLarge, color = Success)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("Awaken as a hunter", style = MaterialTheme.typography.titleMedium, color = Ice)
            Text("First quest · install Ascend", style = MaterialTheme.typography.labelSmall, color = Muted)
        }
        Text("E-RANK", style = MaterialTheme.typography.labelSmall, color = Gold)
    }
}
