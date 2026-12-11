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
import com.example.producitivityapp.data.GameState
import com.example.producitivityapp.data.Habit
import com.example.producitivityapp.data.HabitFreq
import com.example.producitivityapp.data.HabitLogic
import com.example.producitivityapp.data.Storage
import com.example.producitivityapp.schedule.AlarmRingService
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Reminders for habits still open today: several notifications through the day and, if the
 * habit asks for them, one or two loud alarms in the evening. Every reminder has buttons to mark
 * the habit done, silence it for today, or turn its reminders off.
 */
object HabitReminders {
    const val CHANNEL = "habit_reminders"
    private const val NOTIF_BASE = 3300
    private const val REQ_FIRE = 3299

    const val ACTION_DONE = "habit_done"
    const val ACTION_MUTE_TODAY = "habit_mute_today"
    const val ACTION_MUTE_HABIT = "habit_mute"

    /** When a habit with no set time starts being reminded. */
    const val DEFAULT_START = 10 * 60
    private const val LAST_NOTIFICATION = 22 * 60 + 30

    data class Slot(val habitId: Long, val minute: Int, val alarm: Boolean)

    /** Today's reminder times for one habit (minutes after midnight). Pure, for tests. */
    fun slotsFor(h: Habit): List<Slot> {
        val start = if (h.time >= 0) h.time else DEFAULT_START
        val notes = mutableListOf<Int>()
        listOf(start, start + 180, 18 * 60 + 30, 20 * 60 + 30).sorted().forEach { m ->
            if (m in start..LAST_NOTIFICATION && notes.none { kotlin.math.abs(it - m) < 60 }) notes += m
        }
        val alarmTimes = when (h.alarms) {
            0 -> emptyList()
            1 -> listOf(maxOf(21 * 60 + 15, start + 60))
            else -> listOf(maxOf(21 * 60, start + 60), maxOf(22 * 60 + 15, start + 120))
        }.map { it.coerceAtMost(23 * 60 + 45) }.distinct()
        return notes.map { Slot(h.id, it, false) } + alarmTimes.map { Slot(h.id, it, true) }
    }

    /** Habits that still need a reminder today. */
    fun open(state: GameState, today: Long, weekStart: Int): List<Habit> =
        if (state.onVacation(today)) emptyList()
        else state.habits.filter {
            it.remind && it.mutedDay != today && today !in it.done && HabitLogic.isDueOn(it, today, weekStart)
        }

    /** The next reminder after [nowMin] today, or null. */
    fun next(state: GameState, today: Long, nowMin: Int, weekStart: Int): Slot? =
        open(state, today, weekStart).flatMap { slotsFor(it) }.filter { it.minute > nowMin }.minByOrNull { it.minute }

    // ---------------------------------------------------------------- scheduling

    private fun weekStart(ctx: Context) = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE).getInt("weekStart", 1)

    private fun firePending(ctx: Context, slot: Slot?) = PendingIntent.getBroadcast(
        ctx, REQ_FIRE,
        Intent(ctx, HabitReminderReceiver::class.java).setAction("fire")
            .putExtra("habit", slot?.habitId ?: 0L).putExtra("alarm", slot?.alarm ?: false),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Arms the single next reminder. Called whenever the game state is saved. */
    fun schedule(ctx: Context, state: GameState) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone).toEpochDay()
        val now = LocalTime.now(zone)
        val nowMin = now.hour * 60 + now.minute
        val ws = weekStart(ctx)
        // Plan against today, even if the app hasn't rolled over yet.
        val s = if (state.lastResetDay < today) GameLogic.rollover(state, today, ws).state else state
        var slot = next(s, today, nowMin, ws)
        var day = today
        if (slot == null) {
            // Nothing left today: first reminder tomorrow (habits not done yet, so all of them).
            slot = open(s.copy(lastResetDay = today + 1), today + 1, ws).flatMap { slotsFor(it) }.minByOrNull { it.minute }
            day = today + 1
        }
        val pi = firePending(ctx, slot)
        if (slot == null) { am.cancel(pi); return }
        val at = LocalDate.ofEpochDay(day).atStartOfDay(zone).toInstant().toEpochMilli() + slot.minute * 60_000L
        runCatching {
            val exact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
            when {
                slot.alarm && exact -> am.setAlarmClock(AlarmManager.AlarmClockInfo(at, pi), pi)
                exact -> am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
                else -> am.setWindow(AlarmManager.RTC_WAKEUP, at, 5 * 60_000L, pi)
            }
        }
    }

    internal fun fire(ctx: Context, habitId: Long, alarm: Boolean) {
        val storage = Storage(ctx)
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone).toEpochDay()
        val ws = weekStart(ctx)
        var state = storage.load()
        try {
            if (state.player == null) return
            state = GameLogic.rollover(state, today, ws).state
            val h = open(state, today, ws).find { it.id == habitId } ?: return
            val streak = HabitLogic.streak(h, today, ws)
            val missedYesterday = h.freq != HabitFreq.WEEKLY && HabitLogic.missRun(h, today - 1) == 1
            val title = if (alarm) h.name else "[ SYSTEM ] ${h.name}"
            val text = compose(h, streak, missedYesterday, LocalTime.now(zone).hour)
            if (alarm) AlarmRingService.start(ctx, title, text, h.argb.toInt(), habitId)
            else post(ctx, h, title, text)
        } finally {
            schedule(ctx, state)
        }
    }

    /** Reminder wording: the habit's own blueprint, streak at stake, and never-miss-twice. */
    fun compose(h: Habit, streak: Int, missedYesterday: Boolean, hour: Int): String {
        val unit = HabitLogic.streakUnit(h)
        val amount = HabitLogic.amountText(h).let { if (it.isBlank()) "" else " ($it)" }
        val lines = buildList {
            HabitLogic.blueprint(h)?.let { add(it) }
            if (h.form == com.example.producitivityapp.data.HabitForm.BUNDLE && h.want.isNotBlank()) add("${h.want.replaceFirstChar { it.uppercase() }} is waiting on the other side.")
            when {
                missedYesterday -> add("You missed it yesterday. Never miss twice: a second miss costs gold and ${h.stat.label}.")
                streak >= 3 -> add("Your $streak-$unit streak is on the line.")
                hour >= 20 -> add("The day is almost over. Even a lite version keeps the streak.")
                else -> add(listOf("Small steps, every day.", "Show up. That's the habit.", "Two minutes is enough to start.").random())
            }
        }
        return "${h.name}$amount · " + lines.joinToString(" ")
    }

    private fun canNotify(ctx: Context) = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun ensureChannel(ctx: Context) {
        ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Habit reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Reminders for habits you haven't done yet today"
            }
        )
    }

    fun actionIntent(ctx: Context, action: String, habitId: Long): PendingIntent = PendingIntent.getBroadcast(
        ctx, 34_000 + (habitId % 10_000).toInt() * 4 + listOf(ACTION_DONE, ACTION_MUTE_TODAY, ACTION_MUTE_HABIT).indexOf(action),
        Intent(ctx, HabitReminderReceiver::class.java).setAction(action).putExtra("habit", habitId),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun post(ctx: Context, h: Habit, title: String, text: String) {
        if (!canNotify(ctx)) return
        ensureChannel(ctx)
        val open = PendingIntent.getActivity(
            ctx, 3298,
            Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, "habits")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        ctx.getSystemService(NotificationManager::class.java).notify(
            notifId(h.id),
            NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_system)
                .setColor(h.argb.toInt())
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setAutoCancel(true)
                .setContentIntent(open)
                .addAction(0, "✓ Done", actionIntent(ctx, ACTION_DONE, h.id))
                .addAction(0, "Not today", actionIntent(ctx, ACTION_MUTE_TODAY, h.id))
                .addAction(0, "Stop reminders", actionIntent(ctx, ACTION_MUTE_HABIT, h.id))
                .build(),
        )
    }

    private fun notifId(habitId: Long) = NOTIF_BASE + (habitId % 500).toInt()

    /** A button on a reminder or alarm: done / not today / stop reminders for this habit. */
    fun act(ctx: Context, action: String, habitId: Long) {
        val op = when (action) {
            ACTION_DONE -> "H+"
            ACTION_MUTE_TODAY -> "MT"
            ACTION_MUTE_HABIT -> "MF"
            else -> return
        }
        ctx.getSystemService(NotificationManager::class.java).cancel(notifId(habitId))
        if (AlarmRingService.ringing.value?.habitId == habitId) AlarmRingService.dismiss(ctx)
        com.example.producitivityapp.data.QuickActions.perform(ctx, "$op:$habitId")
    }
}

class HabitReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val habit = intent.getLongExtra("habit", 0)
        when (val a = intent.action) {
            "fire" -> HabitReminders.fire(context, habit, intent.getBooleanExtra("alarm", false))
            null -> {}
            else -> HabitReminders.act(context, a, habit)
        }
    }
}
