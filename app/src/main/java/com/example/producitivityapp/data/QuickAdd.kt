package com.example.producitivityapp.data

import java.time.LocalDate

/**
 * Natural-language quick add: "gym tomorrow 6pm B rank STR" becomes a B-rank STR dungeon called
 * "Gym" that opens tomorrow, with a calendar event at 18:00.
 */
object QuickAdd {
    data class Parsed(
        val title: String,
        val stat: Stat,
        val difficulty: Difficulty,
        val daily: Boolean,
        /** Epoch day the gate opens (null = today). */
        val day: Long? = null,
        /** Minutes after midnight, if a time was given. */
        val minute: Int? = null,
        val statGuessed: Boolean = false,
        /** Ring a loud alarm, [alarmBefore] minutes before [minute]. */
        val alarm: Boolean = false,
        val alarmBefore: Int = 0,
        /** What was typed. */
        val raw: String = "",
    )

    /** "note: buy milk" or "note buy milk" is a note, not a quest. Returns its text, or null. */
    fun noteText(input: String): String? =
        Regex("(?is)^\\s*note\\s*[:\\-]\\s*(.+)$").find(input)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotBlank() }?.replaceFirstChar { it.uppercase() }

    private val STAT_WORDS = mapOf(
        "str" to Stat.STR, "strength" to Stat.STR,
        "vit" to Stat.VIT, "vitality" to Stat.VIT,
        "agi" to Stat.AGI, "agility" to Stat.AGI,
        "int" to Stat.INT, "intelligence" to Stat.INT,
        "sen" to Stat.SEN, "sense" to Stat.SEN,
    )

    private val KEYWORDS = listOf(
        Stat.STR to listOf("gym", "lift", "push", "pull", "squat", "workout", "weights", "deadlift", "bench", "plank", "abs"),
        Stat.AGI to listOf("run", "jog", "walk", "steps", "cycle", "bike", "swim", "sprint", "stretch", "yoga", "dance", "football", "badminton", "cricket"),
        Stat.INT to listOf("read", "study", "learn", "revise", "revision", "homework", "assignment", "lecture", "lab", "tutorial", "course",
            "code", "coding", "practice", "exam", "notes", "write", "essay", "quiz", "problem", "leetcode", "project"),
        Stat.VIT to listOf("sleep", "water", "eat", "cook", "meal", "vegetable", "fruit", "doctor", "rest", "nap", "breakfast", "protein"),
        Stat.SEN to listOf("meditate", "journal", "breathe", "pray", "gratitude", "call", "clean", "plan", "music", "draw", "art", "tidy"),
    )

    private val WEEKDAYS = listOf("mon", "tue", "wed", "thu", "fri", "sat", "sun")
    private val WORD_DIFF = mapOf("easy" to Difficulty.E, "quick" to Difficulty.E, "medium" to Difficulty.C,
        "hard" to Difficulty.B, "tough" to Difficulty.A, "boss" to Difficulty.S, "epic" to Difficulty.S)

    fun parse(input: String, today: Long): Parsed {
        var text = " " + input.trim().replace(Regex("\\s+"), " ") + " "
        fun cut(r: Regex): MatchResult? = r.find(text)?.also { m -> text = text.removeRange(m.range).let { " $it " }.replace(Regex("\\s+"), " ") }

        // Rank: "B rank", "rank B", "B-rank", "S-class".
        var difficulty: Difficulty? = null
        cut(Regex("(?i)\\s([edcbas])[- ]?(rank|class|grade)\\b"))?.let { difficulty = Difficulty.valueOf(it.groupValues[1].uppercase()) }
            ?: cut(Regex("(?i)\\s(rank|grade)[- ]?([edcbas])\\b"))?.let { difficulty = Difficulty.valueOf(it.groupValues[2].uppercase()) }
            // A lone capital letter (but not "A" at the start, which is an article).
            ?: cut(Regex("(?<=\\s)([EDCBS])(?=\\s)|(?<=\\S\\s)(A)(?=\\s)"))?.let { difficulty = Difficulty.valueOf(it.value.trim()) }
        if (difficulty == null) WORD_DIFF.entries.firstOrNull { (w, _) -> Regex("(?i)\\s$w\\s").containsMatchIn(text) }?.let { (w, d) ->
            difficulty = d; cut(Regex("(?i)\\s$w\\b"))
        }

        // Stat.
        var stat: Stat? = null
        cut(Regex("(?i)\\s(${STAT_WORDS.keys.joinToString("|")})\\b"))?.let { stat = STAT_WORDS[it.groupValues[1].lowercase()] }

        val daily = cut(Regex("(?i)\\s(daily|every ?day)\\b")) != null

        // Time: 6pm, 6:30 pm, 18:00, at 7.
        var minute: Int? = null
        cut(Regex("(?i)\\s(?:at |@)?(\\d{1,2})(?:[:.](\\d{2}))?\\s?(am|pm)\\b"))?.let { m ->
            var h = m.groupValues[1].toInt() % 12
            if (m.groupValues[3].lowercase() == "pm") h += 12
            minute = h * 60 + (m.groupValues[2].toIntOrNull() ?: 0)
        } ?: cut(Regex("\\s(?:at |@)?([01]?\\d|2[0-3])[:.]([0-5]\\d)\\b"))?.let { m ->
            minute = m.groupValues[1].toInt() * 60 + m.groupValues[2].toInt()
        }
        if (minute != null && minute!! >= 24 * 60) minute = null

        // With a time, "alarm" (or "alarm 15 min before") rings. Without one it's just a word.
        var alarm = false
        var alarmBefore = 0
        if (minute != null) cut(Regex("(?i)\\s(?:and |with )?(?:an? )?alarm(?: (\\d{1,3}) ?(?:m|mins?|minutes?)(?: before| early)?)?\\b"))?.let { m ->
            alarm = true
            alarmBefore = (m.groupValues[1].toIntOrNull() ?: 0).coerceAtMost(720)
        }

        // Day.
        var day: Long? = null
        val dow = LocalDate.ofEpochDay(today).dayOfWeek.value
        when {
            cut(Regex("(?i)\\s(tomorrow|tmrw?|tmr)\\b")) != null -> day = today + 1
            cut(Regex("(?i)\\s(today)\\b")) != null -> day = today
            cut(Regex("(?i)\\s(tonight)\\b")) != null -> { day = today; if (minute == null) minute = 20 * 60 }
            else -> {
                cut(Regex("(?i)\\sin (\\d{1,2}) days?\\b"))?.let { day = today + it.groupValues[1].toLong() }
                    ?: cut(Regex("(?i)\\s(?:on |next |this )?(mon|tue|wed|thu|fri|sat|sun)[a-z]*\\b"))?.let { m ->
                        val target = WEEKDAYS.indexOf(m.groupValues[1].lowercase()) + 1
                        day = today + ((target - dow + 7) % 7).let { if (it == 0) 7 else it }
                    }
            }
        }

        val title = text.trim().replace(Regex("(?i)^(to |at |on |by )|( at| on| by)$"), "").trim()
            .replaceFirstChar { it.uppercase() }
        val guessed = stat == null
        val finalStat = stat ?: guessStat(title)
        return Parsed(title, finalStat, difficulty ?: Difficulty.D, daily, day?.takeIf { it != today }, minute, guessed, alarm, alarmBefore, input)
    }

    fun guessStat(title: String): Stat {
        val words = title.lowercase()
        return KEYWORDS.firstOrNull { (_, ks) -> ks.any { k -> Regex("\\b$k").containsMatchIn(words) } }?.first ?: Stat.SEN
    }
}
