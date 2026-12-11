package com.example.producitivityapp.schedule

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.producitivityapp.MainActivity
import com.example.producitivityapp.R
import com.example.producitivityapp.timer.TimerEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * Stores timetable events and keeps exactly one alarm armed: the next reminder that's due.
 * When it fires, every reminder that has come due is posted and the next one is armed.
 */
object ScheduleRepo {
    const val CHANNEL = "schedule_reminders"
    private const val ACTION_REMIND = "com.example.producitivityapp.SCHEDULE_REMIND"

    private lateinit var app: Context
    private val _events = MutableStateFlow<List<ScheduleEvent>>(emptyList())
    /** The player's own events (not course classes). */
    val events: StateFlow<List<ScheduleEvent>> = _events

    private val _courses = MutableStateFlow<List<Course>>(emptyList())
    val courses: StateFlow<List<Course>> = _courses

    private val _kinds = MutableStateFlow(EventKinds.defaults)
    /** Event types, built-in and custom. */
    val kinds: StateFlow<List<EventKind>> = _kinds

    private val _all = MutableStateFlow<List<ScheduleEvent>>(emptyList())
    /** Everything on the calendar: events plus every class of every course. */
    val all: StateFlow<List<ScheduleEvent>> = _all

    private val prefs get() = app.getSharedPreferences("schedule", Context.MODE_PRIVATE)

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        ensureChannel(app)
        _events.value = load()
        _courses.value = loadCourses()
        _kinds.value = loadKinds()
        rebuildAll()
        if (!prefs.contains("lastFired")) prefs.edit().putLong("lastFired", System.currentTimeMillis()).apply()
        reschedule()
    }

    private fun rebuildAll() {
        _all.value = _events.value + _courses.value.flatMap { it.toEvents() }
    }

    fun kindOf(e: ScheduleEvent) = EventKinds.resolve(e, _kinds.value)

    fun newId(): Long = (_events.value.maxOfOrNull { it.id } ?: 0L) + 1

    fun upsert(e: ScheduleEvent) = commit(_events.value.filterNot { it.id == e.id } + e)

    fun delete(id: Long) {
        commit(_events.value.filterNot { it.id == id })
    }

    /** Removes a single day from a repeating series (or one class of a course). */
    fun skip(id: Long, day: Long) {
        if (id < 0) {
            val idx = Course.sessionIndex(id)
            val courseId = Course.courseIdOf(id)
            _courses.value = _courses.value.map { c ->
                if (c.id != courseId) c
                else c.copy(sessions = c.sessions.mapIndexed { i, s -> if (i == idx) s.copy(skips = s.skips + day) else s })
            }
            commitCourses()
        } else {
            commit(_events.value.map { if (it.id == id) it.copy(skips = it.skips + day) else it })
        }
    }

    private fun commit(list: List<ScheduleEvent>) {
        _events.value = list.sortedWith(compareBy({ it.date }, { it.startMin }))
        save()
        changed()
    }

    private fun changed() {
        rebuildAll()
        // Editing never fires reminders that are already in the past.
        prefs.edit().putLong("lastFired", maxOf(prefs.getLong("lastFired", 0), System.currentTimeMillis())).apply()
        reschedule()
        com.example.producitivityapp.widget.Widgets.refresh(app)
    }

    // ---------------------------------------------------------------- courses

    fun newCourseId(): Long = (_courses.value.maxOfOrNull { it.id } ?: 0L) + 1

    fun upsertCourse(c: Course) {
        _courses.value = (_courses.value.filterNot { it.id == c.id } + c).sortedBy { it.displayName.lowercase() }
        commitCourses()
    }

    fun deleteCourse(id: Long) {
        _courses.value = _courses.value.filterNot { it.id == id }
        commitCourses()
    }

    private fun commitCourses() {
        val arr = JSONArray(_courses.value.map { c ->
            JSONObject()
                .put("id", c.id).put("code", c.code).put("name", c.name).put("argb", c.argb)
                .put("instructor", c.instructor).put("start", c.startDay).put("end", c.endDay ?: -1)
                .put("reminders", remindersJson(c.reminders))
                .put("sessions", JSONArray(c.sessions.map { s ->
                    JSONObject().put("kind", s.kind.name).put("days", JSONArray(s.days.toList()))
                        .put("start", s.startMin).put("end", s.endMin).put("room", s.room)
                        .put("skips", JSONArray(s.skips.toList()))
                        .put("dayTimes", JSONArray(s.dayTimes.map { (d, time) ->
                            JSONObject().put("d", d).put("s", time.first).put("e", time.second)
                        }))
                        .also { j -> s.reminders?.let { j.put("reminders", remindersJson(it)) } }
                }))
        })
        prefs.edit().putString("courses", arr.toString()).apply()
        changed()
    }

    private fun loadCourses(): List<Course> = runCatching {
        val arr = JSONArray(prefs.getString("courses", null) ?: return emptyList())
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val ss = o.optJSONArray("sessions")
            Course(
                id = o.getLong("id"),
                code = o.optString("code"),
                name = o.optString("name"),
                argb = o.optLong("argb", 0xFF3FA9FF),
                instructor = o.optString("instructor"),
                startDay = o.getLong("start"),
                endDay = o.optLong("end", -1).takeIf { it >= 0 },
                reminders = readReminders(o) ?: listOf(Reminder(10)),
                sessions = if (ss == null) emptyList() else (0 until ss.length()).map { j ->
                    val s = ss.getJSONObject(j)
                    CourseSession(
                        kind = runCatching { ClassKind.valueOf(s.getString("kind")) }.getOrDefault(ClassKind.LECTURE),
                        days = s.optJSONArray("days")?.let { a -> (0 until a.length()).map { a.getInt(it) }.toSet() } ?: emptySet(),
                        startMin = s.getInt("start"),
                        endMin = s.getInt("end"),
                        room = s.optString("room"),
                        skips = s.optJSONArray("skips")?.let { a -> (0 until a.length()).map { a.getLong(it) }.toSet() } ?: emptySet(),
                        dayTimes = s.optJSONArray("dayTimes")?.let { a ->
                            (0 until a.length()).associate { k -> a.getJSONObject(k).let { it.getInt("d") to (it.getInt("s") to it.getInt("e")) } }
                        } ?: emptyMap(),
                        reminders = readReminders(s),
                    )
                },
            )
        }
    }.getOrDefault(emptyList())

    // ---------------------------------------------------------------- event types

    fun addKind(label: String, argb: Long, stat: com.example.producitivityapp.data.Stat): EventKind {
        val k = EventKind("custom_${System.currentTimeMillis()}", label.trim(), argb, stat)
        _kinds.value = _kinds.value.filterNot { it.id == EventKinds.OTHER.id } + k + EventKinds.OTHER
        saveKinds()
        return k
    }

    /** Deletes an event type. Events of that type become "Other". "Other" itself can't be deleted. */
    fun deleteKind(id: String) {
        if (id == EventKinds.OTHER.id) return
        _kinds.value = _kinds.value.filterNot { it.id == id }
        saveKinds()
        if (_events.value.any { it.type == id }) commit(_events.value.map { if (it.type == id) it.copy(type = EventKinds.OTHER.id) else it })
        else changed()
    }

    private fun saveKinds() {
        prefs.edit().putString("kinds", JSONArray(_kinds.value.map { k ->
            JSONObject().put("id", k.id).put("label", k.label).put("argb", k.argb).put("stat", k.stat.name)
        }).toString()).apply()
    }

    private fun loadKinds(): List<EventKind> = runCatching {
        val arr = JSONArray(prefs.getString("kinds", null) ?: return EventKinds.defaults)
        val list = (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            EventKind(
                o.getString("id"), o.getString("label"), o.getLong("argb"),
                runCatching { com.example.producitivityapp.data.Stat.valueOf(o.getString("stat")) }.getOrDefault(com.example.producitivityapp.data.Stat.SEN),
            )
        }
        if (list.none { it.id == EventKinds.OTHER.id }) list + EventKinds.OTHER else list
    }.getOrDefault(EventKinds.defaults)

    private fun remindersJson(rs: List<Reminder>) = JSONArray(rs.map { JSONObject().put("m", it.minutes).put("a", it.alarm) })

    private fun readReminders(o: JSONObject): List<Reminder>? = o.optJSONArray("reminders")?.let { a ->
        (0 until a.length()).map { a.getJSONObject(it) }.map { Reminder(it.getInt("m"), it.optBoolean("a")) }
    }

    // ---------------------------------------------------------------- reminders
    fun reschedule() {
        val am = app.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(
            app, 40, Intent(app, ReminderReceiver::class.java).setAction(ACTION_REMIND),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val next = ScheduleLogic.nextReminder(_all.value, prefs.getLong("lastFired", System.currentTimeMillis()))
        if (next == null) {
            am.cancel(pi)
            return
        }
        val at = next.at
        try {
            val exact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
            when {
                // Alarm-type reminders use the alarm-clock API: the most reliable, and shows the ⏰ icon.
                exact && next.reminder.alarm -> {
                    val show = PendingIntent.getActivity(
                        app, 42, Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, "schedule"),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    )
                    am.setAlarmClock(AlarmManager.AlarmClockInfo(at, show), pi)
                }
                exact -> am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
                else -> am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            }
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    internal fun fireDue() {
        val now = System.currentTimeMillis()
        val last = prefs.getLong("lastFired", now)
        // On vacation (with "pause classes"), class reminders stay quiet.
        val vacation = runCatching { com.example.producitivityapp.data.Storage(app).load().vacation }.getOrNull()
        val today = java.time.LocalDate.now().toEpochDay()
        val muteClasses = vacation != null && vacation.pauseClasses && vacation.covers(today)
        val due = ScheduleLogic.remindersBetween(_all.value, last, now + 30_000)
            // If the phone was off for a while, don't announce events that are already over.
            .filter { it.occurrence.endMillis() > now }
            .filter { !(muteClasses && it.occurrence.event.courseId != null) }
            .let { quietFinished(it, today) }
        due.filter { !it.reminder.alarm }.forEach { notify(it.occurrence, it.reminder) }
        // Several alarms at once ring as one: the most recent wins.
        due.lastOrNull { it.reminder.alarm }?.let { d ->
            val e = d.occurrence.event
            val k = kindOf(e)
            AlarmRingService.start(app, e.title, "${k.label} · ${leadText(d.reminder.minutes)} · ${timeText(e.startMin)}–${timeText(e.endMin)}", k.argb.toInt())
        }
        prefs.edit().putLong("lastFired", now + 30_000).apply()
        reschedule()
        com.example.producitivityapp.widget.Widgets.refresh(app)
    }

    /** Drops reminders for quests that are already done (or gone). */
    internal fun quietFinished(
        due: List<DueReminder>, today: Long, save: () -> com.example.producitivityapp.data.GameState = { com.example.producitivityapp.data.Storage(app).load() },
    ): List<DueReminder> {
        if (due.none { it.occurrence.event.questId != 0L }) return due
        // The day may not have rolled over yet if the app hasn't been opened.
        val open = runCatching {
            com.example.producitivityapp.data.GameLogic.rollover(save(), today).state.quests.filter { !it.done }.map { it.id }.toSet()
        }.getOrNull() ?: return due
        return due.filter { it.occurrence.event.questId == 0L || it.occurrence.event.questId in open }
    }

    fun leadText(min: Int) = when {
        min == 0 -> "Starting now"
        min % 1440 == 0 -> if (min == 1440) "Tomorrow" else "In ${min / 1440} days"
        min % 60 == 0 -> if (min == 60) "In 1 hour" else "In ${min / 60} hours"
        else -> "In $min min"
    }

    private fun ensureChannel(ctx: Context) {
        val sound = Uri.parse("android.resource://${ctx.packageName}/${R.raw.sfx_user_system_popup}")
        ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Schedule reminders", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Reminders for events in your timetable"
                setSound(sound, AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build())
                enableVibration(true)
            }
        )
    }

    fun timeText(min: Int): String = com.example.producitivityapp.prefs.UserPrefs.clock(min)

    private fun notify(o: Occurrence, r: Reminder) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val e = o.event
        val k = kindOf(e)
        val lead = leadText(r.minutes)
        val text = buildString {
            append("$lead · ${timeText(e.startMin)}–${timeText(e.endMin)}")
            if (e.location.isNotBlank()) append(" · ${e.location}")
        }
        val open = PendingIntent.getActivity(
            app, 41,
            Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, "schedule")
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(app, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_system)
            .setColor(k.argb.toInt())
            .setContentTitle("[ SYSTEM ] ${k.label.uppercase()}: ${e.title}")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(if (e.notes.isBlank()) text else "$text\n${e.notes}"))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        val id = 2000 + ((e.id * 400 + o.day + r.minutes * 7L) % 100_000).toInt()
        app.getSystemService(NotificationManager::class.java).notify(id, n)
    }

    // ---------------------------------------------------------------- persistence
    private fun save() {
        val arr = JSONArray(_events.value.map { e ->
            JSONObject()
                .put("id", e.id).put("title", e.title).put("type", e.type)
                .put("date", e.date).put("start", e.startMin).put("end", e.endMin)
                .put("repeat", e.repeat.name).put("days", JSONArray(e.days.toList()))
                .put("until", e.until ?: -1)
                .put("reminders", JSONArray(e.reminders.map { JSONObject().put("m", it.minutes).put("a", it.alarm) }))
                .put("location", e.location).put("notes", e.notes)
                .put("skips", JSONArray(e.skips.toList())).put("quest", e.questId)
        })
        prefs.edit().putString("events", arr.toString()).apply()
    }

    private fun load(): List<ScheduleEvent> = runCatching {
        val arr = JSONArray(prefs.getString("events", null) ?: return emptyList())
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            fun ints(k: String) = o.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.getInt(it) } } ?: emptyList()
            fun longs(k: String) = o.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.getLong(it) } } ?: emptyList()
            ScheduleEvent(
                id = o.getLong("id"),
                title = o.getString("title"),
                type = o.optString("type", EventKinds.OTHER.id),
                date = o.getLong("date"),
                startMin = o.getInt("start"),
                endMin = o.getInt("end"),
                repeat = runCatching { Repeat.valueOf(o.getString("repeat")) }.getOrDefault(Repeat.ONCE),
                days = ints("days").toSet(),
                until = o.optLong("until", -1).takeIf { it >= 0 },
                reminders = o.optJSONArray("reminders")?.let { a ->
                    (0 until a.length()).map { a.getJSONObject(it) }.map { Reminder(it.getInt("m"), it.optBoolean("a")) }
                } ?: o.optInt("reminder", -1).let { old -> if (old >= 0) listOf(Reminder(old)) else emptyList() },
                location = o.optString("location"),
                notes = o.optString("notes"),
                skips = longs("skips").toSet(),
                questId = o.optLong("quest"),
            )
        }
    }.getOrDefault(emptyList())
}

/** Fires when a timetable reminder is due. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        ScheduleRepo.init(context)
        ScheduleRepo.fireDue()
    }
}

/** Re-arms reminders and timers after a reboot or a clock / time-zone change. */
class SystemEventsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        ScheduleRepo.init(context)
        ScheduleRepo.reschedule()
        TimerEngine.init(context)
        TimerEngine.checkExpired()
        com.example.producitivityapp.nudge.QuestNudges.schedule(context)
        // Re-arm habit reminders after a reboot or time change.
        runCatching { com.example.producitivityapp.nudge.HabitReminders.schedule(context, com.example.producitivityapp.data.Storage(context).load()) }
        // A payment pause that outlived a reboot: finish it now.
        runCatching {
            com.example.producitivityapp.guard.AppGuard.init(context)
            if (com.example.producitivityapp.guard.LockPause.paused(context)) com.example.producitivityapp.guard.LockPause.onAlarm(context, null)
        }
    }
}
