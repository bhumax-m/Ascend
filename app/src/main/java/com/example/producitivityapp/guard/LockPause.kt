package com.example.producitivityapp.guard

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import com.example.producitivityapp.R

/**
 * A timed pause of the app lock, for UPI / banking apps that won't open while an accessibility
 * service is on. The lock comes back by itself when the time is up:
 *
 * - With the one-time "auto re-enable" permission (WRITE_SECURE_SETTINGS, granted over USB with
 *   adb), Ascend switches its lock service back on itself: when the time runs out, when you tap
 *   "Back on now", or the next time Ascend opens.
 * - Without it, Android doesn't let an app switch an accessibility service on, so the System nags:
 *   a loud reminder every few minutes until you switch it back on.
 */
object LockPause {
    const val ADB_GRANT = "adb shell pm grant com.example.producitivityapp android.permission.WRITE_SECURE_SETTINGS"
    private const val NOTIF = 3040
    private const val ACTION_END = "com.example.producitivityapp.LOCK_PAUSE_END"
    private const val ACTION_NOW = "com.example.producitivityapp.LOCK_PAUSE_NOW"
    /** Nag interval once the pause is over and the lock is still off (no permission). */
    const val NAG_MINUTES = 3

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("ytguard", Context.MODE_PRIVATE)
    private fun component(ctx: Context) = ComponentName(ctx, YtGuardService::class.java)

    /** End of the current pause (epoch millis), or 0. */
    fun pausedUntil(ctx: Context) = prefs(ctx).getLong("pausedUntil", 0)
    fun paused(ctx: Context) = pausedUntil(ctx) > 0

    /** Can Ascend switch its lock service back on by itself? */
    fun canAutoRestore(ctx: Context) =
        ctx.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    /**
     * Pauses the lock for [minutes]. Returns false if there was nothing to pause (the service is
     * off and can't be switched off from here).
     */
    fun pause(ctx: Context, minutes: Int, now: Long = System.currentTimeMillis()): Boolean {
        val off = if (canAutoRestore(ctx)) setEnabled(ctx, false) else YtGuardService.turnOff()
        if (!off) return false
        val until = now + minutes * 60_000L
        prefs(ctx).edit().putLong("pausedUntil", until).apply()
        schedule(ctx, until)
        notifyPaused(ctx, until)
        return true
    }

    /** Switches the lock back on now (only possible with the permission). True if it's on. */
    fun resume(ctx: Context): Boolean {
        val ok = AppGuard.serviceEnabled(ctx) || (canAutoRestore(ctx) && setEnabled(ctx, true))
        if (ok) clear(ctx)
        return ok
    }

    /** The service is running again (switched on by hand or by us): forget the pause. */
    fun clear(ctx: Context) {
        prefs(ctx).edit().remove("pausedUntil").apply()
        cancelAlarm(ctx)
        ctx.getSystemService(NotificationManager::class.java).cancel(NOTIF)
    }

    /** When Ascend opens: a pause that's over gets undone, if we can. */
    fun onAppOpened(ctx: Context, now: Long = System.currentTimeMillis()) {
        if (!paused(ctx)) return
        if (AppGuard.serviceEnabled(ctx)) { clear(ctx); return }
        if (now >= pausedUntil(ctx)) resume(ctx)
    }

    /** True while the lock was paused by the player, the time is up and it's still off. */
    fun overdue(ctx: Context, now: Long = System.currentTimeMillis()) =
        paused(ctx) && now >= pausedUntil(ctx) && !AppGuard.serviceEnabled(ctx)

    // ---------------------------------------------------------------- switching the service

    /** Adds or removes the lock service in the system's list of enabled accessibility services. */
    private fun setEnabled(ctx: Context, on: Boolean): Boolean = runCatching {
        val cr = ctx.contentResolver
        val me = component(ctx).flattenToString()
        val list = (Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: "")
            .split(':').filter { it.isNotBlank() && ComponentName.unflattenFromString(it) != component(ctx) }
        val next = if (on) list + me else list
        Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, next.joinToString(":"))
        if (on) Settings.Secure.putInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
        true
    }.getOrDefault(false)

    // ---------------------------------------------------------------- alarm and notifications

    private fun pending(ctx: Context, action: String) = PendingIntent.getBroadcast(
        ctx, if (action == ACTION_END) 3041 else 3042,
        Intent(ctx, LockPauseReceiver::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun schedule(ctx: Context, at: Long) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val pi = pending(ctx, ACTION_END)
        try {
            if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    private fun cancelAlarm(ctx: Context) {
        ctx.getSystemService(AlarmManager::class.java)?.cancel(pending(ctx, ACTION_END))
    }

    private fun canNotify(ctx: Context) = Build.VERSION.SDK_INT < 33 ||
        ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun openSettings(ctx: Context) = PendingIntent.getActivity(
        ctx, 3043, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun notifyPaused(ctx: Context, until: Long) {
        if (!canNotify(ctx)) return
        val auto = canAutoRestore(ctx)
        val b = NotificationCompat.Builder(ctx, AppGuard.CHANNEL_PASS)
            .setSmallIcon(R.drawable.ic_stat_system)
            .setContentTitle("[ SYSTEM ] App lock paused for your payment")
            .setContentText(if (auto) "It switches back on by itself." else "You'll be reminded to switch it back on.")
            .setUsesChronometer(true).setChronometerCountDown(true).setWhen(until).setShowWhen(true)
            .setOngoing(true).setSilent(true)
        if (auto) b.addAction(0, "Back on now", pending(ctx, ACTION_NOW))
        else b.setContentIntent(openSettings(ctx)).addAction(0, "Switch it on", openSettings(ctx))
        ctx.getSystemService(NotificationManager::class.java).notify(NOTIF, b.build())
    }

    private fun notifyBack(ctx: Context) {
        if (!canNotify(ctx)) return
        val n = NotificationCompat.Builder(ctx, AppGuard.CHANNEL_PASS)
            .setSmallIcon(R.drawable.ic_stat_system)
            .setContentTitle("[ SYSTEM ] App lock is back on")
            .setContentText("Payment window closed. Your gates are guarded again.")
            .setAutoCancel(true).setSilent(true).setTimeoutAfter(15_000)
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(NOTIF, n)
    }

    private fun nag(ctx: Context) {
        if (!canNotify(ctx)) return
        val n = NotificationCompat.Builder(ctx, AppGuard.CHANNEL_ALERT)
            .setSmallIcon(R.drawable.ic_stat_system)
            .setContentTitle("[ SYSTEM ] Your app lock is still OFF")
            .setContentText("YouTube and the others are unguarded. Tap to switch \"Ascend App Lock\" back on.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setOngoing(true)
            .setContentIntent(openSettings(ctx))
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(NOTIF, n)
    }

    /** The pause ran out (or a nag is due). */
    internal fun onAlarm(ctx: Context, action: String?) {
        if (AppGuard.serviceEnabled(ctx)) { clear(ctx); return }
        if (!paused(ctx)) return
        if (action == ACTION_NOW || canAutoRestore(ctx)) {
            if (resume(ctx)) { notifyBack(ctx); return }
        }
        // Can't switch it on ourselves: nag, and again in a few minutes until it's back.
        nag(ctx)
        schedule(ctx, System.currentTimeMillis() + NAG_MINUTES * 60_000L)
    }
}

class LockPauseReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        AppGuard.init(context)
        LockPause.onAlarm(context, intent.action)
    }
}
