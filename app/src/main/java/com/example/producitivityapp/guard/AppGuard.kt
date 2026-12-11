package com.example.producitivityapp.guard

import android.Manifest
import android.app.AppOpsManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.producitivityapp.MainActivity
import com.example.producitivityapp.R
import com.example.producitivityapp.data.GuardedApp
import com.example.producitivityapp.data.Intervals
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Time passes for social apps (YouTube, Instagram, Reddit, Threads, X), bought in the Shop.
 * Each app has its own pass and its own lock.
 *
 * Time is measured from the phone's own usage records (Usage Access), so it is the real time
 * the app spent on screen. Without Usage Access, the lock service's own foreground tracking is
 * used instead. While an app's lock is on, it may only be open while its pass has time left;
 * [YtGuardService] closes it the moment the time runs out.
 */
object AppGuard {
    const val CHANNEL_PASS = "yt_pass"
    const val CHANNEL_ALERT = "yt_alert"
    private const val NOTIF_PASS = 3001
    private const val NOTIF_ALERT = 3020

    private lateinit var app: Context
    private val prefs get() = app.getSharedPreferences("ytguard", Context.MODE_PRIVATE)
    private fun k(a: GuardedApp, key: String) = "${a.name}_$key"

    /** Bumps whenever a pass or lock changes, so the UI can recompose. */
    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        migrateYouTubeOnly()
        val nm = app.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_PASS, "App passes", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Countdown of your pass while a locked app is open"
                setShowBadge(false)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ALERT, "App lock alerts", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Warnings when a pass is about to run out, and when an app is closed"
            }
        )
    }

    /** The first version stored a single YouTube pass without a prefix. */
    private fun migrateYouTubeOnly() {
        val p = prefs
        if (!p.contains("lock") && !p.contains("budget")) return
        val y = GuardedApp.YOUTUBE
        p.edit()
            .putBoolean(k(y, "lock"), p.getBoolean("lock", false))
            .putLong(k(y, "budget"), p.getLong("budget", 0))
            .putLong(k(y, "start"), p.getLong("start", 0))
            .putLong(k(y, "fbUsed"), p.getLong("fbUsed", 0))
            .putBoolean(k(y, "warned"), p.getBoolean("warned", false))
            .remove("lock").remove("budget").remove("start").remove("fbUsed").remove("fbSince").remove("warned")
            .apply()
    }

    private fun changed() { _version.value++ }

    // ---------------------------------------------------------------- pass state

    fun lockEnabled(a: GuardedApp) = prefs.getBoolean(k(a, "lock"), false)
    fun setLock(a: GuardedApp, on: Boolean) { prefs.edit().putBoolean(k(a, "lock"), on).apply(); changed() }

    private fun budgetMs(a: GuardedApp) = prefs.getLong(k(a, "budget"), 0)
    private fun startedAt(a: GuardedApp) = prefs.getLong(k(a, "start"), 0)
    fun hasPass(a: GuardedApp) = budgetMs(a) > 0
    fun totalMs(a: GuardedApp) = budgetMs(a)

    /** Adds time to [a]'s pass. Stacks onto a pass that still has time; otherwise starts a fresh one. Turns the lock on. */
    fun grant(a: GuardedApp, minutes: Int, now: Long = System.currentTimeMillis()) {
        val add = minutes * 60_000L
        val e = prefs.edit()
        if (hasPass(a) && remainingMs(a, now) > 0) {
            e.putLong(k(a, "budget"), budgetMs(a) + add)
        } else {
            e.putLong(k(a, "budget"), add).putLong(k(a, "start"), now).putLong(k(a, "fbUsed"), 0)
            if (prefs.getLong(k(a, "fbSince"), 0) > 0) e.putLong(k(a, "fbSince"), now)
        }
        e.putBoolean(k(a, "lock"), true).putBoolean(k(a, "warned"), false).apply()
        changed()
    }

    /** Ends [a]'s pass (time spent). The app stays locked until another pass is bought. */
    fun endPass(a: GuardedApp) {
        prefs.edit().putLong(k(a, "budget"), 0).putLong(k(a, "start"), 0).putLong(k(a, "fbUsed"), 0).apply()
        changed()
    }

    fun usedMs(a: GuardedApp, now: Long = System.currentTimeMillis()): Long {
        if (!hasPass(a)) return 0
        return if (hasUsageAccess(app)) usageSince(a, startedAt(a), now) else fallbackUsed(a, now)
    }

    fun remainingMs(a: GuardedApp, now: Long = System.currentTimeMillis()): Long =
        if (!hasPass(a)) 0 else (budgetMs(a) - usedMs(a, now)).coerceAtLeast(0)

    internal fun warned(a: GuardedApp) = prefs.getBoolean(k(a, "warned"), false)
    internal fun setWarned(a: GuardedApp) = prefs.edit().putBoolean(k(a, "warned"), true).apply()

    // ---------------------------------------------------------------- fallback tracking (no Usage Access)

    /** Called by the lock service when [a] comes to the front or leaves it. */
    internal fun onForeground(a: GuardedApp, inFront: Boolean, now: Long = System.currentTimeMillis()) {
        val since = prefs.getLong(k(a, "fbSince"), 0)
        val e = prefs.edit()
        if (inFront && since == 0L) e.putLong(k(a, "fbSince"), now)
        if (!inFront && since > 0) {
            val from = maxOf(since, startedAt(a))
            if (hasPass(a)) e.putLong(k(a, "fbUsed"), prefs.getLong(k(a, "fbUsed"), 0) + (now - from).coerceAtLeast(0))
            e.putLong(k(a, "fbSince"), 0)
            e.putString("fgLog", appendLog(since, now))
        }
        e.apply()
    }

    /** Recent social-app sessions recorded by the lock service: "start-end" pairs, last 3 days. */
    private fun readLog(): List<LongRange> =
        prefs.getString("fgLog", "").orEmpty().split(',').mapNotNull { s ->
            val parts = s.split('-')
            if (parts.size != 2) null else {
                val a = parts[0].toLongOrNull(); val b = parts[1].toLongOrNull()
                if (a == null || b == null) null else a..b
            }
        }

    private fun appendLog(start: Long, end: Long): String {
        val cutoff = end - 3 * 86_400_000L
        return (readLog().filter { it.last > cutoff } + listOf(start..end)).joinToString(",") { "${it.first}-${it.last}" }
    }

    private fun fallbackUsed(a: GuardedApp, now: Long): Long {
        val since = prefs.getLong(k(a, "fbSince"), 0)
        val live = if (since > 0) (now - maxOf(since, startedAt(a))).coerceAtLeast(0) else 0
        return prefs.getLong(k(a, "fbUsed"), 0) + live
    }

    // ---------------------------------------------------------------- phone usage records

    /**
     * Foreground time of [a] between [from] and [now], read from the phone's usage events.
     * Looks back a few hours before [from] so a session already open when the pass started is
     * counted from [from] onwards.
     */
    private fun usageSince(a: GuardedApp, from: Long, now: Long): Long {
        val raw = usageIntervals(a.packages, from, now) ?: return fallbackUsed(a, now)
        // Study time (YouTube during a focus session) is free; late-night time burns double.
        val paid = if (a == GuardedApp.YOUTUBE) Intervals.subtract(raw, studyIntervals(now)) else raw
        return if (com.example.producitivityapp.prefs.UserPrefs.darkHours.value)
            com.example.producitivityapp.data.DarkHours.weighted(paid, java.time.ZoneId.systemDefault())
        else paid.sumOf { it.last - it.first }
    }

    // ---------------------------------------------------------------- study mode (YouTube during focus)

    /** Marks the start (or end) of a stretch of YouTube used for study during a focus session. */
    internal fun setStudying(on: Boolean, now: Long = System.currentTimeMillis()) {
        val since = prefs.getLong("studySince", 0)
        if (on && since == 0L) prefs.edit().putLong("studySince", now).apply()
        if (!on && since > 0) {
            val cutoff = now - 2 * 86_400_000L
            val log = (readStudy().filter { it.last > cutoff } + listOf(since..now)).joinToString(",") { "${it.first}-${it.last}" }
            prefs.edit().putLong("studySince", 0).putString("studyLog", log).apply()
        }
    }

    private fun readStudy(): List<LongRange> =
        prefs.getString("studyLog", "").orEmpty().split(',').mapNotNull { s ->
            val p = s.split('-')
            val a = p.getOrNull(0)?.toLongOrNull(); val b = p.getOrNull(1)?.toLongOrNull()
            if (a == null || b == null) null else a..b
        }

    private fun studyIntervals(now: Long): List<LongRange> {
        val since = prefs.getLong("studySince", 0)
        // An open stretch only counts while a focus session really is running. If the lock service
        // was restarted mid-study it never got to close it, and every later minute would be free.
        val live = since > 0 && focusActive() && now - since < 6 * 3_600_000L
        return readStudy() + if (live) listOf(since..now) else emptyList()
    }

    /** The lock service was (re)started: anything it was tracking before is over. */
    internal fun resetLiveTracking() {
        val e = prefs.edit()
        if (prefs.getLong("studySince", 0) > 0 && !focusActive()) e.putLong("studySince", 0)
        GuardedApp.entries.forEach { e.putLong(k(it, "fbSince"), 0) }
        e.apply()
    }

    /** Is YouTube free right now because a focus session is running? */
    fun studyMode(a: GuardedApp): Boolean =
        a == GuardedApp.YOUTUBE && com.example.producitivityapp.prefs.UserPrefs.studyYouTube.value && focusActive()

    /** Should Shorts / Reels be blocked in [a] right now? */
    fun blockShorts(a: GuardedApp): Boolean =
        (a == GuardedApp.YOUTUBE || a == GuardedApp.INSTAGRAM) &&
            (focusActive() || com.example.producitivityapp.prefs.UserPrefs.blockShortsAlways.value)

    /** Foreground sessions of [packages] within [from]..[to], clipped to that range. Null if unreadable. */
    private fun usageIntervals(packages: Set<String>, from: Long, to: Long): List<LongRange>? {
        val usm = app.getSystemService(UsageStatsManager::class.java) ?: return null
        val events = runCatching { usm.queryEvents(from - 3 * 3_600_000L, to) }.getOrNull() ?: return null
        val open = HashMap<String, MutableSet<String>>() // package -> resumed activity classes
        val openedAt = HashMap<String, Long>()
        val out = mutableListOf<LongRange>()
        val ev = UsageEvents.Event()
        fun add(start: Long, end: Long) {
            val s = maxOf(start, from)
            val e = minOf(end, to)
            if (e > s) out += s..e
        }
        while (events.hasNextEvent()) {
            events.getNextEvent(ev)
            val pkg = ev.packageName ?: continue
            if (pkg !in packages) continue
            val set = open.getOrPut(pkg) { mutableSetOf() }
            val cls = ev.className ?: ""
            when (ev.eventType) {
                RESUMED -> {
                    if (set.isEmpty()) openedAt[pkg] = ev.timeStamp
                    set += cls
                }
                PAUSED, STOPPED -> {
                    if (set.remove(cls) && set.isEmpty()) add(openedAt[pkg] ?: ev.timeStamp, ev.timeStamp)
                }
            }
        }
        // Still on screen at the end of the range.
        open.forEach { (pkg, set) -> if (set.isNotEmpty()) add(openedAt[pkg] ?: to, to) }
        return out
    }

    /** The app most recently brought to the front (from usage records), or null without Usage Access. */
    fun lastResumedPackage(now: Long = System.currentTimeMillis()): String? {
        if (!hasUsageAccess(app)) return null
        val usm = app.getSystemService(UsageStatsManager::class.java) ?: return null
        val events = runCatching { usm.queryEvents(now - 3_600_000L, now) }.getOrNull() ?: return null
        val ev = UsageEvents.Event()
        var last: String? = null
        while (events.hasNextEvent()) {
            events.getNextEvent(ev)
            if (ev.eventType == RESUMED) last = ev.packageName
        }
        return last
    }

    /** Minutes [a] was on screen between [from] and [to], or null without Usage Access. */
    fun usageMinutes(a: GuardedApp, from: Long, to: Long): Int? {
        if (!hasUsageAccess(app)) return null
        return usageIntervals(a.packages, from, to)?.sumOf { it.last - it.first }?.let { (it / 60_000).toInt() }
    }

    /**
     * When any social app was on screen between [from] and [to]: from usage records if allowed,
     * otherwise from the lock service's own log. Null when neither source is available.
     */
    fun foregroundIntervals(from: Long, to: Long): List<LongRange>? {
        val all = GuardedApp.entries.flatMap { it.packages }.toSet()
        if (hasUsageAccess(app)) usageIntervals(all, from, to)?.let { return it }
        if (!serviceEnabled(app)) return null
        val live = GuardedApp.entries.mapNotNull { a ->
            prefs.getLong(k(a, "fbSince"), 0).takeIf { it > 0 }?.let { it..to }
        }
        return (readLog() + live).filter { it.last > from && it.first < to }
    }

    /** Is a focus session running right now? Used by the optional focus lock. */
    fun focusActive(): Boolean {
        val t = com.example.producitivityapp.timer.TimerEngine.state.value
        val pomodoroFocus = t.pomodoro.running && t.pomodoro.phase == com.example.producitivityapp.timer.PomoPhase.FOCUS
        val raidClock = t.raid != null && (t.countdown.running || t.stopwatch.running)
        return pomodoroFocus || raidClock
    }

    // UsageEvents constants (ACTIVITY_RESUMED = MOVE_TO_FOREGROUND = 1, ACTIVITY_PAUSED = 2, ACTIVITY_STOPPED = 23).
    private const val RESUMED = 1
    private const val PAUSED = 2
    private const val STOPPED = 23

    // ---------------------------------------------------------------- permissions

    fun hasUsageAccess(ctx: Context): Boolean {
        val ops = ctx.getSystemService(AppOpsManager::class.java) ?: return false
        val mode = if (Build.VERSION.SDK_INT >= 29) {
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        } else {
            @Suppress("DEPRECATION")
            ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun serviceEnabled(ctx: Context): Boolean {
        val enabled = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        val me = ComponentName(ctx, YtGuardService::class.java)
        return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
    }

    // ---------------------------------------------------------------- notifications

    private fun canNotify() = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun openShop() = PendingIntent.getActivity(
        app, 3010,
        Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, "shop")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Live countdown while [a] is open. */
    internal fun showPassNotification(a: GuardedApp, remaining: Long) {
        if (!canNotify()) return
        val n = NotificationCompat.Builder(app, CHANNEL_PASS)
            .setSmallIcon(R.drawable.ic_stat_system)
            .setColor(a.argb.toInt())
            .setContentTitle("[ SYSTEM ] ${a.label} gate open")
            .setContentText("Time left on your pass")
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setWhen(System.currentTimeMillis() + remaining)
            .setShowWhen(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(openShop())
            .build()
        app.getSystemService(NotificationManager::class.java).notify(NOTIF_PASS, n)
    }

    /** Shown while YouTube is open for study during a focus session. */
    internal fun showStudyNotification() {
        if (!canNotify()) return
        val n = NotificationCompat.Builder(app, CHANNEL_PASS)
            .setSmallIcon(R.drawable.ic_stat_system)
            .setColor(GuardedApp.YOUTUBE.argb.toInt())
            .setContentTitle("[ SYSTEM ] Study mode")
            .setContentText("YouTube is free while you focus. Shorts are sealed.")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .build()
        app.getSystemService(NotificationManager::class.java).notify(NOTIF_PASS, n)
    }

    internal fun hidePassNotification() {
        app.getSystemService(NotificationManager::class.java).cancel(NOTIF_PASS)
    }

    internal fun alert(a: GuardedApp, title: String, text: String) {
        if (!canNotify()) return
        val n = NotificationCompat.Builder(app, CHANNEL_ALERT)
            .setSmallIcon(R.drawable.ic_stat_system)
            .setColor(a.argb.toInt())
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openShop())
            .build()
        app.getSystemService(NotificationManager::class.java).notify(NOTIF_ALERT + a.ordinal, n)
    }
}
