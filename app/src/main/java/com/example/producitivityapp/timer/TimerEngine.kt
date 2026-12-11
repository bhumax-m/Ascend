package com.example.producitivityapp.timer

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

enum class PomoPhase(val label: String) {
    FOCUS("Focus"),
    SHORT_BREAK("Short Break"),
    LONG_BREAK("Long Break"),
}

data class StopwatchState(
    val running: Boolean = false,
    val accumulated: Long = 0,
    val startedAt: Long = 0,
    val laps: List<Long> = emptyList(),
) {
    fun elapsed(now: Long) = accumulated + if (running) now - startedAt else 0
    val active get() = running || accumulated > 0
}

data class CountdownState(
    val duration: Long = 5 * 60_000L,
    val running: Boolean = false,
    val endAt: Long = 0,
    val remaining: Long = 5 * 60_000L,
) {
    fun remaining(now: Long) = if (running) (endAt - now).coerceAtLeast(0) else remaining
    val active get() = running || (remaining in 1 until duration)
}

data class PomodoroState(
    val focusMin: Int = 25,
    val shortMin: Int = 5,
    val longMin: Int = 15,
    val roundsUntilLong: Int = 4,
    val phase: PomoPhase = PomoPhase.FOCUS,
    /** Focus sessions finished in the current cycle. */
    val completedFocus: Int = 0,
    val running: Boolean = false,
    val endAt: Long = 0,
    val remaining: Long = 25 * 60_000L,
) {
    fun length(p: PomoPhase): Long = 60_000L * when (p) {
        PomoPhase.FOCUS -> focusMin
        PomoPhase.SHORT_BREAK -> shortMin
        PomoPhase.LONG_BREAK -> longMin
    }
    fun remaining(now: Long) = if (running) (endAt - now).coerceAtLeast(0) else remaining
    val atPhaseStart get() = !running && remaining == length(phase)
    val active get() = running || !atPhaseStart || completedFocus > 0 || phase != PomoPhase.FOCUS
    /** 1-based round within the cycle, for display. */
    val round get() = (completedFocus % roundsUntilLong) + if (phase == PomoPhase.FOCUS) 1 else 0
}

/** A dungeon currently being raided with one of the clocks. [mode] is a RaidMode name. */
data class RaidLink(val questId: Long, val title: String, val stat: String, val mode: String)

data class TimerState(
    val stopwatch: StopwatchState = StopwatchState(),
    val countdown: CountdownState = CountdownState(),
    val pomodoro: PomodoroState = PomodoroState(),
    val raid: RaidLink? = null,
    /** Focus sessions finished but not yet turned into EXP by the game. */
    val pendingFocus: Int = 0,
    val pendingNextPhase: String = "",
) {
    val anyActive get() = stopwatch.active || countdown.active || pomodoro.active
}

sealed interface TimerEvent {
    data object CountdownDone : TimerEvent
    data class BreakOver(val focusMinutes: Int) : TimerEvent
}

/**
 * Single source of truth for the stopwatch, countdown timer and pomodoro. State survives process
 * death (SharedPreferences), completion is driven by AlarmManager so it fires while the app is closed,
 * and [TimerService] mirrors everything into ongoing notifications.
 */
object TimerEngine {
    const val ALARM_COUNTDOWN = "com.example.producitivityapp.ALARM_COUNTDOWN"
    const val ALARM_POMODORO = "com.example.producitivityapp.ALARM_POMODORO"

    private lateinit var app: Context
    private val _state = MutableStateFlow(TimerState())
    val state: StateFlow<TimerState> = _state
    private val _events = MutableSharedFlow<TimerEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<TimerEvent> = _events

    @Volatile var appInForeground = false

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        _state.value = load()
        catchUp()
        scheduleAlarms()
        TimerService.sync(app)
    }

    private fun now() = System.currentTimeMillis()

    private fun update(transform: (TimerState) -> TimerState) {
        val next = transform(_state.value)
        if (next == _state.value) return
        _state.value = next
        save(next)
        scheduleAlarms()
        TimerService.sync(app)
    }

    // ---------------------------------------------------------------- stopwatch
    fun swToggle() = if (_state.value.stopwatch.running) swPause() else swStart()

    fun swStart() = update { s ->
        if (s.stopwatch.running) s else s.copy(stopwatch = s.stopwatch.copy(running = true, startedAt = now()))
    }

    fun swPause() = update { s ->
        val sw = s.stopwatch
        if (!sw.running) s else s.copy(stopwatch = sw.copy(running = false, accumulated = sw.elapsed(now())))
    }

    fun swLap() = update { s ->
        val sw = s.stopwatch
        if (!sw.active) s else s.copy(stopwatch = sw.copy(laps = sw.laps + sw.elapsed(now())))
    }

    fun swReset() = update { it.copy(stopwatch = StopwatchState()) }

    // ---------------------------------------------------------------- countdown
    fun cdToggle() = if (_state.value.countdown.running) cdPause() else cdStart()

    fun cdSetDuration(ms: Long) = update { s ->
        if (s.countdown.running) s
        else s.copy(countdown = s.countdown.copy(duration = ms.coerceIn(1_000L, 24 * 3_600_000L), remaining = ms.coerceIn(1_000L, 24 * 3_600_000L)))
    }

    fun cdStart() = update { s ->
        val cd = s.countdown
        if (cd.running) s else {
            val rem = if (cd.remaining <= 0) cd.duration else cd.remaining
            s.copy(countdown = cd.copy(running = true, remaining = rem, endAt = now() + rem))
        }
    }

    fun cdPause() = update { s ->
        val cd = s.countdown
        if (!cd.running) s else s.copy(countdown = cd.copy(running = false, remaining = cd.remaining(now())))
    }

    fun cdAdd(ms: Long) = update { s ->
        val cd = s.countdown
        if (cd.running) s.copy(countdown = cd.copy(endAt = cd.endAt + ms))
        else s.copy(countdown = cd.copy(remaining = cd.remaining + ms, duration = maxOf(cd.duration, cd.remaining + ms)))
    }

    fun cdReset() = update { s -> s.copy(countdown = s.countdown.copy(running = false, remaining = s.countdown.duration)) }

    // ---------------------------------------------------------------- pomodoro
    fun pomoToggle() = if (_state.value.pomodoro.running) pomoPause() else pomoStart()

    fun pomoStart() = update { s ->
        val p = s.pomodoro
        if (p.running) s else {
            val rem = if (p.remaining <= 0) p.length(p.phase) else p.remaining
            s.copy(pomodoro = p.copy(running = true, remaining = rem, endAt = now() + rem))
        }
    }

    fun pomoPause() = update { s ->
        val p = s.pomodoro
        if (!p.running) s else s.copy(pomodoro = p.copy(running = false, remaining = p.remaining(now())))
    }

    /** Ends the current phase early without rewards. */
    fun pomoSkip() = update { s ->
        val p = s.pomodoro
        val completed = if (p.phase == PomoPhase.FOCUS) p.completedFocus + 1 else p.completedFocus
        val next = nextPhase(p.phase, completed, p.roundsUntilLong)
        val len = p.length(next)
        s.copy(pomodoro = p.copy(phase = next, completedFocus = completed, running = p.running, remaining = len, endAt = now() + len))
    }

    fun pomoReset() = update { s ->
        val p = s.pomodoro
        s.copy(pomodoro = p.copy(phase = PomoPhase.FOCUS, completedFocus = 0, running = false, remaining = p.length(PomoPhase.FOCUS)))
    }

    fun pomoConfigure(focusMin: Int, shortMin: Int, longMin: Int, rounds: Int) = update { s ->
        val p = s.pomodoro.copy(
            focusMin = focusMin.coerceIn(1, 180),
            shortMin = shortMin.coerceIn(1, 60),
            longMin = longMin.coerceIn(1, 90),
            roundsUntilLong = rounds.coerceIn(1, 12),
        )
        // Only rewrite the clock if the current phase hasn't been started yet.
        val fresh = s.pomodoro.atPhaseStart
        s.copy(pomodoro = if (fresh) p.copy(remaining = p.length(p.phase)) else p)
    }

    fun linkQuest(id: Long, title: String, stat: String, mode: String) = update { s ->
        s.copy(raid = RaidLink(id, title, stat, mode))
    }

    fun unlinkQuest() = update { s -> s.copy(raid = null) }

    /** Hands pending focus sessions to the game exactly once. */
    fun consumeFocusRewards(): Pair<Int, String> {
        val s = _state.value
        if (s.pendingFocus <= 0) return 0 to ""
        update { it.copy(pendingFocus = 0) }
        return s.pendingFocus to s.pendingNextPhase
    }

    // ---------------------------------------------------------------- completion
    private fun nextPhase(finished: PomoPhase, completedFocus: Int, rounds: Int): PomoPhase =
        if (finished != PomoPhase.FOCUS) PomoPhase.FOCUS
        else if (completedFocus % rounds == 0) PomoPhase.LONG_BREAK
        else PomoPhase.SHORT_BREAK

    /** Called by the alarm receiver, and by the UI the moment a clock reaches zero. */
    fun checkExpired() {
        val s = _state.value
        val t = now() + 300
        if (s.countdown.running && s.countdown.endAt <= t) finishCountdown(alert = true)
        if (s.pomodoro.running && s.pomodoro.endAt <= t) advancePomodoro(alert = true)
    }

    private fun finishCountdown(alert: Boolean) {
        update { s -> s.copy(countdown = s.countdown.copy(running = false, remaining = 0)) }
        if (alert) {
            val raid = _state.value.raid?.takeIf { it.mode == "TIMER" }
            TimerNotifications.alert(
                app, "TIME'S UP",
                raid?.let { "Raid time over for \"${it.title}\". Open Ascend to clear the dungeon." } ?: "Your timer has finished.",
            )
            _events.tryEmit(TimerEvent.CountdownDone)
        }
    }

    private fun advancePomodoro(alert: Boolean) {
        val s = _state.value
        val p = s.pomodoro
        val finished = p.phase
        val completed = if (finished == PomoPhase.FOCUS) p.completedFocus + 1 else p.completedFocus
        val next = nextPhase(finished, completed, p.roundsUntilLong)
        val len = p.length(next)
        val base = maxOf(p.endAt, now() - len) // keep the schedule, but never start "in the past" by a full phase
        update {
            it.copy(
                pomodoro = p.copy(phase = next, completedFocus = completed, running = true, remaining = len, endAt = base + len),
                pendingFocus = if (finished == PomoPhase.FOCUS) it.pendingFocus + 1 else it.pendingFocus,
                pendingNextPhase = next.label,
            )
        }
        if (!alert) return
        if (finished == PomoPhase.FOCUS) {
            TimerNotifications.alert(app, "FOCUS COMPLETE", "${next.label} begins: ${len / 60_000} min. Open Ascend to claim your EXP.")
        } else {
            TimerNotifications.alert(app, "BREAK OVER", "Return to the dungeon. Focus for ${p.focusMin} min.")
            _events.tryEmit(TimerEvent.BreakOver(p.focusMin))
        }
    }

    /** After process death or a missed alarm, settle anything that expired while we were away. */
    private fun catchUp() {
        val t = now()
        if (_state.value.countdown.running && _state.value.countdown.endAt <= t) finishCountdown(alert = false)
        var guard = 0
        while (_state.value.pomodoro.running && _state.value.pomodoro.endAt <= t && guard++ < 50) advancePomodoro(alert = false)
    }

    // ---------------------------------------------------------------- alarms
    private fun scheduleAlarms() {
        val s = _state.value
        schedule(ALARM_COUNTDOWN, 1, if (s.countdown.running) s.countdown.endAt else null)
        schedule(ALARM_POMODORO, 2, if (s.pomodoro.running) s.pomodoro.endAt else null)
    }

    private fun schedule(action: String, code: Int, at: Long?) {
        val am = app.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(
            app, code,
            Intent(app, TimerAlarmReceiver::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        if (at == null) {
            am.cancel(pi)
            return
        }
        try {
            val exact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
            if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    // ---------------------------------------------------------------- persistence
    private val prefs get() = app.getSharedPreferences("timers", Context.MODE_PRIVATE)

    private fun save(s: TimerState) {
        val o = JSONObject()
            .put("sw", JSONObject().put("running", s.stopwatch.running).put("acc", s.stopwatch.accumulated)
                .put("start", s.stopwatch.startedAt).put("laps", JSONArray(s.stopwatch.laps)))
            .put("cd", JSONObject().put("dur", s.countdown.duration).put("running", s.countdown.running)
                .put("end", s.countdown.endAt).put("rem", s.countdown.remaining))
            .put("pomo", with(s.pomodoro) {
                JSONObject().put("f", focusMin).put("s", shortMin).put("l", longMin).put("r", roundsUntilLong)
                    .put("phase", phase.name).put("done", completedFocus).put("running", running)
                    .put("end", endAt).put("rem", remaining)
            })
            .put("raid", s.raid?.let { JSONObject().put("id", it.questId).put("t", it.title).put("s", it.stat).put("m", it.mode) })
            .put("pending", s.pendingFocus).put("pendingNext", s.pendingNextPhase)
        prefs.edit().putString("state", o.toString()).apply()
    }

    private fun load(): TimerState = runCatching {
        val o = JSONObject(prefs.getString("state", null) ?: return TimerState())
        val sw = o.getJSONObject("sw")
        val cd = o.getJSONObject("cd")
        val p = o.getJSONObject("pomo")
        val laps = sw.optJSONArray("laps")?.let { a -> (0 until a.length()).map { a.getLong(it) } } ?: emptyList()
        TimerState(
            stopwatch = StopwatchState(sw.getBoolean("running"), sw.getLong("acc"), sw.getLong("start"), laps),
            countdown = CountdownState(cd.getLong("dur"), cd.getBoolean("running"), cd.getLong("end"), cd.getLong("rem")),
            pomodoro = PomodoroState(
                focusMin = p.getInt("f"), shortMin = p.getInt("s"), longMin = p.getInt("l"), roundsUntilLong = p.getInt("r"),
                phase = PomoPhase.valueOf(p.getString("phase")), completedFocus = p.getInt("done"),
                running = p.getBoolean("running"), endAt = p.getLong("end"), remaining = p.getLong("rem"),
            ),
            raid = o.optJSONObject("raid")?.let { RaidLink(it.getLong("id"), it.getString("t"), it.getString("s"), it.getString("m")) },
            pendingFocus = o.optInt("pending"),
            pendingNextPhase = o.optString("pendingNext"),
        )
    }.getOrDefault(TimerState())
}
