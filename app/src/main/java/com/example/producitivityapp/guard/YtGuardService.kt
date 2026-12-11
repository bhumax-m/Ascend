package com.example.producitivityapp.guard

import android.accessibilityservice.AccessibilityService
import android.app.ActivityManager
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.producitivityapp.data.GuardedApp

/**
 * The app lock. Watches which app is in front; while a guarded app's lock is on, it may only stay
 * open while its pass has time left. When the time runs out (or there is no pass) the app is
 * covered by the "Gate sealed" screen and its process is killed.
 *
 * During a focus session YouTube can stay open for study (free of charge). Shorts and Reels are
 * spotted by the view ids of their full-screen players and closed with Back; keep reopening them
 * and the app is closed. Screen content is only inspected inside YouTube and Instagram, only while
 * Shorts blocking is active, and nothing is stored or sent anywhere.
 *
 * (The class keeps its original name so an already-enabled accessibility toggle stays on.)
 */
class YtGuardService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private var current: GuardedApp? = null
    private var lastBlock = 0L
    private var lastScan = 0L
    private var lastBack = 0L
    private val strikes = ArrayDeque<Long>()
    private var studying = false
    private val tick = Runnable { safely { check() } }

    companion object {
        @Volatile private var instance: YtGuardService? = null

        /**
         * The only apps the service hears from: the guarded social apps, plus browsers while the
         * adult-site blocker is on. Banking and UPI apps are never in it.
         */
        fun watchedPackages(blockAdult: Boolean): Set<String> =
            GuardedApp.entries.flatMap { it.packages }.toSet() + if (blockAdult) AdultFilter.urlBarIds.keys else emptySet()

        val running get() = instance != null

        /**
         * Switches the lock service off (for UPI / banking apps that refuse to open while any
         * accessibility service is on) and leaves a notification to switch it back on.
         * Returns false if the service isn't running.
         */
        /** Switches the running service off (see [LockPause]). False if it isn't running. */
        fun turnOff(): Boolean {
            val s = instance ?: return false
            s.safely { s.disableSelf() }
            instance = null
            return true
        }
    }

    /** Re-applies the watch list when the adult-site blocker is switched on or off. */
    private val prefWatch = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "blockAdult") safely { applyWatchList() }
    }

    private fun applyWatchList() {
        val info = serviceInfo ?: return
        info.packageNames = watchedPackages(com.example.producitivityapp.prefs.UserPrefs.blockAdult.value).toTypedArray()
        serviceInfo = info
    }

    override fun onServiceConnected() {
        instance = this
        AppGuard.init(this)
        AppGuard.resetLiveTracking()
        safely { applyWatchList() }
        getSharedPreferences("settings", MODE_PRIVATE).registerOnSharedPreferenceChangeListener(prefWatch)
        // Back on (by hand or automatically): any payment pause is over.
        LockPause.clear(this)
        // If Android restarted the service while a guarded app was open, pick it up right away
        // instead of waiting for the next window change.
        handler.postDelayed({
            safely {
                val pkg = rootInActiveWindow?.packageName?.toString() ?: return@safely
                GuardedApp.forPackage(pkg)?.let { current = it; AppGuard.onForeground(it, true); check() }
            }
        }, 500)
    }

    /**
     * Android switches an accessibility service off for good if it crashes, which would silently
     * end every lock. Nothing in here is allowed to throw.
     */
    private inline fun safely(block: () -> Unit) {
        try { block() } catch (t: Throwable) { android.util.Log.e("YtGuard", "lock error", t) }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) = safely { handle(event) }

    private fun handle(event: AccessibilityEvent) {
        val pkg = event.packageName?.toString() ?: return
        // Adult sites: read only the address bar of known browsers, at most every 600 ms.
        if (com.example.producitivityapp.prefs.UserPrefs.blockAdult.value && pkg in AdultFilter.urlBarIds) {
            val t = SystemClock.uptimeMillis()
            if (t - lastUrlScan >= 600) {
                lastUrlScan = t
                if (AdultFilter.isBlocked(addressBar(pkg))) blockAdult()
            }
        }
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            if (isOverlay(pkg)) return
            val now = GuardedApp.forPackage(pkg)
            if (now != current) {
                current?.let { AppGuard.onForeground(it, false) }
                now?.let { AppGuard.onForeground(it, true) }
                current = now
            }
            if (current != null) check() else leave()
        }
        // Shorts / Reels: look at the screen only inside those two apps, at most every 500 ms.
        val a = current ?: return
        if (GuardedApp.forPackage(pkg) != a || !AppGuard.blockShorts(a)) return
        val t = SystemClock.uptimeMillis()
        if (t - lastScan < 500) return
        lastScan = t
        if (inShortsPlayer(a)) closeShorts(a)
    }

    /** System UI, the keyboard and similar windows float over apps without replacing them. */
    private fun isOverlay(pkg: String): Boolean {
        if (pkg == "com.android.systemui" || pkg == "android") return true
        val ime = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
        return ime != null && ime.substringBefore('/') == pkg
    }

    private fun leave() {
        handler.removeCallbacks(tick)
        setStudying(false)
        AppGuard.hidePassNotification()
    }

    private fun setStudying(on: Boolean) {
        // Always pass "off" through: a restarted service starts with studying = false but the
        // saved study stretch may still be open.
        if (on == studying && on) return
        studying = on
        AppGuard.setStudying(on)
    }

    /**
     * Is [a] really still on screen? The service no longer hears when you switch to an app it
     * doesn't watch (home screen, UPI…), so it looks before acting.
     */
    private fun inFront(a: GuardedApp): Boolean {
        val pkg = rootInActiveWindow?.packageName?.toString()
        if (pkg != null) return pkg in a.packages || isOverlay(pkg)
        return AppGuard.lastResumedPackage()?.let { it in a.packages } ?: true
    }

    /** Re-check soon; at least every 5 s while a guarded app is open, to notice when it's left. */
    private fun recheck(ms: Long) = handler.postDelayed(tick, ms.coerceAtMost(5_000))

    private fun check() {
        handler.removeCallbacks(tick)
        val a = current ?: return
        if (!inFront(a)) {
            AppGuard.onForeground(a, false)
            current = null
            leave()
            return
        }
        val focusLock = com.example.producitivityapp.prefs.UserPrefs.focusLock.value
        // Study mode: during a focus session YouTube is allowed and free; Shorts are still sealed.
        if (AppGuard.studyMode(a)) {
            setStudying(true)
            AppGuard.showStudyNotification()
            recheck(15_000)
            return
        }
        setStudying(false)
        // Optional focus lock: every social app stays shut while a focus session runs, pass or not.
        if (focusLock && AppGuard.focusActive()) { block(a, focus = true); return }
        if (!AppGuard.lockEnabled(a)) {
            AppGuard.hidePassNotification()
            // Keep watching so a focus session started later still closes the app / blocks Shorts.
            if (focusLock || AppGuard.blockShorts(a) || a == GuardedApp.YOUTUBE) recheck(15_000)
            return
        }
        val rem = AppGuard.remainingMs(a)
        if (rem <= 0) { block(a); return }
        AppGuard.showPassNotification(a, rem)
        if (rem <= 60_000 && !AppGuard.warned(a)) {
            AppGuard.setWarned(a)
            AppGuard.alert(a, "[ SYSTEM ] The gate is closing", "Less than a minute of ${a.label} time left.")
        }
        // Re-check often near the end so the cut-off lands on time.
        recheck(if (rem < 20_000) rem.coerceAtLeast(250) else minOf(rem - 10_000, 15_000))
    }

    // ---------------------------------------------------------------- Shorts / Reels

    private val shortsIds = mapOf(
        GuardedApp.YOUTUBE to listOf("reel_recycler", "reel_player_page_container", "reel_watch_player", "reel_time_bar", "shorts_player", "shorts_container"),
        GuardedApp.INSTAGRAM to listOf("clips_viewer_view_pager", "clips_video_container", "clips_viewer_container", "reel_viewer_media_container"),
    )

    /** True if the full-screen Shorts / Reels player is on screen. Walks at most a few hundred nodes. */
    private fun inShortsPlayer(a: GuardedApp): Boolean {
        val ids = shortsIds[a] ?: return false
        val root = rootInActiveWindow ?: return false
        // Fast path: ask for the known ids directly.
        a.packages.forEach { pkg ->
            ids.forEach { id ->
                val found = runCatching { root.findAccessibilityNodeInfosByViewId("$pkg:id/$id") }.getOrNull()
                if (!found.isNullOrEmpty() && found.any { it.isVisibleToUser }) return true
            }
        }
        // Slow path: any visible node whose id mentions a reel/shorts player.
        var seen = 0
        val stack = ArrayDeque<AccessibilityNodeInfo>()
        stack.addLast(root)
        while (stack.isNotEmpty() && seen < 400) {
            val n = stack.removeLast()
            seen++
            val id = n.viewIdResourceName?.substringAfter(":id/")
            if (id != null && n.isVisibleToUser && (id.startsWith("reel_") || id.startsWith("shorts_") || id.startsWith("clips_viewer"))) return true
            for (i in 0 until n.childCount) n.getChild(i)?.let { stack.addLast(it) }
        }
        return false
    }

    /** Back out of the Shorts player. Three times in two minutes and the app is closed. */
    private fun closeShorts(a: GuardedApp) {
        val now = System.currentTimeMillis()
        if (now - lastBack < 1200) return
        lastBack = now
        performGlobalAction(GLOBAL_ACTION_BACK)
        while (strikes.isNotEmpty() && now - strikes.first() > 120_000) strikes.removeFirst()
        strikes.addLast(now)
        val what = if (a == GuardedApp.YOUTUBE) "Shorts" else "Reels"
        if (strikes.size >= 3) {
            strikes.clear()
            block(a, focus = true, reason = "$what again. ${a.label} is closed for now. Back to work, hunter.")
        } else {
            AppGuard.alert(
                a, "[ SYSTEM ] $what sealed",
                if (AppGuard.focusActive()) "$what are blocked during your focus session. Stick to what you came for."
                else "$what are blocked. You turned this on in Settings.",
            )
        }
    }

    // ---------------------------------------------------------------- adult sites

    private var lastUrlScan = 0L
    private var lastAdultBlock = 0L

    /** The text in a browser's address bar, if it can be found. */
    private fun addressBar(pkg: String): String? {
        val root = rootInActiveWindow ?: return null
        AdultFilter.urlBarIds[pkg]?.forEach { id ->
            val nodes = runCatching { root.findAccessibilityNodeInfosByViewId("$pkg:id/$id") }.getOrNull()
            nodes?.firstOrNull { it.isVisibleToUser }?.text?.toString()?.let { return it }
        }
        return null
    }

    /** Leaves the page and covers the browser with the sealed-gate screen. */
    private fun blockAdult() {
        val now = System.currentTimeMillis()
        if (now - lastAdultBlock < 2500) return
        lastAdultBlock = now
        performGlobalAction(GLOBAL_ACTION_BACK)
        startActivity(
            Intent(this, BlockActivity::class.java)
                .putExtra(BlockActivity.EXTRA_ADULT, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        )
    }

    // ---------------------------------------------------------------- closing an app

    private fun block(a: GuardedApp, focus: Boolean = false, reason: String? = null) {
        val now = System.currentTimeMillis()
        if (now - lastBlock < 1500) return
        // Never cover an app the player has already switched to (a payment, say).
        if (!inFront(a)) { current = null; leave(); return }
        lastBlock = now
        setStudying(false)
        // A focus block never burns the pass; it just keeps the app shut until the session ends.
        val expired = !focus && AppGuard.hasPass(a)
        if (expired) AppGuard.endPass(a)
        AppGuard.hidePassNotification()
        AppGuard.alert(
            a, if (focus) "[ SYSTEM ] Focus lock" else "[ SYSTEM ] ${a.label} gate sealed",
            reason ?: when {
                focus -> "${a.label} is shut while your focus session runs."
                expired -> "Your ${a.label} time is spent. Buy more in the Shop."
                else -> "${a.label} is locked. Buy ${a.label} time in the Shop."
            },
        )
        // Cover the app with our own screen (videos stop without going picture-in-picture)…
        startActivity(
            Intent(this, BlockActivity::class.java)
                .putExtra(BlockActivity.EXTRA_EXPIRED, expired)
                .putExtra(BlockActivity.EXTRA_FOCUS, focus)
                .putExtra(BlockActivity.EXTRA_APP, a.name)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        )
        // …and if it is somehow still in front, fall back to the home screen.
        handler.postDelayed({ safely { if (current == a) performGlobalAction(GLOBAL_ACTION_HOME) } }, 700)
        // Then force-close it once it is in the background.
        handler.postDelayed({ safely { kill(a) } }, 1200)
        handler.postDelayed({ safely { kill(a) } }, 3500)
    }

    private fun kill(a: GuardedApp) {
        val am = getSystemService(ActivityManager::class.java) ?: return
        a.packages.forEach { runCatching { am.killBackgroundProcesses(it) } }
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        if (instance === this) instance = null
        runCatching { getSharedPreferences("settings", MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(prefWatch) }
        handler.removeCallbacksAndMessages(null)
        setStudying(false)
        super.onDestroy()
    }
}
