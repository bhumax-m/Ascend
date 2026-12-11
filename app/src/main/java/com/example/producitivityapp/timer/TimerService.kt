package com.example.producitivityapp.timer

import android.app.Notification
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat

/**
 * Keeps running timers alive and visible: one ongoing notification per active tool
 * (pomodoro, timer, stopwatch), each with a live system-rendered clock and action buttons.
 */
class TimerService : Service() {

    companion object {
        const val ACTION_SYNC = "sync"
        const val SW_TOGGLE = "sw_toggle"
        const val SW_LAP = "sw_lap"
        const val SW_RESET = "sw_reset"
        const val CD_TOGGLE = "cd_toggle"
        const val CD_ADD = "cd_add"
        const val CD_RESET = "cd_reset"
        const val POMO_TOGGLE = "pomo_toggle"
        const val POMO_SKIP = "pomo_skip"
        const val POMO_RESET = "pomo_reset"

        @Volatile var running = false
            private set

        /** Starts, refreshes or stops the service to match the engine's state. */
        fun sync(context: Context) {
            val active = TimerEngine.state.value.anyActive
            val intent = Intent(context, TimerService::class.java).setAction(ACTION_SYNC)
            try {
                when {
                    active && !running -> ContextCompat.startForegroundService(context, intent)
                    running -> context.startService(intent)
                    else -> TimerNotifications.cancelOngoing(context)
                }
            } catch (e: Exception) {
                // Background-start restrictions: fall back to plain notifications.
                TimerNotifications.postAll(context, TimerEngine.state.value)
            }
        }
    }

    private var isForeground = false

    override fun onCreate() {
        super.onCreate()
        running = true
        TimerNotifications.ensureChannels(this)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            SW_TOGGLE -> TimerEngine.swToggle()
            SW_LAP -> TimerEngine.swLap()
            SW_RESET -> TimerEngine.swReset()
            CD_TOGGLE -> TimerEngine.cdToggle()
            CD_ADD -> TimerEngine.cdAdd(60_000)
            CD_RESET -> TimerEngine.cdReset()
            POMO_TOGGLE -> TimerEngine.pomoToggle()
            POMO_SKIP -> TimerEngine.pomoSkip()
            POMO_RESET -> TimerEngine.pomoReset()
        }
        refresh()
        return START_NOT_STICKY
    }

    private fun refresh() {
        val nm = getSystemService(NotificationManager::class.java)
        val notes = TimerNotifications.build(this, TimerEngine.state.value)
        if (notes.isEmpty()) {
            if (!isForeground) startFg(TimerNotifications.ID_POMO, TimerNotifications.placeholder(this))
            stopForeground(STOP_FOREGROUND_REMOVE)
            TimerNotifications.cancelOngoing(this)
            isForeground = false
            stopSelf()
            return
        }
        val (primaryId, primary) = notes.first()
        startFg(primaryId, primary)
        notes.drop(1).forEach { (id, n) -> nm.notify(id, n) }
        TimerNotifications.ONGOING_IDS.filter { id -> notes.none { it.first == id } }.forEach(nm::cancel)
    }

    private fun startFg(id: Int, n: Notification) {
        if (Build.VERSION.SDK_INT >= 34) startForeground(id, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(id, n)
        isForeground = true
    }

    override fun onDestroy() {
        running = false
        super.onDestroy()
    }
}

/** Fires when a countdown or pomodoro phase hits zero, even if the app is closed. */
class TimerAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        TimerEngine.init(context)
        TimerEngine.checkExpired()
    }
}
