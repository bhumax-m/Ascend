package com.example.producitivityapp.ui.screens

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.producitivityapp.data.Backup
import com.example.producitivityapp.fx.Sfx
import com.example.producitivityapp.fx.SoundFx
import com.example.producitivityapp.guard.AppGuard
import com.example.producitivityapp.ui.components.SystemButton
import com.example.producitivityapp.ui.components.SystemDialog
import com.example.producitivityapp.ui.components.SystemPanel
import com.example.producitivityapp.ui.theme.Danger
import com.example.producitivityapp.ui.theme.Glow
import com.example.producitivityapp.ui.theme.Gold
import com.example.producitivityapp.ui.theme.Ice
import com.example.producitivityapp.ui.theme.Muted
import com.example.producitivityapp.ui.theme.Success

private class SetupItem(val label: String, val why: String, val ok: Boolean, val fix: () -> Unit)

private fun open(ctx: Context, vararg intents: Intent) {
    for (i in intents) if (runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
}

/** Everything the phone must allow for reminders, alarms and the app lock to work, with one-tap fixes. */
@Composable
internal fun PhoneSetupPanel(permTick: Int, onAskNotifications: () -> Unit) {
    val ctx = LocalContext.current
    val pkg = Uri.parse("package:${ctx.packageName}")
    val items = remember(permTick) {
        listOf(
            SetupItem(
                "Notifications", "Reminders, timers and System messages",
                Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED,
            ) {
                if (Build.VERSION.SDK_INT >= 33) onAskNotifications()
                else open(ctx, Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName))
            },
            SetupItem(
                "Alarms & reminders", "Alarms ring on the exact minute",
                Build.VERSION.SDK_INT < 31 || ctx.getSystemService(AlarmManager::class.java).canScheduleExactAlarms(),
            ) { if (Build.VERSION.SDK_INT >= 31) open(ctx, Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pkg)) },
            SetupItem(
                "Full-screen alarms", "Alarms show over the lock screen",
                Build.VERSION.SDK_INT < 34 || ctx.getSystemService(NotificationManager::class.java).canUseFullScreenIntent(),
            ) { if (Build.VERSION.SDK_INT >= 34) open(ctx, Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, pkg)) },
            SetupItem(
                "Battery: unrestricted", "Stops the phone killing reminders and the lock",
                ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName),
            ) {
                @Suppress("BatteryLife")
                open(ctx, Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkg), Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            },
            SetupItem("App lock service", "Closes apps when a pass runs out, blocks Shorts", AppGuard.serviceEnabled(ctx)) {
                open(ctx, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            },
            SetupItem("Usage access", "Measures app time exactly", AppGuard.hasUsageAccess(ctx)) {
                open(ctx, Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            },
        )
    }
    val ready = items.count { it.ok }
    SystemPanel(Modifier.fillMaxWidth(), title = "Phone Setup", accent = if (ready == items.size) Success else Gold, appearDelayMs = 60) {
        Text(
            if (ready == items.size) "All $ready ready. Everything will fire on time." else "$ready of ${items.size} ready. Tap FIX on each red line.",
            style = MaterialTheme.typography.labelLarge, color = if (ready == items.size) Success else Gold,
        )
        Spacer(Modifier.height(6.dp))
        items.forEach { item ->
            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (item.ok) "✓" else "✕", color = if (item.ok) Success else Danger, modifier = Modifier.width(22.dp))
                androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
                    Text(item.label.uppercase(), style = MaterialTheme.typography.labelLarge, color = if (item.ok) Ice else Danger)
                    if (!item.ok) Text(item.why, style = MaterialTheme.typography.labelSmall, color = Muted)
                }
                if (!item.ok) Text(
                    "FIX", style = MaterialTheme.typography.labelLarge, color = Glow,
                    modifier = Modifier.clickable { SoundFx.play(Sfx.CLICK, gain = .6f); item.fix() }.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }
        if (!items[4].ok) Text(
            "If Android says the lock setting is restricted: App info → ⋮ → Allow restricted settings, then try again.",
            style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/**
 * The one place for backups, shown in Settings and at the top of the developer panel: an automatic
 * copy in Downloads/Ascend (survives uninstalling), a "back up now" button, and restore from a file.
 * While test changes are being played on, it also brings the real save back.
 */
@Composable
internal fun DataPanel(today: Long) {
    val ctx = LocalContext.current
    var message by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<String?>(null) }
    var auto by remember { mutableStateOf(Backup.autoEnabled(ctx)) }
    var lastAt by remember { mutableLongStateOf(Backup.lastAt(ctx)) }
    // Android 9 has no shared Downloads access without extra permissions: save through the file picker.
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        message = runCatching {
            ctx.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(Backup.export(ctx).toByteArray()) }
            SoundFx.play(Sfx.STAT_UP)
            "Saved."
        }.getOrElse { "Couldn't save: ${it.message}" }
    }
    val loader = rememberLauncherForActivityResult(Backup.Picker()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        pending = runCatching { ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() } }
            .getOrElse { message = "Couldn't open that file."; null }
    }
    val testSince by Backup.testSince.collectAsState()
    var confirmEnd by remember { mutableStateOf<Boolean?>(null) }
    fun at(ms: Long) = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date(ms))
    SystemPanel(Modifier.fillMaxWidth(), title = "Your Save", accent = if (testSince > 0) Gold else Glow, appearDelayMs = 320) {
        if (testSince > 0) {
            Text("TEST SESSION since ${at(testSince)}", style = MaterialTheme.typography.labelLarge, color = Gold)
            Text("Your real save from just before it is kept safe, and the automatic copy is on hold so test changes can't replace it.",
                style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 2.dp, bottom = 8.dp))
            Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                SystemButton(if (confirmEnd == false) "Tap again" else "Back to real save", {
                    if (confirmEnd == false) { val e = Backup.endTest(ctx, keep = false); if (e == null) Backup.restart(ctx) else message = e } else confirmEnd = false
                }, Modifier.weight(1f), accent = Danger)
                SystemButton(if (confirmEnd == true) "Tap again" else "Keep test changes", {
                    if (confirmEnd == true) { Backup.endTest(ctx, keep = true); confirmEnd = null; message = "Test ended. Automatic copies are on again." } else confirmEnd = true
                }, Modifier.weight(1f), accent = Gold)
            }
            Spacer(Modifier.height(10.dp))
        }
        Text(
            if (Backup.autoSupported)
                "Everything (level, quests, habits, history, army, settings, photo) is copied to ${Backup.FOLDER}/${Backup.AUTO_FILE} " +
                    "whenever you leave the app. The copy stays even if the app is uninstalled. After a reinstall, tap Restore and pick the newest file."
            else "Back up everything (level, quests, habits, history, army, settings, photo) to one file, and restore it after a reinstall.",
            style = MaterialTheme.typography.labelSmall, color = Muted,
        )
        if (Backup.autoSupported) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (!auto) "Automatic copy is off."
                    else if (testSince > 0) "Automatic copy: on hold"
                    else if (lastAt > 0) "Last copy: ${at(lastAt)}"
                    else "No copy yet.",
                    style = MaterialTheme.typography.labelLarge, color = if (auto) Ice else Danger, modifier = Modifier.weight(1f),
                )
                Text(
                    if (auto) "TURN OFF" else "TURN ON", style = MaterialTheme.typography.labelLarge, color = Glow,
                    modifier = Modifier.clickable { SoundFx.play(Sfx.CLICK, gain = .6f); auto = !auto; Backup.setAutoEnabled(ctx, auto) }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
            SystemButton("Back up now", {
                if (!Backup.autoSupported) saver.launch(Backup.fileName(today))
                else {
                    val err = Backup.saveToDownloads(ctx)
                    lastAt = Backup.lastAt(ctx)
                    if (err == null) SoundFx.play(Sfx.STAT_UP)
                    message = err ?: (if (testSince > 0) "Your real save is in " else "Saved to ") + "${Backup.FOLDER}/${Backup.AUTO_FILE}."
                }
            }, Modifier.weight(1f))
            SystemButton("Restore", { loader.launch(arrayOf("*/*")) }, Modifier.weight(1f), accent = Gold)
        }
        message?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = Ice, modifier = Modifier.padding(top = 6.dp)) }
    }

    pending?.let { json ->
        SystemDialog(
            title = "Restore this save?", onDismiss = { pending = null }, accent = Danger,
            confirmText = "Replace everything", dismissText = "Cancel",
            onConfirm = {
                val error = Backup.restore(ctx, json)
                pending = null
                if (error == null) Backup.restart(ctx) else message = error
            },
        ) {
            Text("Everything in the app now is replaced by the backup. The app restarts afterwards.",
                style = MaterialTheme.typography.bodyLarge, color = Ice)
        }
    }
}
