package com.example.producitivityapp.ui.screens

import android.Manifest
import android.app.AlarmManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.runtime.collectAsState
import com.example.producitivityapp.data.Player
import com.example.producitivityapp.guard.AppGuard
import com.example.producitivityapp.fx.Haptics
import com.example.producitivityapp.fx.Sfx
import com.example.producitivityapp.fx.SoundFx
import com.example.producitivityapp.ui.components.Avatar
import com.example.producitivityapp.ui.components.AvatarPicker
import com.example.producitivityapp.ui.components.SystemButton
import com.example.producitivityapp.ui.components.SystemDialog
import com.example.producitivityapp.ui.components.SystemPanel
import com.example.producitivityapp.ui.theme.Danger
import com.example.producitivityapp.ui.theme.Glow
import com.example.producitivityapp.ui.theme.Gold
import com.example.producitivityapp.ui.theme.Ice
import com.example.producitivityapp.ui.theme.Muted
import com.example.producitivityapp.ui.theme.Success
import com.example.producitivityapp.ui.theme.Violet

private enum class SettingsGroup(val label: String) { DAILY("DAILY"), FOCUS("FOCUS"), SOUND("SOUND"), PHONE("PHONE") }

@Composable
fun SettingsScreen(
    quotesEnabled: Boolean,
    onBack: () -> Unit,
    onQuotesEnabled: (Boolean) -> Unit,
    onShowQuote: () -> Unit,
    nudgesEnabled: Boolean,
    onNudgesEnabled: (Boolean) -> Unit,
    vacation: com.example.producitivityapp.data.Vacation?,
    today: Long,
    onStartVacation: (Long, Long, Boolean) -> Unit,
    onEndVacation: () -> Unit,
    onReplayTour: () -> Unit,
) {
    BackHandler { SoundFx.play(Sfx.PANEL_CLOSE); onBack() }
    val context = LocalContext.current
    val ytVersion by AppGuard.version.collectAsState()
    var sound by remember { mutableStateOf(SoundFx.enabled) }
    var volume by remember { mutableFloatStateOf(SoundFx.volume) }
    var haptics by remember { mutableStateOf(Haptics.enabled) }

    // Re-check permission states whenever we come back from the system settings app.
    var permTick by remember { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    androidx.compose.runtime.DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) permTick++ }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    val notifGranted = remember(permTick) {
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }
    val exactGranted = remember(permTick) {
        Build.VERSION.SDK_INT < 31 || context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permTick++ }

    var group by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(SettingsGroup.DAILY) }
    LaunchedEffect(Unit) { SoundFx.play(Sfx.SYSTEM_OPEN, gain = .45f) }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "◂ BACK",
                style = MaterialTheme.typography.labelLarge, color = Glow,
                modifier = Modifier.clickable { SoundFx.play(Sfx.PANEL_CLOSE); onBack() }.padding(8.dp),
            )
            Spacer(Modifier.weight(1f))
            Text(
                "SETTINGS",
                style = MaterialTheme.typography.headlineMedium.copy(shadow = Shadow(Glow, blurRadius = 20f)),
                color = Glow,
            )
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.width(72.dp))
        }

        // Four short pages instead of one long one.
        com.example.producitivityapp.ui.components.Segmented(
            SettingsGroup.entries.map { it.label }, group.ordinal, { group = SettingsGroup.entries[it] }, Modifier.padding(horizontal = 16.dp),
        )
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            if (group == SettingsGroup.PHONE) PhoneSetupPanel(permTick) { if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }

            if (group == SettingsGroup.SOUND) SystemPanel(Modifier.fillMaxWidth(), title = "Sound & Haptics", appearDelayMs = 100) {
                ToggleRow("Sound effects", sound) {
                    sound = it
                    SoundFx.enabled = it
                    softTick(it)
                }
                VolumeRow("EFFECTS", volume, sound, { volume = it; SoundFx.volume = it }) { SoundFx.play(Sfx.CLICK) }
                Spacer(Modifier.height(6.dp))
                val bgMusic by com.example.producitivityapp.prefs.UserPrefs.bgMusic.collectAsState()
                val musicVol by com.example.producitivityapp.prefs.UserPrefs.musicVolume.collectAsState()
                ToggleRow("Background music", bgMusic) {
                    com.example.producitivityapp.prefs.UserPrefs.setBgMusic(it)
                    softTick(it)
                }
                VolumeRow("MUSIC", musicVol, true, { com.example.producitivityapp.prefs.UserPrefs.setMusicVolume(it) }) {}
                if (bgMusic) {
                    Text("Calm piano pieces drift in and out with quiet gaps between them, mixed far below everything else. " +
                        "It stays silent if your own music is already playing.",
                        style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 4.dp))
                }
                Spacer(Modifier.height(6.dp))
                ToggleRow("Vibration", haptics) {
                    haptics = it
                    Haptics.enabled = it
                    softTick(it)
                    if (it) Haptics.impact()
                }
                val full by com.example.producitivityapp.prefs.UserPrefs.fullCinematics.collectAsState()
                ToggleRow("Full cinematics for every reward", full) {
                    com.example.producitivityapp.prefs.UserPrefs.setFullCinematics(it)
                    softTick(it)
                }
                Text(
                    if (full) "Every clear plays its full scene." else "Routine clears, check-ins and purchases show a quick banner. Level-ups, rank-ups, penalties and reports still play in full.",
                    style = MaterialTheme.typography.labelSmall, color = Muted,
                )
                Spacer(Modifier.height(8.dp))
                SystemButton("Test sound", { SoundFx.play(Sfx.DUNGEON_CLEAR_HIGH); Haptics.heavy() }, Modifier.fillMaxWidth(), playSound = false)
            }

            if (group == SettingsGroup.DAILY) VacationPanel(vacation, today, onStartVacation, onEndVacation)

            if (group == SettingsGroup.PHONE) DataPanel(today)

            if (group == SettingsGroup.DAILY) SystemPanel(Modifier.fillMaxWidth(), title = "System Messages", appearDelayMs = 200) {
                ToggleRow("Motivational quote at startup", quotesEnabled) {
                    onQuotesEnabled(it)
                    softTick(it)
                }
                val checkIn by com.example.producitivityapp.prefs.UserPrefs.checkIn.collectAsState()
                ToggleRow("Evening check-in: how did today feel?", checkIn) {
                    com.example.producitivityapp.prefs.UserPrefs.setCheckIn(it)
                    softTick(it)
                }
                Text("Asks from ${com.example.producitivityapp.prefs.UserPrefs.clock(com.example.producitivityapp.data.CheckIn.EVENING_HOUR * 60)}. " +
                    "Skip it and you're asked about yesterday the next morning. Your entries live in Notes → Journal.",
                    style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(bottom = 6.dp))
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SystemButton("Show one now", onShowQuote, Modifier.weight(1f), accent = Violet)
                    SystemButton("Replay the tour", onReplayTour, Modifier.weight(1f))
                }
            }

            if (group == SettingsGroup.DAILY) SystemPanel(Modifier.fillMaxWidth(), title = "Calendar", accent = Violet, appearDelayMs = 220) {
                val weekStart by com.example.producitivityapp.prefs.UserPrefs.weekStart.collectAsState()
                Text("WEEK STARTS ON", style = MaterialTheme.typography.labelSmall, color = Muted)
                Spacer(Modifier.height(6.dp))
                ChoiceRow((1..7).toList(), weekStart, { dayShort(it).take(2) }, { Violet }) {
                    SoundFx.play(Sfx.CLICK, gain = .6f)
                    com.example.producitivityapp.prefs.UserPrefs.setWeekStart(it)
                }
                Text("Used by the calendar, weekly habits and the weekly report. Reports live on the Status page.",
                    style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 6.dp, bottom = 8.dp))
                val clock12 by com.example.producitivityapp.prefs.UserPrefs.clock12h.collectAsState()
                ToggleRow("12-hour clock (2:30 PM)", clock12) {
                    com.example.producitivityapp.prefs.UserPrefs.setClock12h(it)
                    softTick(it)
                }
            }

            if (group == SettingsGroup.FOCUS) SystemPanel(Modifier.fillMaxWidth(), title = "Discipline", accent = Gold, appearDelayMs = 240) {
                val focusLock by com.example.producitivityapp.prefs.UserPrefs.focusLock.collectAsState()
                val cleanHours by com.example.producitivityapp.prefs.UserPrefs.cleanHours.collectAsState()
                ToggleRow("Focus lock", focusLock) {
                    com.example.producitivityapp.prefs.UserPrefs.setFocusLock(it)
                    softTick(it)
                }
                Text(
                    "While a pomodoro focus session (or any clock linked to a dungeon) runs, YouTube, Instagram, Reddit, Threads and X stay shut, even with pass time left. Needs the lock service.",
                    style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(bottom = 8.dp),
                )
                val studyYt by com.example.producitivityapp.prefs.UserPrefs.studyYouTube.collectAsState()
                val shortsAlways by com.example.producitivityapp.prefs.UserPrefs.blockShortsAlways.collectAsState()
                val dark by com.example.producitivityapp.prefs.UserPrefs.darkHours.collectAsState()
                ToggleRow("YouTube for study while focusing", studyYt) {
                    com.example.producitivityapp.prefs.UserPrefs.setStudyYouTube(it)
                    softTick(it)
                }
                Text(
                    "During a focus session YouTube stays open for lectures and tutorials, free of charge. Shorts are blocked: open one and the System sends you straight back. Keep trying and YouTube is closed.",
                    style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(bottom = 8.dp),
                )
                ToggleRow("Block Shorts & Reels all the time", shortsAlways) {
                    com.example.producitivityapp.prefs.UserPrefs.setBlockShortsAlways(it)
                    softTick(it)
                }
                Text(
                    "YouTube Shorts and Instagram Reels are blocked even outside focus sessions. Needs the lock service.",
                    style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(bottom = 8.dp),
                )
                val adult by com.example.producitivityapp.prefs.UserPrefs.blockAdult.collectAsState()
                ToggleRow("Block adult websites", adult) {
                    com.example.producitivityapp.prefs.UserPrefs.setBlockAdult(it)
                    softTick(it)
                }
                Text(
                    "Adult sites and searches are closed in Chrome, Firefox, Samsung Internet, Edge, Brave, Opera, DuckDuckGo and others. Only the address bar is read, on the phone. Needs the lock service.",
                    style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(bottom = 8.dp),
                )
                ToggleRow("Dark hours (${com.example.producitivityapp.prefs.UserPrefs.clock(23 * 60)}–${com.example.producitivityapp.prefs.UserPrefs.clock(5 * 60)})", dark) {
                    com.example.producitivityapp.prefs.UserPrefs.setDarkHours(it)
                    softTick(it)
                }
                Text(
                    "Late at night the app dims, the System tells you to sleep, and social-app passes burn twice as fast.",
                    style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(bottom = 8.dp),
                )
                ToggleRow("Gold for social-free hours", cleanHours) {
                    com.example.producitivityapp.prefs.UserPrefs.setCleanHours(it)
                    softTick(it)
                }
                Text(
                    "+${com.example.producitivityapp.data.CleanHours.GOLD_PER_HOUR} G for every full hour between " +
                        "${com.example.producitivityapp.prefs.UserPrefs.clock(com.example.producitivityapp.data.CleanHours.WAKE_START * 60)} and " +
                        "${com.example.producitivityapp.prefs.UserPrefs.clock(com.example.producitivityapp.data.CleanHours.WAKE_END * 60)} " +
                        "with no social app opened. Paid when you open Ascend. Needs usage access or the lock service.",
                    style = MaterialTheme.typography.labelSmall, color = Muted,
                )
            }

            if (group == SettingsGroup.FOCUS) SystemPanel(Modifier.fillMaxWidth(), title = "App Lock", accent = Danger, appearDelayMs = 250) {
                val service = remember(permTick) { AppGuard.serviceEnabled(context) }
                val usage = remember(permTick) { AppGuard.hasUsageAccess(context) }
                Text("LOCK OUTSIDE PASSES", style = MaterialTheme.typography.labelSmall, color = Muted)
                com.example.producitivityapp.data.GuardedApp.entries.forEach { a ->
                    val lockOn = remember(permTick, ytVersion) { AppGuard.lockEnabled(a) }
                    ToggleRow(a.label, lockOn) {
                        AppGuard.setLock(a, it)
                        softTick(it)
                    }
                }
                Spacer(Modifier.height(6.dp))
                StatusRow("Lock service (accessibility)", service)
                if (!service) {
                    SystemButton("Turn on lock service", {
                        runCatching { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                    }, Modifier.fillMaxWidth(), accent = Danger)
                    Text(
                        "Find \"Ascend App Lock\" under Installed apps / Downloaded apps and switch it on. " +
                            "If Android says the setting is restricted, open App info for Ascend, tap ⋮ and choose \"Allow restricted settings\".",
                        style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 6.dp, bottom = 8.dp),
                    )
                }
                PaymentPause(service, permTick)
                StatusRow("Usage access (screen time)", usage)
                if (!usage) {
                    SystemButton("Allow usage access", {
                        runCatching { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
                    }, Modifier.fillMaxWidth(), accent = Danger)
                }
                Text(
                    "Buying an app-time reward turns that app's lock on. Time is read from your phone's screen-time records, " +
                        "and when it runs out the app is closed and stays locked until you buy more.",
                    style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 6.dp),
                )
            }

            if (group == SettingsGroup.PHONE) SystemPanel(Modifier.fillMaxWidth(), title = "Notifications", appearDelayMs = 300) {
                ToggleRow("Quest reminders through the day", nudgesEnabled) {
                    onNudgesEnabled(it)
                    softTick(it)
                }
                StatusRow("Timer notifications", notifGranted)
                if (!notifGranted) {
                    SystemButton("Allow notifications", {
                        if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }, Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                }
                StatusRow("Exact timer alarms", exactGranted)
                if (!exactGranted && Build.VERSION.SDK_INT >= 31) {
                    SystemButton("Allow exact alarms", {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))
                            )
                        }
                    }, Modifier.fillMaxWidth())
                }
                val fullScreen = remember(permTick) {
                    Build.VERSION.SDK_INT < 34 ||
                        context.getSystemService(android.app.NotificationManager::class.java).canUseFullScreenIntent()
                }
                StatusRow("Full-screen event alarms", fullScreen)
                if (!fullScreen && Build.VERSION.SDK_INT >= 34) {
                    SystemButton("Allow full-screen alarms", {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${context.packageName}"))
                            )
                        }
                    }, Modifier.fillMaxWidth())
                }
                Text(
                    "Exact alarms make timers ring on the second, even when the phone is idle. Full-screen alarms let event alarms show over the lock screen.",
                    style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 6.dp),
                )
            }

            Text(
                "ASCEND · v1.0",
                style = MaterialTheme.typography.labelSmall, color = Muted,
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 16.dp),
            )
        }
    }

}

/**
 * Pause the app lock for a UPI / bank payment. It comes back on by itself (with the one-time USB
 * permission), or the System keeps reminding you until you switch it on.
 */
@Composable
private fun PaymentPause(serviceOn: Boolean, permTick: Int) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val lp = com.example.producitivityapp.guard.LockPause
    var tick by remember { mutableIntStateOf(0) }
    val auto = remember(permTick, tick) { lp.canAutoRestore(context) }
    val until = remember(permTick, tick) { lp.pausedUntil(context) }
    var note by remember { mutableStateOf<String?>(null) }
    Spacer(Modifier.height(4.dp))
    Text("PAUSE FOR A PAYMENT (UPI / BANK)", style = MaterialTheme.typography.labelSmall, color = Gold)
    when {
        until > 0 && !serviceOn -> {
            val left = ((until - System.currentTimeMillis()) / 60_000).coerceAtLeast(0)
            Text(
                if (System.currentTimeMillis() < until) "Paused: back on in about ${left + 1} min" + if (auto) " (automatically)." else ". You'll be reminded."
                else "The pause is over but the lock is still OFF." + if (auto) "" else " Switch \"Ascend App Lock\" back on.",
                style = MaterialTheme.typography.labelLarge, color = if (System.currentTimeMillis() < until) Gold else Danger, modifier = Modifier.padding(vertical = 4.dp),
            )
            if (auto) SystemButton("Back on now", { lp.resume(context); tick++ }, Modifier.fillMaxWidth(), accent = Success)
        }
        serviceOn -> Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(2, 5, 10).forEach { m ->
                SystemButton("$m MIN", {
                    note = if (lp.pause(context, m)) null else "Couldn't pause: the lock service isn't running."
                    tick++
                }, Modifier.weight(1f), accent = Gold)
            }
        }
        else -> Text("The lock service is off.", style = MaterialTheme.typography.labelSmall, color = Muted)
    }
    note?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = Danger) }
    Text(
        "The lock only watches YouTube, Instagram, Reddit, Threads and X (and browsers with the adult blocker on), so most UPI apps work with it on. " +
            "If yours still refuses, pause before paying.",
        style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 4.dp),
    )
    if (auto) Text("✓ Auto re-enable is set up: the lock switches itself back on.", style = MaterialTheme.typography.labelSmall, color = Success,
        modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
    else Column(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 8.dp).border(1.dp, Gold.copy(alpha = .4f)).padding(8.dp)) {
        Text("SET UP AUTO RE-ENABLE (ONCE)", style = MaterialTheme.typography.labelSmall, color = Gold)
        Text(
            "Android only lets an app switch its accessibility service back on with a special permission. With the phone plugged in, " +
                "run this once in Android Studio's Terminal. Until then, the System reminds you every ${lp.NAG_MINUTES} min after a pause.",
            style = MaterialTheme.typography.labelSmall, color = Muted,
        )
        Text(lp.ADB_GRANT, style = MaterialTheme.typography.labelSmall, color = Ice, modifier = Modifier.padding(vertical = 6.dp))
        SystemButton("Copy command", {
            context.getSystemService(android.content.ClipboardManager::class.java)
                ?.setPrimaryClip(android.content.ClipData.newPlainText("adb", lp.ADB_GRANT))
            note = "Copied."
        }, Modifier.fillMaxWidth(), accent = Gold)
    }
}

@Composable
private fun VolumeRow(label: String, value: Float, enabled: Boolean, onChange: (Float) -> Unit, onDone: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = if (enabled) Ice else Muted, modifier = Modifier.width(80.dp))
        Slider(
            value = value, onValueChange = onChange, onValueChangeFinished = onDone, enabled = enabled,
            modifier = Modifier.weight(1f),
            colors = SliderDefaults.colors(thumbColor = Glow, activeTrackColor = Glow, inactiveTrackColor = Glow.copy(alpha = .2f)),
        )
        Text("${(value * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.width(40.dp))
    }
}

/** Plan a break: streaks freeze, penalties and reminders pause. */
@Composable
private fun VacationPanel(
    vacation: com.example.producitivityapp.data.Vacation?,
    today: Long,
    onStart: (Long, Long, Boolean) -> Unit,
    onEnd: () -> Unit,
) {
    val context = LocalContext.current
    val fmt = java.time.format.DateTimeFormatter.ofPattern("EEE d MMM")
    fun day(d: Long) = java.time.LocalDate.ofEpochDay(d).format(fmt)
    SystemPanel(Modifier.fillMaxWidth(), title = "Vacation Mode", accent = Success, appearDelayMs = 160) {
        if (vacation != null && vacation.to >= today) {
            val started = vacation.from <= today
            Text(
                if (started) "ON VACATION" else "VACATION PLANNED",
                style = MaterialTheme.typography.titleMedium, color = Success,
            )
            Text(
                "${day(vacation.from)} → ${day(vacation.to)} · " +
                    if (started) "${vacation.to - today + 1} day${if (vacation.to == today) "" else "s"} left" else "starts in ${vacation.from - today} days",
                style = MaterialTheme.typography.labelLarge, color = Ice,
            )
            Text(
                "Streaks are frozen, daily penalties and never-miss-twice are paused, reminders are quiet" +
                    (if (vacation.pauseClasses) ", class reminders too" else "") +
                    ". ${day(vacation.to + 1)} is a recovery day with no daily penalty.",
                style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 6.dp, bottom = 10.dp),
            )
            SystemButton(if (started) "End vacation now" else "Cancel vacation", { SoundFx.play(Sfx.TOGGLE_OFF); onEnd() }, Modifier.fillMaxWidth(), accent = Danger)
            return@SystemPanel
        }
        var from by remember { mutableStateOf(today) }
        var to by remember { mutableStateOf(today + 6) }
        var classes by remember { mutableStateOf(true) }
        val max = com.example.producitivityapp.data.GameLogic.MAX_VACATION_DAYS
        Text(
            "Going away or ill? Plan a break so the System doesn't punish you for living your life.",
            style = MaterialTheme.typography.labelSmall, color = Muted,
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
            PickerField("FROM", day(from), Modifier.weight(1f)) {
                pickDate(context, from) { d -> from = maxOf(today, d); if (to < from) to = from }
            }
            PickerField("TO", day(to), Modifier.weight(1f)) {
                pickDate(context, to) { d -> to = d.coerceIn(from, from + max - 1) }
            }
        }
        Spacer(Modifier.height(6.dp))
        ToggleRow("Pause class reminders too", classes) { classes = it; SoundFx.play(Sfx.CLICK) }
        Text(
            "${to - from + 1} day${if (to == from) "" else "s"} (max $max). While away: streaks freeze, no daily penalty, no never-miss-twice, " +
                "quest and habit reminders go quiet, clean-hour gold pauses. The day you're back is a recovery day.",
            style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(bottom = 10.dp),
        )
        SystemButton("Start vacation", { SoundFx.play(Sfx.GATE_OPEN); onStart(from, to, classes) }, Modifier.fillMaxWidth(), accent = Success)
    }
}

@Composable
fun ToggleRow(label: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!on) }.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label.uppercase(), style = MaterialTheme.typography.labelLarge, color = Ice, modifier = Modifier.weight(1f))
        Box(Modifier.border(1.dp, if (on) Success else Muted).padding(horizontal = 10.dp, vertical = 4.dp)) {
            Text(if (on) "ON" else "OFF", style = MaterialTheme.typography.labelLarge, color = if (on) Success else Muted)
        }
    }
}

@Composable
private fun StatusRow(label: String, ok: Boolean) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label.uppercase(), style = MaterialTheme.typography.labelLarge, color = Ice, modifier = Modifier.weight(1f))
        Text(if (ok) "ALLOWED" else "OFF", style = MaterialTheme.typography.labelLarge, color = if (ok) Success else Danger)
    }
}

/** The one quiet tick every Settings switch makes. */
private fun softTick(on: Boolean) = SoundFx.play(if (on) Sfx.TOGGLE_ON else Sfx.TOGGLE_OFF, gain = .4f)
