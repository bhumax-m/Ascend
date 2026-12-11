package com.example.producitivityapp.timer

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.producitivityapp.MainActivity
import com.example.producitivityapp.R
import java.text.DateFormat
import java.util.Date

object TimerNotifications {
    const val CH_ONGOING = "timers_running"
    const val CH_ALERT = "timer_alerts"
    const val ID_POMO = 101
    const val ID_COUNTDOWN = 102
    const val ID_STOPWATCH = 103
    const val ID_ALERT = 110
    val ONGOING_IDS = listOf(ID_POMO, ID_COUNTDOWN, ID_STOPWATCH)

    private const val COLOR = 0xFF3FA9FF.toInt()

    fun ensureChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_ONGOING, "Running timers", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Live stopwatch, timer and pomodoro clocks"
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
            }
        )
        val sound = Uri.parse("android.resource://${ctx.packageName}/${R.raw.sfx_alarm}")
        nm.createNotificationChannel(
            NotificationChannel(CH_ALERT, "Timer alerts", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "When a timer or pomodoro phase finishes"
                setSound(sound, AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build())
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 300, 150, 300, 150, 300)
            }
        )
    }

    private fun canPost(ctx: Context) = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun openApp(ctx: Context): PendingIntent = PendingIntent.getActivity(
        ctx, 0,
        Intent(ctx, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_TAB, "timers")
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun action(ctx: Context, label: String, action: String, code: Int) = NotificationCompat.Action(
        0, label,
        PendingIntent.getService(
            ctx, code, Intent(ctx, TimerService::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        ),
    )

    private fun fmt(ms: Long): String {
        val s = (ms + 999) / 1000
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s % 3600) / 60, s % 60) else "%02d:%02d".format(s / 60, s % 60)
    }

    private fun base(ctx: Context, title: String): NotificationCompat.Builder =
        NotificationCompat.Builder(ctx, CH_ONGOING)
            .setSmallIcon(R.drawable.ic_stat_system)
            .setColor(COLOR)
            .setContentTitle(title)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openApp(ctx))
            // Android 16+: ask for a status-bar chip / Live Update.
            .addExtras(Bundle().apply { putBoolean("android.requestPromotedOngoing", true) })

    private fun NotificationCompat.Builder.countdownTo(endAt: Long) = apply {
        setWhen(endAt)
        setShowWhen(true)
        setUsesChronometer(true)
        setChronometerCountDown(true)
    }

    private fun NotificationCompat.Builder.countUpFrom(startedAt: Long) = apply {
        setWhen(startedAt)
        setShowWhen(true)
        setUsesChronometer(true)
    }

    private fun raidText(s: TimerState, mode: String) = s.raid?.takeIf { it.mode == mode }?.let { "Raiding: ${it.title}" }

    /** Ongoing notifications for every active tool, most important first. */
    fun build(ctx: Context, s: TimerState): List<Pair<Int, Notification>> {
        val now = System.currentTimeMillis()
        val out = mutableListOf<Pair<Int, Notification>>()

        val p = s.pomodoro
        if (p.active) {
            val icon = if (p.phase == PomoPhase.FOCUS) "⚔" else "☕"
            val title = "$icon ${p.phase.label.uppercase()}" +
                if (p.phase == PomoPhase.FOCUS) " · Round ${p.round}/${p.roundsUntilLong}" else ""
            val b = base(ctx, title)
            val raid = raidText(s, "POMODORO")
            if (p.running) {
                b.countdownTo(p.endAt).setContentText(raid ?: if (p.phase == PomoPhase.FOCUS) "Stay in the dungeon." else "Recover your strength.")
            } else {
                b.setContentText("Paused · ${fmt(p.remaining)} left" + (raid?.let { " · $it" } ?: ""))
            }
            b.addAction(action(ctx, if (p.running) "Pause" else "Resume", TimerService.POMO_TOGGLE, 11))
            b.addAction(action(ctx, "Skip", TimerService.POMO_SKIP, 12))
            b.addAction(action(ctx, "Reset", TimerService.POMO_RESET, 13))
            out += ID_POMO to b.build()
        }

        val cd = s.countdown
        if (cd.active) {
            val b = base(ctx, "⏳ TIMER")
            val raid = raidText(s, "TIMER")
            if (cd.running) {
                b.countdownTo(cd.endAt).setContentText(raid ?: ("Ends at " + DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(cd.endAt))))
            } else {
                b.setContentText("Paused · ${fmt(cd.remaining)} left" + (raid?.let { " · $it" } ?: ""))
            }
            b.addAction(action(ctx, if (cd.running) "Pause" else "Resume", TimerService.CD_TOGGLE, 21))
            b.addAction(action(ctx, "+1 min", TimerService.CD_ADD, 22))
            b.addAction(action(ctx, "Reset", TimerService.CD_RESET, 23))
            out += ID_COUNTDOWN to b.build()
        }

        val sw = s.stopwatch
        if (sw.active) {
            val b = base(ctx, "⏱ STOPWATCH")
            val raid = raidText(s, "STOPWATCH")
            if (sw.running) {
                b.countUpFrom(now - sw.elapsed(now)).setContentText(raid ?: if (sw.laps.isEmpty()) "Running" else "Laps: ${sw.laps.size}")
            } else {
                b.setContentText("Paused · ${fmt(sw.elapsed(now))}" + (raid?.let { " · $it" } ?: ""))
            }
            b.addAction(action(ctx, if (sw.running) "Pause" else "Resume", TimerService.SW_TOGGLE, 31))
            b.addAction(action(ctx, "Lap", TimerService.SW_LAP, 32))
            b.addAction(action(ctx, "Reset", TimerService.SW_RESET, 33))
            out += ID_STOPWATCH to b.build()
        }
        return out
    }

    fun placeholder(ctx: Context): Notification = base(ctx, "System").setContentText("Standing by").build()

    /** Used only when the foreground service couldn't be started. */
    fun postAll(ctx: Context, s: TimerState) {
        if (!canPost(ctx)) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val notes = build(ctx, s)
        notes.forEach { (id, n) -> nm.notify(id, n) }
        ONGOING_IDS.filter { id -> notes.none { it.first == id } }.forEach(nm::cancel)
    }

    fun cancelOngoing(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        ONGOING_IDS.forEach(nm::cancel)
    }

    /** Loud "time's up" alert. Skipped while the app is open, since the cinematic covers it. */
    fun alert(ctx: Context, title: String, text: String) {
        if (TimerEngine.appInForeground || !canPost(ctx)) return
        val n = NotificationCompat.Builder(ctx, CH_ALERT)
            .setSmallIcon(R.drawable.ic_stat_system)
            .setColor(COLOR)
            .setContentTitle("[ SYSTEM ] $title")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(openApp(ctx))
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(ID_ALERT, n)
    }
}
