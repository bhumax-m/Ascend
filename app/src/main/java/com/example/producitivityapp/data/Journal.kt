package com.example.producitivityapp.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

// ==================================================================== daily check-in

/** How a day felt, 1 (rough) to 5 (great). */
val MOODS = listOf("Rough", "Meh", "Okay", "Good", "Great")
val MOOD_FACES = listOf("☹", "😕", "😐", "🙂", "🔥")

/**
 * One day's check-in. [writtenDay] is when it was filled in: the same day, or the next morning
 * if the evening prompt was skipped.
 */
data class DayEntry(val day: Long, val mood: Int, val note: String, val writtenDay: Long, val writtenAt: Long) {
    val late get() = writtenDay > day
}

/** A check-in to ask for now: about [day]; [late] = asked the next morning. */
data class CheckInPrompt(val day: Long, val late: Boolean)

object CheckIn {
    /** From this hour the day's check-in pops up. */
    const val EVENING_HOUR = 21
    /** Until this hour (after midnight) it still counts as the same evening. */
    const val NIGHT_END_HOUR = 4

    /**
     * What to ask, if anything, at [today] / [hour]:
     * - from 21:00 (until 4 AM): how today felt, unless it's done or was skipped tonight;
     * - otherwise: how yesterday felt, if it was never answered and not already asked this morning.
     */
    fun due(today: Long, hour: Int, entries: List<DayEntry>, skippedEvening: Set<Long>, askedMorning: Set<Long>): CheckInPrompt? {
        val logged = entries.map { it.day }.toSet()
        val night = hour >= EVENING_HOUR || hour < NIGHT_END_HOUR
        if (night) {
            val tonight = if (hour < NIGHT_END_HOUR) today - 1 else today
            return if (tonight !in logged && tonight !in skippedEvening) CheckInPrompt(tonight, late = false) else null
        }
        // Daytime: yesterday's, if it was never answered (skipped, or the app wasn't opened that night).
        val yesterday = today - 1
        return if (yesterday !in logged && yesterday !in askedMorning) CheckInPrompt(yesterday, late = true) else null
    }
}

object JournalRepo {
    private var prefs: android.content.SharedPreferences? = null
    private val _entries = MutableStateFlow<List<DayEntry>>(emptyList())
    val entries: StateFlow<List<DayEntry>> = _entries
    var skippedEvening: Set<Long> = emptySet(); private set
    var askedMorning: Set<Long> = emptySet(); private set
    /** First day the check-in existed: nothing before it is asked about. */
    var since: Long = 0; private set

    fun init(context: Context, today: Long = java.time.LocalDate.now().toEpochDay()) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences("journal", Context.MODE_PRIVATE)
        prefs = p
        if (!p.contains("since")) p.edit().putLong("since", today).apply()
        since = p.getLong("since", today)
        _entries.value = runCatching {
            val a = JSONArray(p.getString("entries", "[]"))
            (0 until a.length()).map { a.getJSONObject(it) }.map {
                DayEntry(it.getLong("day"), it.getInt("mood"), it.optString("note"), it.optLong("written", it.getLong("day")), it.optLong("at"))
            }
        }.getOrDefault(emptyList())
        skippedEvening = p.getStringSet("skipped", emptySet())!!.mapNotNull { it.toLongOrNull() }.toSet()
        askedMorning = p.getStringSet("asked", emptySet())!!.mapNotNull { it.toLongOrNull() }.toSet()
    }

    fun due(today: Long, hour: Int): CheckInPrompt? =
        CheckIn.due(today, hour, _entries.value, skippedEvening, askedMorning)?.takeIf { it.day >= since }

    fun save(day: Long, mood: Int, note: String, today: Long) {
        val e = DayEntry(day, mood.coerceIn(1, 5), note.trim(), today, System.currentTimeMillis())
        _entries.value = (_entries.value.filterNot { it.day == day } + e).sortedByDescending { it.day }
        persist()
    }

    fun delete(day: Long) { _entries.value = _entries.value.filterNot { it.day == day }; persist() }

    // ---- developer panel
    /** Fills the last [days] days (before today) with sample moods; a few marked as written next morning. */
    fun devSeed(today: Long, days: Int = 14) {
        val r = kotlin.random.Random(today)
        val notes = listOf("", "Gym and a good lecture.", "Too much phone.", "", "Exam prep went well.", "Slept badly.", "")
        val seeded = (1..days).map { i ->
            val d = today - i
            DayEntry(d, (2 + r.nextInt(4)).coerceAtMost(5).let { if (r.nextFloat() < .15f) 1 else it }, notes[i % notes.size], if (i % 5 == 0) d + 1 else d, 0)
        }
        _entries.value = (seeded + _entries.value.filter { e -> seeded.none { it.day == e.day } }).sortedByDescending { it.day }
        since = minOf(since, today - days)
        prefs?.edit()?.putLong("since", since)?.apply()
        persist()
    }

    /** Forgets skips, so the prompts come back. */
    fun devClearSkips() { skippedEvening = emptySet(); askedMorning = emptySet(); persist() }

    fun devClearAll() { _entries.value = emptyList(); devClearSkips() }

    /** The prompt was dismissed: tonight's falls to tomorrow morning; a morning one is gone for good. */
    fun skip(p: CheckInPrompt) {
        if (p.late) askedMorning = askedMorning + p.day else skippedEvening = skippedEvening + p.day
        persist()
    }

    private fun persist() {
        prefs?.edit()
            ?.putString("entries", JSONArray(_entries.value.map {
                JSONObject().put("day", it.day).put("mood", it.mood).put("note", it.note).put("written", it.writtenDay).put("at", it.writtenAt)
            }).toString())
            ?.putStringSet("skipped", skippedEvening.map { it.toString() }.toSet())
            ?.putStringSet("asked", askedMorning.map { it.toString() }.toSet())
            ?.apply()
    }
}

// ==================================================================== notes

data class Note(val id: Long, val title: String, val body: String, val pinned: Boolean = false, val updated: Long = System.currentTimeMillis())

object NotesRepo {
    private var prefs: android.content.SharedPreferences? = null
    private val _notes = MutableStateFlow<List<Note>>(emptyList())
    val notes: StateFlow<List<Note>> = _notes

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences("notes", Context.MODE_PRIVATE)
        prefs = p
        _notes.value = runCatching {
            val a = JSONArray(p.getString("notes", "[]"))
            (0 until a.length()).map { a.getJSONObject(it) }.map {
                Note(it.getLong("id"), it.optString("title"), it.optString("body"), it.optBoolean("pin"), it.optLong("at"))
            }
        }.getOrDefault(emptyList())
    }

    fun newId() = (_notes.value.maxOfOrNull { it.id } ?: 0L) + 1

    fun upsert(n: Note) {
        _notes.value = _notes.value.filterNot { it.id == n.id } + n.copy(updated = System.currentTimeMillis())
        persist()
    }

    fun delete(id: Long) { _notes.value = _notes.value.filterNot { it.id == id }; persist() }

    /** Pinned first, then newest. */
    fun sorted(list: List<Note>, query: String = ""): List<Note> = list
        .filter { query.isBlank() || it.title.contains(query, true) || it.body.contains(query, true) }
        .sortedWith(compareByDescending<Note> { it.pinned }.thenByDescending { it.updated })

    private fun persist() {
        prefs?.edit()?.putString("notes", JSONArray(_notes.value.map {
            JSONObject().put("id", it.id).put("title", it.title).put("body", it.body).put("pin", it.pinned).put("at", it.updated)
        }).toString())?.apply()
    }
}
