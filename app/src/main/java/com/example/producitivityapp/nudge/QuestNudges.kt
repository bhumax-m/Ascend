package com.example.producitivityapp.nudge

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.producitivityapp.MainActivity
import com.example.producitivityapp.R
import com.example.producitivityapp.data.GameLogic
import com.example.producitivityapp.data.Quest
import com.example.producitivityapp.data.Stat
import com.example.producitivityapp.data.Storage
import com.example.producitivityapp.timer.TimerEngine
import java.time.LocalDate
import java.time.ZoneId
import kotlin.random.Random

/**
 * Occasional reminders through the day about quests that are still open (daily and one-time).
 * Each one is either about a single quest, worded for what it trains, or a general
 * "you have N quests left" message. The evening one warns about the daily penalty.
 */
object QuestNudges {
    const val CHANNEL = "quest_nudges"
    private const val NOTIF_ID = 3100

    /** Minutes after midnight for each reminder slot; each gets up to ±30 min of jitter. */
    private val SLOTS = listOf(11 * 60, 15 * 60, 18 * 60 + 30, 21 * 60)

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
    fun enabled(ctx: Context) = prefs(ctx).getBoolean("nudges", true)

    fun setEnabled(ctx: Context, on: Boolean) {
        prefs(ctx).edit().putBoolean("nudges", on).apply()
        schedule(ctx)
    }

    // ---------------------------------------------------------------- pure parts (tested)

    /** When slot [slot] fires on [day], in minutes after midnight (stable for that day). */
    fun slotMinute(day: Long, slot: Int): Int =
        SLOTS[slot] + Random(day * 31 + slot).nextInt(-30, 31)

    /** The next reminder time after [now]. */
    fun nextAt(now: Long, zone: ZoneId = ZoneId.systemDefault()): Pair<Long, Int> {
        val today = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate().toEpochDay()
        for (day in today..today + 1) {
            val midnight = LocalDate.ofEpochDay(day).atStartOfDay(zone).toInstant().toEpochMilli()
            SLOTS.indices.forEach { s ->
                val at = midnight + slotMinute(day, s) * 60_000L
                if (at > now + 60_000) return at to s
            }
        }
        error("unreachable")
    }

    data class Nudge(val title: String, val text: String)

    /**
     * Builds the reminder for the quests still open, or null if there are none.
     * [last] is the evening slot, which warns about unfinished dailies.
     */
    fun compose(open: List<Quest>, last: Boolean, rnd: Random): Nudge? {
        if (open.isEmpty()) return null
        val dailies = open.filter { it.daily }
        val n = open.size
        val s = if (n == 1) "" else "s"
        if (last && dailies.isNotEmpty()) {
            val d = dailies.size
            return Nudge(
                "[ WARNING ] Daily quest${if (d == 1) "" else "s"} incomplete",
                "$d daily quest${if (d == 1) "" else "s"} left. Clear ${if (d == 1) "it" else "them"} before midnight or face the penalty.",
            )
        }
        // A good mix: about half about one quest, half a general count.
        return if (rnd.nextBoolean()) {
            val q = (if (dailies.isNotEmpty() && rnd.nextInt(3) > 0) dailies else open).random(rnd)
            val line = when (q.stat) {
                Stat.STR -> listOf("Your muscles are waiting.", "Strength is earned, not given.", "The weak stay weak. Get moving.")
                Stat.VIT -> listOf("Take care of the body that carries you.", "Recover your strength.", "Vitality is built one habit at a time.")
                Stat.AGI -> listOf("Move, hunter.", "Stay sharp. Stay quick.", "A few minutes of motion. Go.")
                Stat.INT -> listOf("Sharpen your mind.", "Knowledge is a weapon. Pick it up.", "Ten focused minutes beat none.")
                Stat.SEN -> listOf("Pause. Breathe. Focus.", "Your senses grow in stillness.", "Make time for what matters.")
            }.random(rnd)
            Nudge(
                "[ SYSTEM ] ${q.title}",
                "$line \"${q.title}\" (${q.difficulty.name}-rank${if (q.daily) ", daily" else ""}) is still open." +
                    if (n > 1) " $n quests left today." else "",
            )
        } else {
            val text = listOf(
                "You have $n quest$s left today.",
                "$n gate$s remain open. The System is watching.",
                "$n quest$s stand between you and today's rewards.",
                if (n == 1) "Only one quest left. Finish it." else "$n quests left. Clear one now.",
            ).random(rnd)
            Nudge("[ SYSTEM ] Quests remaining", text + if (dailies.isNotEmpty()) " (${dailies.size} daily)" else "")
        }
    }

    // ---------------------------------------------------------------- Android parts

    private fun pending(ctx: Context, slot: Int) = PendingIntent.getBroadcast(
        ctx, 3101, Intent(ctx, NudgeReceiver::class.java).putExtra("slot", slot),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun schedule(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        if (!enabled(ctx)) { am.cancel(pending(ctx, 0)); return }
        val (at, slot) = nextAt(System.currentTimeMillis())
        // Inexact on purpose: these are gentle nudges, and the phone can batch them.
        am.setWindow(AlarmManager.RTC_WAKEUP, at, 10 * 60_000L, pending(ctx, slot))
    }

    internal fun fire(ctx: Context, slot: Int) {
        try {
            if (!enabled(ctx) || TimerEngine.appInForeground) return
            var state = Storage(ctx).load()
            if (state.player == null) return
            // Count against today, even if the app hasn't been opened since midnight.
            state = GameLogic.rollover(state, LocalDate.now().toEpochDay()).state
            if (state.onVacation(LocalDate.now().toEpochDay())) return
            val nudge = compose(state.quests.filter { !it.done }, slot == SLOTS.lastIndex, Random.Default) ?: return
            post(ctx, nudge)
        } finally {
            schedule(ctx)
        }
    }

    private fun post(ctx: Context, n: Nudge) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Quest reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Occasional reminders about quests you haven't cleared today"
            }
        )
        val open = PendingIntent.getActivity(
            ctx, 3102,
            Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, "dungeons")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        nm.notify(
            NOTIF_ID,
            NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_system)
                .setColor(0xFF3FA9FF.toInt())
                .setContentTitle(n.title)
                .setContentText(n.text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(n.text))
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setAutoCancel(true)
                .setContentIntent(open)
                .build(),
        )
    }
}

class NudgeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        QuestNudges.fire(context, intent.getIntExtra("slot", 0))
    }
}
