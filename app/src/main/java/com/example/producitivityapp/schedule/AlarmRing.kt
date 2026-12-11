package com.example.producitivityapp.schedule

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.producitivityapp.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** What is ringing right now (shown by [AlarmActivity]). */
data class RingInfo(val title: String, val text: String, val color: Int, val habitId: Long = 0)

/**
 * Rings a schedule alarm: loops the phone's alarm tone on the alarm stream at full alarm volume,
 * vibrates, and shows a full-screen alarm over the lock screen. Stops on Dismiss, Snooze, or
 * after 3 minutes. The alarm volume is put back the way it was afterwards.
 */
class AlarmRingService : Service() {
    companion object {
        const val CHANNEL = "schedule_alarms"
        private const val NOTIF_ID = 2900
        private const val ACTION_START = "start"
        private const val ACTION_DISMISS = "dismiss"
        private const val ACTION_SNOOZE = "snooze"
        private const val SNOOZE_MIN = 5
        private const val MAX_RING_MS = 3 * 60_000L

        private val _ringing = MutableStateFlow<RingInfo?>(null)
        val ringing: StateFlow<RingInfo?> = _ringing

        private fun intent(ctx: Context, action: String, title: String = "", text: String = "", color: Int = 0, habitId: Long = 0) =
            Intent(ctx, AlarmRingService::class.java).setAction(action)
                .putExtra("title", title).putExtra("text", text).putExtra("color", color).putExtra("habit", habitId)

        /** [habitId] > 0 rings for a habit, with buttons to mark it done or silence it. */
        fun start(ctx: Context, title: String, text: String, color: Int, habitId: Long = 0) {
            ensureChannel(ctx)
            ContextCompat.startForegroundService(ctx, intent(ctx, ACTION_START, title, text, color, habitId))
        }

        fun dismiss(ctx: Context) = ctx.startService(intent(ctx, ACTION_DISMISS))
        fun snooze(ctx: Context) = ctx.startService(intent(ctx, ACTION_SNOOZE))

        fun ensureChannel(ctx: Context) {
            ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, "Schedule alarms", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Loud alarms for timetable events set to ring as an alarm"
                    setSound(null, null) // the service plays the alarm tone itself, on the alarm stream
                    enableVibration(false)
                    setBypassDnd(true)
                    lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
                }
            )
        }
    }

    private var player: MediaPlayer? = null
    private var savedVolume = -1
    private val handler = Handler(Looper.getMainLooper())
    private var current: RingInfo? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val info = RingInfo(
                    intent.getStringExtra("title").orEmpty().ifBlank { "Event" },
                    intent.getStringExtra("text").orEmpty(),
                    intent.getIntExtra("color", 0xFF3FA9FF.toInt()),
                    intent.getLongExtra("habit", 0),
                )
                current = info
                goForeground(info)
                ring()
                _ringing.value = info
                handler.removeCallbacksAndMessages(null)
                handler.postDelayed({ stop() }, MAX_RING_MS)
            }
            ACTION_SNOOZE -> {
                current?.let { scheduleSnooze(it) }
                stop()
            }
            else -> stop()
        }
        return START_NOT_STICKY
    }

    private fun goForeground(info: RingInfo) {
        val full = PendingIntent.getActivity(
            this, 2901, Intent(this, AlarmActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        fun action(a: String, code: Int) = PendingIntent.getService(
            this, code, intent(this, a), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val b = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_system)
            .setColor(info.color)
            .setContentTitle("[ SYSTEM ALARM ] ${info.title}")
            .setContentText(info.text)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setFullScreenIntent(full, true)
            .setContentIntent(full)
        if (info.habitId > 0) {
            val h = com.example.producitivityapp.nudge.HabitReminders
            b.addAction(0, "✓ Done", h.actionIntent(this, h.ACTION_DONE, info.habitId))
                .addAction(0, "Not today", h.actionIntent(this, h.ACTION_MUTE_TODAY, info.habitId))
                .addAction(0, "Stop reminders", h.actionIntent(this, h.ACTION_MUTE_HABIT, info.habitId))
        } else {
            b.addAction(0, "Dismiss", action(ACTION_DISMISS, 2902))
                .addAction(0, "Snooze $SNOOZE_MIN min", action(ACTION_SNOOZE, 2903))
        }
        val n = b.build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(NOTIF_ID, n)
    }

    private fun ring() {
        stopSound()
        val audio = getSystemService(AudioManager::class.java)
        // Loud enough: push the alarm stream to its maximum while ringing, restore it afterwards.
        if (savedVolume < 0) savedVolume = audio.getStreamVolume(AudioManager.STREAM_ALARM)
        runCatching { audio.setStreamVolume(AudioManager.STREAM_ALARM, audio.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0) }

        val tone: Uri = RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: Uri.parse("android.resource://$packageName/${R.raw.sfx_alarm}")
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        player = runCatching {
            MediaPlayer().apply {
                setAudioAttributes(attrs)
                setDataSource(this@AlarmRingService, tone)
                isLooping = true
                setVolume(1f, 1f)
                prepare()
                start()
            }
        }.getOrElse {
            // Fall back to the built-in System alarm sound.
            runCatching {
                MediaPlayer().apply {
                    setAudioAttributes(attrs)
                    setDataSource(this@AlarmRingService, Uri.parse("android.resource://$packageName/${R.raw.sfx_alarm}"))
                    isLooping = true
                    prepare()
                    start()
                }
            }.getOrNull()
        }
        vibrator()?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 900, 500, 900, 500), 0))
    }

    private fun vibrator(): Vibrator? =
        if (Build.VERSION.SDK_INT >= 31) getSystemService(VibratorManager::class.java)?.defaultVibrator
        else @Suppress("DEPRECATION") getSystemService(Vibrator::class.java)

    private fun stopSound() {
        player?.runCatching { stop(); release() }
        player = null
        vibrator()?.cancel()
    }

    private fun scheduleSnooze(info: RingInfo) {
        val am = getSystemService(AlarmManager::class.java) ?: return
        val at = System.currentTimeMillis() + SNOOZE_MIN * 60_000L
        val pi = PendingIntent.getForegroundService(
            this, 2904, intent(this, ACTION_START, info.title, "Snoozed · ${info.text}", info.color, info.habitId),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        runCatching {
            if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setAlarmClock(AlarmManager.AlarmClockInfo(at, pi), pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    private fun stop() {
        handler.removeCallbacksAndMessages(null)
        stopSound()
        if (savedVolume >= 0) {
            runCatching { getSystemService(AudioManager::class.java).setStreamVolume(AudioManager.STREAM_ALARM, savedVolume, 0) }
            savedVolume = -1
        }
        _ringing.value = null
        current = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        stopSound()
        if (savedVolume >= 0) runCatching { getSystemService(AudioManager::class.java).setStreamVolume(AudioManager.STREAM_ALARM, savedVolume, 0) }
        _ringing.value = null
        super.onDestroy()
    }
}
