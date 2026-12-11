package com.example.producitivityapp.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.producitivityapp.data.Difficulty
import com.example.producitivityapp.data.Stat
import com.example.producitivityapp.data.SystemMessage
import com.example.producitivityapp.ui.components.SystemDialog
import com.example.producitivityapp.ui.theme.Danger
import com.example.producitivityapp.ui.theme.Glow
import com.example.producitivityapp.ui.theme.Gold
import com.example.producitivityapp.ui.theme.Ice
import com.example.producitivityapp.ui.theme.Muted
import com.example.producitivityapp.ui.theme.Success
import com.example.producitivityapp.ui.theme.Violet

@Composable
fun SystemTextField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    keyboardType: KeyboardType = KeyboardType.Text,
    /** Above 1, a box for pasting many lines. */
    minLines: Int = 1,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label.uppercase(), style = MaterialTheme.typography.labelSmall) },
        singleLine = minLines <= 1,
        minLines = minLines,
        maxLines = if (minLines <= 1) 1 else 14,
        shape = RectangleShape,
        // The keyboard starts on a capital letter, like a new line in a message (the text itself isn't changed).
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboardType,
            capitalization = if (keyboardType == KeyboardType.Text) androidx.compose.ui.text.input.KeyboardCapitalization.Sentences
            else androidx.compose.ui.text.input.KeyboardCapitalization.None,
        ),
        textStyle = MaterialTheme.typography.bodyLarge,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Glow,
            unfocusedBorderColor = Glow.copy(alpha = 0.4f),
            focusedLabelColor = Glow,
            unfocusedLabelColor = Muted,
            cursorColor = Glow,
            focusedTextColor = Ice,
            unfocusedTextColor = Ice,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
internal fun <T> ChoiceRow(options: List<T>, selected: T, label: (T) -> String, color: (T) -> Color, onSelect: (T) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { o ->
            val c = color(o)
            val isSel = o == selected
            Box(
                Modifier
                    .weight(1f)
                    .border(1.dp, if (isSel) c else c.copy(alpha = 0.3f))
                    .background(if (isSel) c.copy(alpha = 0.18f) else Color.Transparent)
                    .clickable { onSelect(o) }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label(o), color = if (isSel) Ice else Muted, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/**
 * Edit Raid: change a dungeon's details, revert a mistaken clear, or close the gate.
 * Cleared dungeons lock rank, stat and type, because their rewards were already paid.
 */
@Composable
fun EditRaidDialog(
    quest: com.example.producitivityapp.data.Quest,
    onDismiss: () -> Unit,
    onSave: (String, Stat, Difficulty, Boolean) -> Unit,
    onRevert: () -> Unit,
    onDelete: () -> Unit,
) {
    var title by remember { mutableStateOf(quest.title) }
    var stat by remember { mutableStateOf(quest.stat) }
    var difficulty by remember { mutableStateOf(quest.difficulty) }
    var daily by remember { mutableStateOf(quest.daily) }
    var confirmRevert by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val locked = quest.done

    SystemDialog(
        title = "Edit Raid",
        accent = if (locked) Success else Glow,
        onDismiss = onDismiss,
        confirmText = "Save",
        dismissText = "Cancel",
        confirmEnabled = title.isNotBlank(),
        onConfirm = { onSave(title, stat, difficulty, daily); onDismiss() },
    ) {
        if (locked) {
            Text(
                "STATUS: CLEARED  ·  +${quest.difficulty.xp} EXP  ·  +${quest.difficulty.gold} G paid",
                style = MaterialTheme.typography.labelSmall, color = Success,
            )
            Spacer(Modifier.height(10.dp))
        }
        SystemTextField(title, { title = it.take(60) }, "Task / Objective")
        Spacer(Modifier.height(14.dp))
        Column {
            Text("GATE RANK", style = MaterialTheme.typography.labelSmall, color = Muted)
            Spacer(Modifier.height(6.dp))
            ChoiceRow(Difficulty.entries, difficulty, { it.name }, { if (locked) Muted else gradeColor(it) }) { if (!locked) difficulty = it }
            Spacer(Modifier.height(14.dp))
            Text("TRAINS", style = MaterialTheme.typography.labelSmall, color = Muted)
            Spacer(Modifier.height(6.dp))
            ChoiceRow(Stat.entries, stat, { it.label }, { if (locked) Muted else Violet }) { if (!locked) stat = it }
            Spacer(Modifier.height(14.dp))
            Text("TYPE", style = MaterialTheme.typography.labelSmall, color = Muted)
            Spacer(Modifier.height(6.dp))
            ChoiceRow(listOf(false, true), daily, { if (it) "Daily" else "One-time" }, { if (locked) Muted else Glow }) { if (!locked) daily = it }
        }
        if (locked) {
            Text(
                "Revert the clear to change rank, stat or type.",
                style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 6.dp),
            )
            Spacer(Modifier.height(12.dp))
            com.example.producitivityapp.ui.components.SystemButton(
                if (confirmRevert) "Tap again: take back rewards" else "↺ Revert clear",
                {
                    if (confirmRevert) { onRevert(); onDismiss() } else confirmRevert = true
                },
                Modifier.fillMaxWidth(), accent = Gold,
            )
            if (confirmRevert) {
                Text(
                    "Removes the EXP, gold and stat training this raid gave" +
                        (if (quest.daily) ", plus today's daily bonus if it was paid." else "."),
                    style = MaterialTheme.typography.labelSmall, color = Gold, modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        com.example.producitivityapp.ui.components.SystemButton(
            if (confirmDelete) "Tap again to close gate" else "Close gate",
            { if (confirmDelete) { onDelete(); onDismiss() } else confirmDelete = true },
            Modifier.fillMaxWidth(), accent = Danger,
        )
    }
}

@Composable
fun AddQuestDialog(
    onDismiss: () -> Unit,
    onCreate: (String, Stat, Difficulty, Boolean) -> Unit,
    dialogTitle: String = "Gate Detected",
    confirmText: String = "Open Gate",
    initialTitle: String = "",
    initialStat: Stat = Stat.INT,
    initialDifficulty: Difficulty = Difficulty.D,
) {
    var title by remember { mutableStateOf(initialTitle) }
    var stat by remember { mutableStateOf(initialStat) }
    var difficulty by remember { mutableStateOf(initialDifficulty) }
    var daily by remember { mutableStateOf(false) }

    SystemDialog(
        title = dialogTitle,
        onDismiss = onDismiss,
        confirmText = confirmText,
        dismissText = "Cancel",
        confirmEnabled = title.isNotBlank(),
        onConfirm = { onCreate(title, stat, difficulty, daily); onDismiss() },
    ) {
        SystemTextField(title, { title = it.take(60) }, "Task / Objective")
        Spacer(Modifier.height(14.dp))
        Text("GATE RANK", style = MaterialTheme.typography.labelSmall, color = Muted)
        Spacer(Modifier.height(6.dp))
        ChoiceRow(Difficulty.entries, difficulty, { it.name }, ::gradeColor) { difficulty = it }
        Text(
            "+${difficulty.xp} EXP · +${difficulty.gold} G",
            style = MaterialTheme.typography.labelSmall,
            color = Muted,
            modifier = Modifier.padding(top = 4.dp),
        )
        Spacer(Modifier.height(14.dp))
        Text("TRAINS", style = MaterialTheme.typography.labelSmall, color = Muted)
        Spacer(Modifier.height(6.dp))
        ChoiceRow(Stat.entries, stat, { it.label }, { Violet }) { stat = it }
        Spacer(Modifier.height(14.dp))
        Text("TYPE", style = MaterialTheme.typography.labelSmall, color = Muted)
        Spacer(Modifier.height(6.dp))
        ChoiceRow(listOf(false, true), daily, { if (it) "Daily" else "One-time" }, { Glow }) { daily = it }
        if (daily) {
            Text(
                "Daily dungeons respawn at midnight. Leaving one unraided triggers a penalty.",
                style = MaterialTheme.typography.labelSmall,
                color = Danger,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

@Composable
fun AddRewardDialog(
    onDismiss: () -> Unit,
    onCreate: (String, Int, Int, com.example.producitivityapp.data.GuardedApp, Stat?, Int) -> Unit,
    /** Editing an existing reward instead of creating one. */
    initial: com.example.producitivityapp.data.Reward? = null,
) {
    var youtube by remember { mutableStateOf(initial?.isPass == true) } // true = an app-time pass
    var passApp by remember { mutableStateOf(initial?.passApp ?: com.example.producitivityapp.data.GuardedApp.YOUTUBE) }
    var penStat by remember { mutableStateOf(initial?.penaltyStat) }
    var penPts by remember { mutableStateOf(initial?.penaltyPoints?.takeIf { it > 0 } ?: 1) }
    var title by remember { mutableStateOf(initial?.title ?: "") }
    var cost by remember { mutableStateOf((initial?.cost ?: 50).toString()) }
    var minutes by remember { mutableStateOf(initial?.passMinutes?.takeIf { it > 0 } ?: 15) }
    val costValue = cost.toIntOrNull()
    val finalTitle = if (youtube) title.ifBlank { "$minutes min of ${passApp.label}" } else title

    SystemDialog(
        title = if (initial == null) "New Reward" else "Edit Reward",
        accent = Gold,
        onDismiss = onDismiss,
        confirmText = if (initial == null) "Add" else "Save",
        dismissText = "Cancel",
        confirmEnabled = finalTitle.isNotBlank() && costValue != null && costValue > 0,
        onConfirm = { onCreate(finalTitle, costValue ?: 0, if (youtube) minutes else 0, passApp, penStat, if (penStat == null) 0 else penPts); onDismiss() },
    ) {
        Text("KIND", style = MaterialTheme.typography.labelSmall, color = Muted)
        Spacer(Modifier.height(6.dp))
        ChoiceRow(listOf(false, true), youtube, { if (it) "App time" else "Anything" }, { if (it) Danger else Gold }) {
            youtube = it
            if (it && cost == "50") cost = (minutes * 2).toString()
        }
        Spacer(Modifier.height(12.dp))
        if (youtube) {
            Text("APP", style = MaterialTheme.typography.labelSmall, color = Muted)
            Spacer(Modifier.height(6.dp))
            val apps = com.example.producitivityapp.data.GuardedApp.entries
            ChoiceRow(apps.take(3), passApp, { it.label }, { Color(it.argb) }) { passApp = it }
            Spacer(Modifier.height(6.dp))
            ChoiceRow(apps.drop(3), passApp, { it.label }, { Color(it.argb) }) { passApp = it }
            Spacer(Modifier.height(12.dp))
            Text("MINUTES OF ${passApp.label.uppercase()}", style = MaterialTheme.typography.labelSmall, color = Muted)
            Spacer(Modifier.height(6.dp))
            ChoiceRow(listOf(5, 10, 15, 30, 60), minutes, { "$it" }, { Color(passApp.argb) }) {
                if (cost == (minutes * 2).toString()) cost = (it * 2).toString()
                minutes = it
            }
            Text(
                "Unlocks ${passApp.label} for this much screen time. When it runs out, the System closes ${passApp.label} and keeps it locked until you buy more.",
                style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 6.dp),
            )
            Spacer(Modifier.height(10.dp))
        }
        SystemTextField(title, { title = it.take(40) }, if (youtube) "Name (optional)" else "Reward")
        Spacer(Modifier.height(10.dp))
        SystemTextField(cost, { cost = it.filter(Char::isDigit).take(5) }, "Cost (gold)", KeyboardType.Number)
        Spacer(Modifier.height(12.dp))
        Text("SIDE EFFECT (e.g. junk food drains VIT)", style = MaterialTheme.typography.labelSmall, color = Muted)
        Spacer(Modifier.height(6.dp))
        ChoiceRow(listOf<Stat?>(null) + Stat.entries, penStat, { it?.label ?: "None" }, { if (it == null) Muted else Danger }) { penStat = it }
        if (penStat != null) {
            Spacer(Modifier.height(6.dp))
            ChoiceRow(listOf(1, 2, 3), penPts, { "-$it ${penStat!!.label}" }, { Danger }) { penPts = it }
            Text(
                "Buying it removes $penPts ${penStat!!.full} point${if (penPts == 1) "" else "s"} (trained points first, never below the base).",
                style = MaterialTheme.typography.labelSmall, color = Danger, modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}
