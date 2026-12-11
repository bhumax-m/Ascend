package com.example.producitivityapp.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Persists the whole [GameState] as one JSON blob in SharedPreferences. */
class Storage(context: Context) {
    private val prefs = context.getSharedPreferences("ascend", Context.MODE_PRIVATE)

    fun load(): GameState = runCatching {
        prefs.getString(KEY, null)?.let { decode(JSONObject(it)) }
    }.getOrNull() ?: GameState()

    /** The save as stored, and a stored save read back (used to replay what happened outside the app). */
    fun raw(): String? = prefs.getString(KEY, null)
    fun parse(json: String): GameState = decode(JSONObject(json))

    private val appContext = context.applicationContext

    fun save(state: GameState) {
        prefs.edit().putString(KEY, encode(state).toString()).apply()
        com.example.producitivityapp.widget.Widgets.refresh(appContext, state)
        com.example.producitivityapp.nudge.HabitReminders.schedule(appContext, state)
    }

    /**
     * Saves a change made outside the app's screen (a notification button), then tells the open
     * app to reload so it doesn't overwrite the change with its older copy.
     */
    fun saveExternal(state: GameState) {
        save(state)
        externalChanges.value++
    }

    companion object {
        private const val KEY = "state"
        val externalChanges = kotlinx.coroutines.flow.MutableStateFlow(0)
    }

    private fun encode(s: GameState) = JSONObject().apply {
        s.player?.let { put("player", encodePlayer(it)) }
        put("quests", JSONArray(s.quests.map { q ->
            JSONObject()
                .put("id", q.id).put("title", q.title).put("stat", q.stat.name)
                .put("difficulty", q.difficulty.name).put("daily", q.daily).put("done", q.done)
                .put("snooze", q.snoozedUntil).put("pxp", q.paidXp).put("pgold", q.paidGold)
        }))
        put("army", encodeArmy(s.army))
        put("rewards", JSONArray(s.rewards.map { r ->
            JSONObject().put("id", r.id).put("title", r.title).put("cost", r.cost).put("pm", r.passMinutes).put("app", r.passApp.name)
                .put("penStat", r.penaltyStat?.name ?: "").put("penPts", r.penaltyPoints)
        }))
        put("habits", JSONArray(s.habits.map { h ->
            JSONObject()
                .put("id", h.id).put("name", h.name).put("argb", h.argb).put("stat", h.stat.name)
                .put("freq", h.freq.name).put("days", JSONArray(h.days.toList())).put("perWeek", h.perWeek)
                .put("created", h.createdDay).put("done", JSONArray(h.done.sorted()))
                .put("form", h.form.name).put("anchor", h.anchor).put("anchorId", h.anchorId).put("want", h.want)
                .put("time", h.time).put("loc", h.location)
                .put("measure", h.measure.name).put("target", h.target).put("sets", h.sets)
                .put("level", h.level).put("raisedOn", h.raisedOn)
                .put("lite", JSONArray(h.lite.sorted())).put("paused", JSONArray(h.paused.sorted()))
                .put("remind", h.remind).put("alarms", h.alarms).put("muted", h.mutedDay)
        }))
        s.vacation?.let { v -> put("vacation", JSONObject().put("from", v.from).put("to", v.to).put("classes", v.pauseClasses)) }
        put("rest", JSONArray(s.restDays.sorted()))
        put("log", JSONObject().apply {
            s.log.forEach { (day, l) ->
                put(day.toString(), JSONArray(listOf(l.xp, l.gold, l.quests, l.habits, l.focus, l.cleanHours)))
            }
        })
        s.loan?.let { l ->
            put("loan", JSONObject().put("sum", l.principal).put("owed", l.owed).put("taken", l.takenDay).put("due", l.dueDay)
                .put("left", l.borrowedLeft).put("passes", l.passes).put("late", l.late).put("paid", l.paid))
        }
        put("lastLoan", s.lastLoanDay)
        put("sanctuary", JSONObject().put("first", s.sanctuary.firstRaid).put("plants", JSONArray(s.sanctuary.plants.values.map { p ->
            JSONObject().put("h", p.habitId).put("sp", p.species?.name ?: "").put("lost", p.losses).put("guard", p.guardId).put("won", p.defended)
        })))
        put("lastResetDay", s.lastResetDay)
        put("dailyBonusClaimed", s.dailyBonusClaimed)
        put("nextId", s.nextId)
    }

    private fun encodePlayer(p: Player) = JSONObject()
        .put("name", p.name).put("level", p.level).put("xp", p.xp).put("gold", p.gold)
        .put("statPoints", p.statPoints)
        .put("allocated", statMap(p.allocated)).put("statXp", statMap(p.statXp))
        .put("streak", p.streak).put("bestStreak", p.bestStreak).put("questsCleared", p.questsCleared)
        .put("avatar", p.avatar)
        .put("rankDays", JSONObject().apply { p.rankDays.forEach { (r, d) -> put(r.name, d) } })

    private fun statMap(m: Map<Stat, Int>) = JSONObject().apply { m.forEach { (k, v) -> put(k.name, v) } }

    private fun decode(o: JSONObject) = GameState(
        player = o.optJSONObject("player")?.let(::decodePlayer),
        quests = o.optJSONArray("quests").objects().map { q ->
            Quest(
                id = q.getLong("id"),
                title = q.getString("title"),
                stat = Stat.valueOf(q.getString("stat")),
                difficulty = Difficulty.valueOf(q.getString("difficulty")),
                daily = q.getBoolean("daily"),
                done = q.optBoolean("done"),
                snoozedUntil = q.optLong("snooze"),
                paidXp = q.optInt("pxp"),
                paidGold = q.optInt("pgold"),
            )
        },
        army = o.optJSONObject("army")?.let { runCatching { decodeArmy(it) }.getOrNull() } ?: Army(),
        rewards = o.optJSONArray("rewards").objects().map { r ->
            Reward(
                r.getLong("id"), r.getString("title"), r.getInt("cost"),
                passMinutes = r.optInt("pm", r.optInt("yt")), // "yt" = older YouTube-only passes
                passApp = runCatching { GuardedApp.valueOf(r.optString("app", "YOUTUBE")) }.getOrDefault(GuardedApp.YOUTUBE),
                penaltyStat = runCatching { Stat.valueOf(r.optString("penStat")) }.getOrNull(),
                penaltyPoints = r.optInt("penPts"),
            )
        },
        habits = o.optJSONArray("habits").objects().map { h ->
            fun longs(k: String) = h.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.getLong(it) } } ?: emptyList()
            Habit(
                id = h.getLong("id"),
                name = h.getString("name"),
                argb = h.optLong("argb", PALETTE[0]),
                stat = runCatching { Stat.valueOf(h.getString("stat")) }.getOrDefault(Stat.SEN),
                freq = runCatching { HabitFreq.valueOf(h.getString("freq")) }.getOrDefault(HabitFreq.DAILY),
                days = longs("days").map { it.toInt() }.toSet(),
                perWeek = h.optInt("perWeek", 1),
                createdDay = h.optLong("created"),
                done = longs("done").toSet(),
                form = runCatching { HabitForm.valueOf(h.optString("form", "PLAIN")) }.getOrDefault(HabitForm.PLAIN),
                anchor = h.optString("anchor"),
                anchorId = h.optLong("anchorId"),
                want = h.optString("want"),
                time = h.optInt("time", -1),
                location = h.optString("loc"),
                measure = runCatching { Measure.valueOf(h.optString("measure", "NONE")) }.getOrDefault(Measure.NONE),
                target = h.optInt("target"),
                sets = h.optInt("sets", 1),
                level = h.optInt("level"),
                raisedOn = h.optLong("raisedOn"),
                lite = longs("lite").toSet(),
                paused = longs("paused").toSet(),
                remind = h.optBoolean("remind", true),
                alarms = h.optInt("alarms"),
                mutedDay = h.optLong("muted", -1),
            )
        },
        vacation = o.optJSONObject("vacation")?.let { v -> Vacation(v.getLong("from"), v.getLong("to"), v.optBoolean("classes", true)) },
        restDays = o.optJSONArray("rest")?.let { a -> (0 until a.length()).map { a.getLong(it) }.toSet() } ?: emptySet(),
        log = o.optJSONObject("log")?.let { lo ->
            lo.keys().asSequence().mapNotNull { k ->
                val a = lo.optJSONArray(k) ?: return@mapNotNull null
                fun i(n: Int) = if (n < a.length()) a.optInt(n) else 0
                k.toLongOrNull()?.let { it to DayLog(i(0), i(1), i(2), i(3), i(4), i(5)) }
            }.toMap()
        } ?: emptyMap(),
        loan = o.optJSONObject("loan")?.let { l ->
            Loan(l.optInt("sum"), l.optInt("owed"), l.optLong("taken"), l.optLong("due"), l.optInt("left"), l.optInt("passes"), l.optBoolean("late"), l.optInt("paid"))
                .takeIf { it.owed > 0 }
        },
        lastLoanDay = o.optLong("lastLoan", Devil.NEVER),
        sanctuary = o.optJSONObject("sanctuary")?.let { sa ->
            Sanctuary(
                plants = sa.optJSONArray("plants").objects().associate { p ->
                    p.getLong("h") to Plant(p.getLong("h"), Species.entries.find { it.name == p.optString("sp") }, p.optInt("lost"), p.optLong("guard"), p.optInt("won"))
                },
                firstRaid = sa.optBoolean("first"),
            )
        } ?: Sanctuary(),
        lastResetDay = o.optLong("lastResetDay"),
        dailyBonusClaimed = o.optBoolean("dailyBonusClaimed"),
        nextId = o.optLong("nextId", 1),
    )

    private fun decodePlayer(p: JSONObject) = Player(
        name = p.getString("name"),
        level = p.optInt("level", 1),
        xp = p.optInt("xp"),
        gold = p.optInt("gold"),
        statPoints = p.optInt("statPoints"),
        allocated = readStatMap(p.optJSONObject("allocated")),
        statXp = readStatMap(p.optJSONObject("statXp")),
        streak = p.optInt("streak"),
        bestStreak = p.optInt("bestStreak"),
        questsCleared = p.optInt("questsCleared"),
        avatar = p.optString("avatar", "preset:0"),
        rankDays = p.optJSONObject("rankDays")?.let { o ->
            Rank.entries.mapNotNull { r -> if (o.has(r.name)) r to o.getLong(r.name) else null }.toMap()
        } ?: emptyMap(),
    )

    // ---------------------------------------------------------------- shadow army

    private fun encodeShadow(s: Shadow) = JSONObject()
        .put("id", s.id).put("name", s.name).put("stat", s.stat.name).put("src", s.source.name).put("origin", s.origin)
        .put("born", s.born).put("power", s.power).put("loyalty", s.loyalty).put("grade", s.grade.name)
        .put("injured", s.injured).put("habit", s.habitId).put("kills", s.kills).put("title", s.title)

    private fun decodeShadow(o: JSONObject) = Shadow(
        id = o.getLong("id"), name = o.getString("name"),
        stat = runCatching { Stat.valueOf(o.getString("stat")) }.getOrDefault(Stat.STR),
        source = runCatching { ShadowSource.valueOf(o.getString("src")) }.getOrDefault(ShadowSource.DUNGEON),
        origin = o.optString("origin"), born = o.optLong("born"), power = o.optInt("power"), loyalty = o.optInt("loyalty", 80),
        grade = runCatching { ShadowGrade.valueOf(o.getString("grade")) }.getOrDefault(ShadowGrade.SOLDIER),
        injured = o.optBoolean("injured"), habitId = o.optLong("habit"), kills = o.optInt("kills"), title = o.optString("title"),
    )

    private fun encodeArmy(a: Army) = JSONObject()
        .put("unlocked", a.unlocked).put("hard", a.hardClears).put("mana", a.mana).put("max", a.maxMana)
        .put("crystals", a.crystals).put("manaLevel", a.manaLevel).put("perfect", a.perfectDays).put("next", a.nextId)
        .put("runes", a.runes).put("ariseDay", a.ariseDay).put("ariseCount", a.ariseCount).put("starter", a.starterGiven)
        .apply { a.hostage?.let { put("hostage", encodeShadow(it)) } }
        .put("shadows", JSONArray(a.shadows.map(::encodeShadow)))
        .put("fallen", JSONArray(a.fallen.map { f ->
            JSONObject().put("s", encodeShadow(f.shadow)).put("day", f.day).put("why", f.reason).put("revive", f.revivable)
        }))
        .put("offers", JSONArray(a.offers.map { o ->
            JSONObject().put("id", o.id).put("name", o.name).put("stat", o.stat.name).put("src", o.source.name).put("origin", o.origin)
                .put("tier", o.tier).put("power", o.startPower).put("focused", o.focused).put("day", o.day)
                .put("habit", o.habitId).put("quest", o.questId).put("tries", o.attempts)
        }))
        .put("week", JSONArray(listOf(a.week.extracted, a.week.promoted, a.week.fallen, a.week.won, a.week.lost, a.week.powerAtStart, a.week.manaGained)))

    private fun decodeArmy(o: JSONObject): Army {
        val w = o.optJSONArray("week")
        fun wi(i: Int) = if (w != null && i < w.length()) w.optInt(i) else 0
        return Army(
            unlocked = o.optBoolean("unlocked"), hardClears = o.optInt("hard"), mana = o.optInt("mana"), maxMana = o.optInt("max"),
            crystals = o.optInt("crystals"), manaLevel = o.optInt("manaLevel"), perfectDays = o.optInt("perfect"), nextId = o.optLong("next", 1),
            shadows = o.optJSONArray("shadows").objects().mapNotNull { runCatching { decodeShadow(it) }.getOrNull() },
            fallen = o.optJSONArray("fallen").objects().mapNotNull { f ->
                runCatching { FallenShadow(decodeShadow(f.getJSONObject("s")), f.optLong("day"), f.optString("why"), f.optBoolean("revive", true)) }.getOrNull()
            },
            offers = o.optJSONArray("offers").objects().mapNotNull { f ->
                runCatching {
                    ExtractionOffer(
                        f.getLong("id"), f.getString("name"), Stat.valueOf(f.getString("stat")), ShadowSource.valueOf(f.getString("src")),
                        f.optString("origin"), f.optInt("tier"), f.optInt("power"), f.optBoolean("focused"), f.optLong("day"),
                        f.optLong("habit"), f.optLong("quest"), f.optInt("tries"),
                    )
                }.getOrNull()
            },
            week = ArmyWeek(wi(0), wi(1), wi(2), wi(3), wi(4), wi(5), wi(6)),
            runes = o.optInt("runes"), ariseDay = o.optLong("ariseDay"), ariseCount = o.optInt("ariseCount"), starterGiven = o.optBoolean("starter"),
            hostage = o.optJSONObject("hostage")?.let { runCatching { decodeShadow(it) }.getOrNull() },
        )
    }

    private fun readStatMap(o: JSONObject?) = Stat.entries.associateWith { o?.optInt(it.name) ?: 0 }

    private fun JSONArray?.objects(): List<JSONObject> =
        if (this == null) emptyList() else (0 until length()).map { getJSONObject(it) }
}
