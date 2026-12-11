package com.example.producitivityapp

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.example.producitivityapp.data.Note
import com.example.producitivityapp.data.NotesRepo
import com.example.producitivityapp.fx.Haptics
import com.example.producitivityapp.fx.Sfx
import com.example.producitivityapp.fx.SoundFx
import com.example.producitivityapp.ui.components.SystemButton
import com.example.producitivityapp.ui.theme.Glow
import com.example.producitivityapp.ui.theme.Ice
import com.example.producitivityapp.ui.theme.Muted
import com.example.producitivityapp.ui.theme.ProducitivityAppTheme
import kotlinx.coroutines.delay

/**
 * A note in one go: a box, the keyboard already up. Closing it any way (back, tapping outside, Save)
 * keeps what was typed; only DISCARD throws it away.
 */
@Composable
fun QuickNoteSheet(onClose: (saved: Boolean) -> Unit, onAllNotes: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(150); runCatching { focus.requestFocus() } }
    fun keep(): Boolean {
        if (text.isBlank()) return false
        NotesRepo.upsert(Note(NotesRepo.newId(), "", text.trim()))
        SoundFx.play(Sfx.STAT_UP, gain = .6f); Haptics.tick()
        return true
    }
    BackHandler { onClose(keep()) }
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = .55f)).clickable(remember { MutableInteractionSource() }, null) { onClose(keep()) },
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().imePadding().background(Color(0xFF0B1730)).border(1.dp, Glow.copy(alpha = .6f))
                .clickable(remember { MutableInteractionSource() }, null) {}.padding(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("✎ QUICK NOTE", style = MaterialTheme.typography.labelLarge, color = Glow, modifier = Modifier.weight(1f))
                Text("ALL NOTES ▸", style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.clickable { keep(); onAllNotes() }.padding(8.dp))
            }
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = text, onValueChange = { text = it.take(20_000) }, minLines = 3, maxLines = 8, shape = RectangleShape,
                placeholder = { Text("What's on your mind?", color = Muted) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                textStyle = MaterialTheme.typography.bodyLarge,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Glow, unfocusedBorderColor = Glow.copy(alpha = .4f), cursorColor = Glow, focusedTextColor = Ice, unfocusedTextColor = Ice,
                ),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SystemButton("Discard", { onClose(false) }, Modifier.weight(1f), accent = Muted)
                SystemButton("Save", { onClose(keep()) }, Modifier.weight(1.6f), enabled = text.isNotBlank(), playSound = false)
            }
        }
    }
}

/** The quick-note box on its own, over whatever is on screen: from the widget or the app icon's long-press menu. */
class QuickNoteActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ProducitivityAppTheme {
                QuickNoteSheet(
                    onClose = { saved -> if (saved) Toast.makeText(this, "Note saved", Toast.LENGTH_SHORT).show(); finish() },
                    onAllNotes = {
                        startActivity(Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, "notes").putExtra(MainActivity.EXTRA_QUIET, true)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP))
                        finish()
                    },
                )
            }
        }
    }

    companion object {
        fun intent(ctx: Context): Intent = Intent(ctx, QuickNoteActivity::class.java).setAction(Intent.ACTION_VIEW)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

        /** Puts "Quick note" in the app icon's long-press menu. Repeated on each open, as the rank icon changes the launcher entry. */
        fun publishShortcut(ctx: Context) {
            runCatching {
                ctx.getSystemService(ShortcutManager::class.java)?.dynamicShortcuts = listOf(
                    ShortcutInfo.Builder(ctx, "note").setShortLabel("Quick note").setLongLabel("Write a quick note")
                        .setIcon(Icon.createWithResource(ctx, R.drawable.ic_shortcut_note)).setIntent(intent(ctx)).build(),
                )
            }
        }
    }
}
