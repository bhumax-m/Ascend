package com.example.producitivityapp.data

import android.content.Context
import com.example.producitivityapp.evals.EvalLogic
import com.example.producitivityapp.evals.EvalRepo
import com.example.producitivityapp.timer.TimerEngine
import org.json.JSONArray
import org.json.JSONObject

// ==================================================================== today's list

enum class TodayKind { STUDY, DAILY, HABIT, GATE }

/** One thing to do today: a dungeon or a habit, whichever tab it lives on. */
data class TodayItem(
    val id: Long,
    val kind: TodayKind,
    val title: String,
    /** Short right-hand note: rank, streak… */
    val tag: String,
    val done: Boolean,
    val argb: Long,
) {
    val isHabit get() = kind == TodayKind.HABIT
    /** The action that finishes it, or takes it back if it's done (see [QuickActions]). */
    val op get() = (if (isHabit) "H" else "Q") + (if (done) "-" else "+") + ":" + id
    val key get() = (if (isHabit) "h" else "q") + id
}

object Today {
    private fun rankColor(d: Difficulty) = when (d) {
        Difficulty.E -> 0xFF7D93B5; Difficulty.D -> 0xFF52F0B4; Difficulty.C -> 0xFF3FA9FF
        Difficulty.B -> 0xFFA77BFF; Difficulty.A -> 0xFFFFC94D; Difficulty.S -> 0xFFFF4D6A
    }

    /** Everything on today's plate: study, dailies, habits, then open gates; finished things last. */
    fun items(s: GameState, today: Long, weekStart: Int): List<TodayItem> {
        val quests = s.quests.filter { it.done || it.daily || it.snoozedUntil <= today }.map { q ->
            val study = q.title.startsWith(EvalLogic.STUDY_PREFIX)
            TodayItem(
                q.id, if (study) TodayKind.STUDY else if (q.daily) TodayKind.DAILY else TodayKind.GATE,
                q.title.removePrefix(EvalLogic.STUDY_PREFIX), "${q.difficulty.name}-RANK", q.done, rankColor(q.difficulty),
            )
        }
        val habits = if (s.onVacation(today)) emptyList() else s.habits.filter { today in it.done || HabitLogic.isDueOn(it, today, weekStart) }.map { h ->
            val streak = HabitLogic.streak(h, today, weekStart)
            TodayItem(h.id, TodayKind.HABIT, h.name, if (streak > 0) "🔥 $streak" else "HABIT", today in h.done, h.argb)
        }
        return (quests + habits).sortedWith(compareBy({ it.done }, { it.kind.ordinal }))
    }
}

// ==================================================================== finishing things outside the app

/**
 * Finishes (or takes back) a dungeon or habit from the home-screen widget or a notification, with
 * exactly the app's own rules, including starting the new day if the app hasn't been opened yet.
 *
 * The scenes those changes would have played (penalties, level-ups, battles…) can't play on the
 * home screen. The save from before the first action and the list of actions are kept, so that the
 * next time Ascend opens, [drain] replays them and returns the scenes. The save itself is not
 * touched again: the replay is only for show.
 *
 * Actions: "Q+:id" clear dungeon, "Q-:id" take back, "H+:id" / "H-:id" the same for a habit,
 * "MT:id" / "MF:id" mute a habit for today / for good.
 */
object QuickActions {
    private const val MAX = 60
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("inbox", Context.MODE_PRIVATE)
    private fun weekStart(ctx: Context) = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE).getInt("weekStart", 1)

    /** Level-up bookkeeping every change goes through: rank dates, army unlock and max mana. */
    private fun settle(r: GameLogic.Result): GameLogic.Result {
        val stamped = GameLogic.stampRank(r.state)
        val p = stamped.player ?: return GameLogic.Result(stamped, r.messages)
        val (army, m) = ShadowLogic.sync(stamped.army, p)
        return GameLogic.Result(stamped.copy(army = army), r.messages + m)
    }

    /** One action on a save that is already on the right day. */
    fun step(s: GameState, op: String, today: Long, weekStart: Int): GameLogic.Result {
        val id = op.substringAfter(':').toLongOrNull() ?: return GameLogic.Result(s)
        val r = when (op.substringBefore(':')) {
            "Q+" -> GameLogic.completeQuest(s, id)
            "Q-" -> GameLogic.uncompleteQuest(s, id)
            "H+" -> if (s.habits.any { it.id == id && today !in it.done }) GameLogic.toggleHabit(s, id, today, weekStart) else GameLogic.Result(s)
            "H-" -> s.habits.find { it.id == id && today in it.done }?.let { GameLogic.toggleHabit(s, id, today, weekStart, lite = today in it.lite) } ?: GameLogic.Result(s)
            "MT" -> GameLogic.Result(GameLogic.muteHabit(s, id, today, forever = false))
            "MF" -> GameLogic.Result(GameLogic.muteHabit(s, id, today, forever = true))
            else -> GameLogic.Result(s)
        }
        return settle(r)
    }

    /** Does [op] now. Returns the new save, or null if nothing changed. */
    fun perform(ctx: Context, op: String, today: Long = java.time.LocalDate.now().toEpochDay()): GameState? {
        val storage = Storage(ctx)
        val before = storage.load()
        if (before.player == null) return null
        val ws = weekStart(ctx)
        val day = settle(GameLogic.rollover(before, today, ws)).state
        val after = step(day, op, today, ws).state
        if (after == before) return null
        remember(ctx, storage, op, today)
        if (after != day) {
            // A study dungeon counts its session; a raid clock lets go of a cleared dungeon.
            val id = op.substringAfter(':').toLongOrNull()
            val key = EvalRepo.book.value.dungeons[id]
            if (id != null && key != null && op.startsWith("Q")) EvalRepo.update { EvalLogic.onSessionDone(it, key, today, undo = op.startsWith("Q-")) }
            if (op.startsWith("Q+") && TimerEngine.state.value.raid?.questId == id) TimerEngine.unlinkQuest()
        }
        storage.saveExternal(after)
        return after
    }

    private fun remember(ctx: Context, storage: Storage, op: String, today: Long) {
        val p = prefs(ctx)
        val list = JSONArray(p.getString("ops", "[]"))
        if (list.length() >= MAX) return
        val e = p.edit()
        if (list.length() == 0) e.putString("base", storage.raw())
        list.put(JSONObject().put("d", today).put("op", op))
        e.putString("ops", list.toString()).commit()
    }

    /** Scenes worth showing for what happened outside the app, oldest first. Empties the list. */
    fun drain(ctx: Context): List<SystemMessage> {
        val p = prefs(ctx)
        val base = p.getString("base", null)
        val ops = runCatching { JSONArray(p.getString("ops", "[]")) }.getOrDefault(JSONArray())
        if (ops.length() == 0) return emptyList()
        p.edit().clear().commit()
        return runCatching {
            val ws = weekStart(ctx)
            var s = Storage(ctx).parse(base ?: return emptyList())
            val out = ArrayList<SystemMessage>()
            for (i in 0 until ops.length()) {
                val o = ops.getJSONObject(i)
                val rolled = settle(GameLogic.rollover(s, o.getLong("d"), ws))
                val done = step(rolled.state, o.getString("op"), o.getLong("d"), ws)
                s = done.state
                out += rolled.messages + done.messages
            }
            val offers = Storage(ctx).load().army.offers.map { it.id }.toSet()
            out.filter { m ->
                when (m) {
                    // Already seen on the widget, or too small to interrupt for.
                    is SystemMessage.QuestCleared, is SystemMessage.BundleUnlocked, is SystemMessage.DevilCut -> false
                    is SystemMessage.Extraction -> m.offerId in offers
                    else -> true
                }
            }.distinct()
        }.getOrDefault(emptyList())
    }
}
