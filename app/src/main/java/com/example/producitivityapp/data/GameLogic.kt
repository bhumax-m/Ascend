package com.example.producitivityapp.data

import kotlin.math.min

/**
 * All game rules live here as pure functions so they are easy to test.
 * Each operation takes a [GameState] and returns the new state plus any System messages to show.
 */
object GameLogic {
    const val BASE_STAT = 10
    const val STAT_XP_PER_POINT = 50
    const val POINTS_PER_LEVEL = 3
    const val DAILY_BONUS_XP = 50
    const val DAILY_BONUS_GOLD = 12
    /** Fraction of the current level's requirement lost per missed day (capped at 3 days). */
    const val PENALTY_XP_FRACTION = 0.25
    const val PENALTY_GOLD_PER_DAY = 15

    data class Result(val state: GameState, val messages: List<SystemMessage> = emptyList())

    fun xpForLevel(level: Int): Int = 100 + (level - 1) * 40

    /** The next hunter rank and the EXP still needed to reach it, or null at S-rank. */
    fun nextRankProgress(p: Player): Pair<Rank, Int>? {
        val next = Rank.entries.firstOrNull { it.minLevel > p.level } ?: return null
        val needed = (p.level until next.minLevel).sumOf { xpForLevel(it) } - p.xp
        return next to needed
    }

    /** Total EXP spanned by the current rank band, for a progress bar. Null at S-rank. */
    fun rankSpan(p: Player): Int? {
        val next = Rank.entries.firstOrNull { it.minLevel > p.level } ?: return null
        return (p.rank.minLevel until next.minLevel).sumOf { xpForLevel(it) }
    }

    /** One rung of the rank ladder: EXP still needed from now (0 once reached). */
    data class RankStep(val rank: Rank, val expNeeded: Int, val reached: Boolean)

    /** Every rank with the EXP still needed to reach it from where the player is now. */
    fun rankLadder(p: Player): List<RankStep> = Rank.entries.map { r ->
        if (p.level >= r.minLevel) RankStep(r, 0, true)
        else RankStep(r, (p.level until r.minLevel).sumOf { xpForLevel(it) } - p.xp, false)
    }

    // ---------------------------------------------------------------- day log

    /** Adds to today's log entry (today = the last reset day). Old entries are pruned at rollover. */
    private fun GameState.logged(f: (DayLog) -> DayLog): GameState =
        copy(log = log + (lastResetDay to f(log[lastResetDay] ?: DayLog())))

    fun awaken(name: String, today: Long): GameState {
        val dailies = listOf(
            Triple("Push-ups ×20", Stat.STR, Difficulty.D),
            Triple("Walk 5,000 steps", Stat.AGI, Difficulty.D),
            Triple("Read 20 pages", Stat.INT, Difficulty.D),
            Triple("Drink 2L of water", Stat.VIT, Difficulty.E),
            Triple("Meditate 10 minutes", Stat.SEN, Difficulty.E),
        )
        var id = 1L
        val rewards = listOf(
            Reward(0, "15 min of YouTube", 30, passMinutes = 15),
            Reward(0, "Watch one episode", 40),
            Reward(0, "30 min of gaming", 60),
            Reward(0, "Favourite snack", 80, penaltyStat = Stat.VIT, penaltyPoints = 1),
            Reward(0, "Lazy morning", 150, penaltyStat = Stat.AGI, penaltyPoints = 1),
        )
        return GameState(
            player = Player(name = name.trim()),
            quests = dailies.map { (t, s, d) -> Quest(id++, t, s, d, daily = true) },
            rewards = rewards.map { it.copy(id = id++) },
            lastResetDay = today,
            nextId = id,
        )
    }

    /** Adds XP, rolling over into as many level-ups as it pays for. */
    fun grantXp(player: Player, amount: Int): Pair<Player, List<SystemMessage>> {
        var level = player.level
        var xp = player.xp + amount
        while (xp >= xpForLevel(level)) {
            xp -= xpForLevel(level)
            level++
        }
        val gained = level - player.level
        val updated = player.copy(level = level, xp = xp, statPoints = player.statPoints + gained * POINTS_PER_LEVEL)
        val messages = buildList {
            if (gained > 0) add(SystemMessage.LevelUp(level, gained * POINTS_PER_LEVEL))
            if (updated.rank != player.rank) add(SystemMessage.RankUp(updated.rank))
        }
        return updated to messages
    }

    /** [focused] = cleared through a focus clock (raid timer), which makes its shadow easier to extract. */
    fun completeQuest(state: GameState, questId: Long, focused: Boolean = false): Result =
        Devil.settle(state, plainCompleteQuest(state, questId, focused))

    private fun plainCompleteQuest(state: GameState, questId: Long, focused: Boolean): Result {
        val player = state.player ?: return Result(state)
        val quest = state.quests.find { it.id == questId } ?: return Result(state)
        if (quest.done) return Result(state)

        val d = quest.difficulty
        // Active shadows of the quest's stat add EXP; Assassins add gold.
        val questXp = Math.round(d.xp * (1 + ShadowLogic.xpBonus(state.army, quest.stat)))
        val questGold = Math.round(d.gold * (1 + ShadowLogic.goldBonus(state.army)))
        val quests = state.quests.map { if (it.id == questId) it.copy(done = true, paidXp = questXp, paidGold = questGold) else it }
        var p = player.copy(
            gold = player.gold + questGold,
            questsCleared = player.questsCleared + 1,
            statXp = player.statXp + (quest.stat to (player.statXp[quest.stat] ?: 0) + d.xp),
        )
        val messages = mutableListOf<SystemMessage>(SystemMessage.QuestCleared(quest.title, questXp, questGold, quest.stat, d))
        var xp = questXp
        var bonusClaimed = state.dailyBonusClaimed
        var dayComplete = false

        val dailies = quests.filter { it.daily }
        if (quest.daily && !bonusClaimed && dailies.all { it.done }) {
            bonusClaimed = true
            dayComplete = true
            val streak = p.streak + 1
            p = p.copy(streak = streak, bestStreak = maxOf(p.bestStreak, streak), gold = p.gold + DAILY_BONUS_GOLD)
            xp += DAILY_BONUS_XP
            messages += SystemMessage.DailyCleared(DAILY_BONUS_XP, DAILY_BONUS_GOLD, streak)
        }

        val (leveled, levelMessages) = grantXp(p, xp)
        messages += levelMessages
        var (army, armyMsgs) = ShadowLogic.onQuestCleared(state.army, leveled, quest, focused, state.lastResetDay)
        if (dayComplete) army = ShadowLogic.onDayComplete(army)
        messages += armyMsgs
        val gold = leveled.gold - player.gold
        return Result(
            state.copy(player = leveled, quests = quests, dailyBonusClaimed = bonusClaimed, army = army)
                .logged { it.copy(xp = it.xp + xp, gold = it.gold + gold, quests = it.quests + 1) },
            messages,
        )
    }

    /**
     * Called whenever the app opens or resumes. If the calendar day changed, judges the previous
     * day's daily quests, applies a penalty for every failed day, and resets the dailies.
     */
    fun rollover(state: GameState, today: Long, weekStart: Int = 1, rnd: kotlin.random.Random = kotlin.random.Random(today)): Result =
        plainRollover(state, today, weekStart, rnd).let { if (it.state === state) it else Devil.newDays(state, it, today) }

    private fun plainRollover(state: GameState, today: Long, weekStart: Int, rnd: kotlin.random.Random): Result {
        val player = state.player ?: return Result(state)
        if (today <= state.lastResetDay) return Result(state)

        // Days that are now over. Vacation days (and the recovery day after) never count as missed.
        val finished = state.lastResetDay until today
        val dailies = state.quests.filter { it.daily }
        val missedDays = if (dailies.isEmpty()) 0 else finished.count { d ->
            d !in state.restDays && (d != state.lastResetDay || !dailies.all { it.done })
        }

        var p = player
        val messages = mutableListOf<SystemMessage>()
        if (missedDays > 0) {
            val severity = min(missedDays, 3)
            // Guardian shadows soften the blow.
            val shield = 1 - ShadowLogic.penaltyShield(state.army)
            val xpLost = min(p.xp, (p.xpToNext * PENALTY_XP_FRACTION * severity * shield).toInt())
            val goldLost = min(maxOf(0, p.gold), (PENALTY_GOLD_PER_DAY * severity * shield).toInt())
            p = p.copy(xp = p.xp - xpLost, gold = p.gold - goldLost, streak = 0)
            messages += SystemMessage.Penalty(missedDays, xpLost, goldLost)
        }

        // Never miss twice: one miss is a warning, the second in a row costs gold and a stat point.
        val warned = mutableListOf<String>()
        val slips = mutableListOf<HabitSlip>()
        val slipped = mutableSetOf<Long>()
        val recent = maxOf(state.lastResetDay, today - 14) until today
        state.habits.forEach { h ->
            var count = 0
            var warn = false
            if (h.freq == HabitFreq.WEEKLY) {
                recent.filter { HabitLogic.weekStartOf(it, weekStart) + 6 == it }.forEach { end ->
                    val ws = end - 6
                    if (ws < h.createdDay || HabitLogic.weekExcused(h, ws)) return@forEach
                    val run = HabitLogic.weekMissRun(h, ws, weekStart)
                    if (run >= 2) count++ else if (run == 1 && end >= today - 7) warn = true
                }
            } else {
                recent.forEach { d ->
                    val run = HabitLogic.missRun(h, d)
                    if (run >= 2) count++ else if (run == 1 && d == today - 1) warn = true
                }
            }
            if (count > 0) {
                slipped += h.id
                val gold = min(maxOf(0, p.gold), HabitLogic.SLIP_GOLD * count)
                val points = min(count, HabitLogic.SLIP_POINTS_CAP)
                p = drainStat(p.copy(gold = p.gold - gold), h.stat, points)
                slips += HabitSlip(h.name, h.argb, h.stat, gold, points)
            } else if (warn) warned += h.name
        }
        if (warned.isNotEmpty() || slips.isNotEmpty()) messages += SystemMessage.HabitSlips(warned, slips)

        // Back from vacation.
        var vacation = state.vacation
        if (vacation != null && today > vacation.to) {
            messages += SystemMessage.WelcomeBack((vacation.to - vacation.from + 1).toInt())
            vacation = null
        }

        val quests = state.quests
            .filter { it.daily || !it.done } // cleared one-off quests leave the board
            .map { if (it.daily) it.copy(done = false, paidXp = 0, paidGold = 0) else it }

        // The shadow army: upkeep, neglect, fading, and a boss fight after a failed day.
        val (army0, armyMsgs) = ShadowLogic.rollover(state.copy(player = p), today, missedDays, slipped, rnd)
        messages += armyMsgs
        // Monsters raid the plants of the habits missed twice; their guards stand in the way.
        val (raided, raid) = SanctuaryLogic.raids(state.copy(player = p, army = army0), slipped)
        raid?.let { messages += it }
        val army = raided.army

        return Result(
            state.copy(
                player = p, quests = quests, lastResetDay = today, dailyBonusClaimed = false, army = army, sanctuary = raided.sanctuary,
                log = state.log.filterKeys { it > today - 400 },
                vacation = vacation,
                restDays = state.restDays.filter { it > today - 400 }.toSet(),
            ),
            messages,
        )
    }

    // ---------------------------------------------------------------- vacation

    const val MAX_VACATION_DAYS = 30

    /**
     * Starts a vacation from [from] to [to] (inclusive, at most [MAX_VACATION_DAYS] days). Habits
     * aren't expected on those days, streaks freeze, and the day after is a penalty-free recovery day.
     */
    fun startVacation(state: GameState, from: Long, to: Long, pauseClasses: Boolean): Result {
        if (state.player == null || to < from) return Result(state)
        val end = minOf(to, from + MAX_VACATION_DAYS - 1)
        val days = (from..end).toSet()
        return Result(
            state.copy(
                vacation = Vacation(from, end, pauseClasses),
                restDays = state.restDays + days + (end + 1),
                habits = state.habits.map { it.copy(paused = it.paused + days) },
            ),
            listOf(SystemMessage.VacationStarted(end)),
        )
    }

    /** Ends a vacation early. Today stays a rest day; the days after are normal again. */
    fun endVacation(state: GameState, today: Long): GameState {
        val v = state.vacation ?: return state
        val future = (today + 1..v.to + 1).toSet()
        return state.copy(
            vacation = null,
            restDays = state.restDays - future,
            habits = state.habits.map { it.copy(paused = it.paused - future) },
        )
    }

    // ---------------------------------------------------------------- ranks

    /** Records the day the current rank was first reached, for the rank gallery. */
    fun stampRank(state: GameState): GameState {
        val p = state.player ?: return state
        if (p.rank in p.rankDays) return state
        return state.copy(player = p.copy(rankDays = p.rankDays + (p.rank to state.lastResetDay)))
    }

    /** Reward for finishing pomodoro focus sessions; the EXP also trains [stat]. */
    fun focusReward(state: GameState, sessions: Int, stat: Stat, nextPhase: String): Result =
        Devil.settle(state, plainFocusReward(state, sessions, stat, nextPhase))

    private fun plainFocusReward(state: GameState, sessions: Int, stat: Stat, nextPhase: String): Result {
        val p = state.player ?: return Result(state)
        if (sessions <= 0) return Result(state)
        // Mage shadows sharpen focus.
        val xp = Math.round(FOCUS_XP * sessions * (1 + ShadowLogic.focusBonus(state.army)))
        val gold = FOCUS_GOLD * sessions
        val trained = p.copy(
            gold = p.gold + gold,
            statXp = p.statXp + (stat to (p.statXp[stat] ?: 0) + FOCUS_XP * sessions),
        )
        val (leveled, msgs) = grantXp(trained, xp)
        val (army, armyMsgs) = ShadowLogic.onFocus(state.army, leveled, sessions)
        return Result(
            state.copy(player = leveled, army = army).logged { it.copy(xp = it.xp + xp, gold = it.gold + gold, focus = it.focus + sessions) },
            listOf(SystemMessage.FocusComplete(sessions, xp, gold, stat, nextPhase)) + msgs + armyMsgs,
        )
    }

    /** Gold for whole waking hours spent away from social apps. */
    fun cleanHoursReward(state: GameState, hours: Int): Result =
        Devil.settle(state, plainCleanHoursReward(state, hours))

    private fun plainCleanHoursReward(state: GameState, hours: Int): Result {
        val p = state.player ?: return Result(state)
        if (hours <= 0) return Result(state)
        val gold = hours * CleanHours.GOLD_PER_HOUR
        return Result(
            state.copy(player = p.copy(gold = p.gold + gold), army = ShadowLogic.onCleanHours(state.army, hours)).logged { it.copy(gold = it.gold + gold, cleanHours = it.cleanHours + hours) },
            listOf(SystemMessage.CleanHours(hours, gold)),
        )
    }

    // ---------------------------------------------------------------- habits

    fun addHabit(state: GameState, h: Habit): GameState {
        // A habit created mid-vacation isn't expected until the vacation ends.
        val paused = state.vacation?.let { v -> (maxOf(v.from, h.createdDay)..v.to).toSet() } ?: emptySet()
        return state.copy(habits = state.habits + h.copy(id = state.nextId, name = h.name.trim(), paused = paused), nextId = state.nextId + 1)
    }

    /** Edits a habit's settings; its history, intensity level and vacation days are kept. */
    fun editHabit(state: GameState, h: Habit): GameState =
        state.copy(habits = state.habits.map {
            if (it.id == h.id) h.copy(
                name = h.name.trim().ifEmpty { it.name }, done = it.done, lite = it.lite, createdDay = it.createdDay,
                paused = it.paused, level = it.level, raisedOn = it.raisedOn, mutedDay = it.mutedDay,
            ) else it
        })

    fun deleteHabit(state: GameState, id: Long): GameState =
        state.copy(
            habits = state.habits.filterNot { it.id == id }.map { if (it.anchorId == id) it.copy(anchorId = 0) else it },
            army = ShadowLogic.onHabitDeleted(state.army, id, state.lastResetDay),
        )

    private fun payHabit(p: Player, h: Habit, gold: Int, xp: Int): Pair<Player, List<SystemMessage>> =
        if (gold >= 0 && xp >= 0) grantXp(p.copy(gold = p.gold + gold, statXp = p.statXp + (h.stat to (p.statXp[h.stat] ?: 0) + xp)), xp)
        else removeXp(
            // Taking a reward back may leave gold negative.
            p.copy(gold = p.gold + gold, statXp = p.statXp + (h.stat to maxOf(0, (p.statXp[h.stat] ?: 0) + xp))),
            -xp,
        ) to emptyList()

    /**
     * Checks a habit in on [day] (today or yesterday). [lite] = done at a lower intensity: it keeps
     * the streak but pays half. Checking in again the same way undoes it; checking in the other
     * way switches between full and lite and settles the difference.
     */
    fun toggleHabit(state: GameState, id: Long, day: Long, weekStart: Int = 1, lite: Boolean = false): Result =
        Devil.settle(state, plainToggleHabit(state, id, day, weekStart, lite))

    private fun plainToggleHabit(state: GameState, id: Long, day: Long, weekStart: Int, lite: Boolean): Result {
        val p = state.player ?: return Result(state)
        val h = state.habits.find { it.id == id } ?: return Result(state)
        val today = state.lastResetDay
        if (day > today || day < today - 1) return Result(state)
        fun withH(nh: Habit) = state.habits.map { if (it.id == id) nh else it }

        if (day in h.done) {
            val wasLite = day in h.lite
            if (wasLite == lite) {
                // Undo.
                val gold = HabitLogic.gold(h, wasLite)
                val xp = HabitLogic.xp(h, wasLite)
                val (reverted, _) = payHabit(p, h, -gold, -xp)
                return Result(
                    state.copy(player = reverted, habits = withH(h.copy(done = h.done - day, lite = h.lite - day)),
                        army = ShadowLogic.onHabitUnchecked(state.army, h, wasLite))
                        .logged { it.copy(xp = it.xp - xp, gold = it.gold - gold, habits = maxOf(0, it.habits - 1)) }
                )
            }
            // Switch full <-> lite.
            val dGold = HabitLogic.gold(h, lite) - HabitLogic.gold(h, wasLite)
            val dXp = HabitLogic.xp(h, lite) - HabitLogic.xp(h, wasLite)
            val (paid, msgs) = payHabit(p, h, dGold, dXp)
            return Result(
                state.copy(player = paid, habits = withH(h.copy(lite = if (lite) h.lite + day else h.lite - day)))
                    .logged { it.copy(xp = it.xp + dXp, gold = it.gold + dGold) },
                msgs,
            )
        }

        val gold = HabitLogic.gold(h, lite)
        val xp = HabitLogic.xp(h, lite)
        val doneH = h.copy(done = h.done + day, lite = if (lite) h.lite + day else h.lite)
        val (leveled, msgs) = payHabit(p, h, gold, xp)
        val streak = HabitLogic.streak(doneH, today, weekStart)
        val streakBefore = HabitLogic.streak(h, today, weekStart)
        val extra = buildList {
            if (streak in HabitLogic.MILESTONES && streakBefore < streak)
                add(SystemMessage.HabitMilestone(h.name, streak, h.argb, HabitLogic.streakUnit(h)))
            if (h.form == HabitForm.BUNDLE && h.want.isNotBlank() && day == today)
                add(SystemMessage.BundleUnlocked(h.name, h.want, h.argb))
        }
        val (army, armyMsgs) = ShadowLogic.onHabitChecked(state.army, leveled, h, lite, streakBefore, streak, h.freq == HabitFreq.WEEKLY, today)
        return Result(
            state.copy(player = leveled, habits = withH(doneH), army = army)
                .logged { it.copy(xp = it.xp + xp, gold = it.gold + gold, habits = it.habits + 1) },
            extra + msgs + armyMsgs,
        )
    }

    /** Raises a habit's intensity by about 10%, for a one-time bonus and better pay from now on. */
    fun raiseIntensity(state: GameState, id: Long): Result =
        Devil.settle(state, plainRaiseIntensity(state, id))

    private fun plainRaiseIntensity(state: GameState, id: Long): Result {
        val p = state.player ?: return Result(state)
        val h = state.habits.find { it.id == id } ?: return Result(state)
        val today = state.lastResetDay
        if (!HabitLogic.canRaise(h, today)) return Result(state)
        val raised = h.copy(target = HabitLogic.nextTarget(h), level = h.level + 1, raisedOn = today)
        val (leveled, msgs) = payHabit(p, h, HabitLogic.RAISE_GOLD, HabitLogic.RAISE_XP)
        return Result(
            state.copy(player = leveled, habits = state.habits.map { if (it.id == id) raised else it })
                .logged { it.copy(xp = it.xp + HabitLogic.RAISE_XP, gold = it.gold + HabitLogic.RAISE_GOLD) },
            listOf(SystemMessage.IntensityUp(h.name, h.argb, HabitLogic.amountText(raised), HabitLogic.RAISE_GOLD, HabitLogic.RAISE_XP)) + msgs,
        )
    }

    /** Silences a habit's reminders for [day] only, or for good. */
    fun muteHabit(state: GameState, id: Long, day: Long, forever: Boolean): GameState =
        state.copy(habits = state.habits.map {
            when {
                it.id != id -> it
                forever -> it.copy(remind = false, alarms = 0)
                else -> it.copy(mutedDay = day)
            }
        })

    /** Hides a one-off gate until [until]. Daily dungeons can't be snoozed. */
    fun snoozeQuest(state: GameState, id: Long, until: Long): GameState =
        state.copy(quests = state.quests.map { if (it.id == id && !it.daily && !it.done) it.copy(snoozedUntil = until) else it })

    // ---------------------------------------------------------------- weekly report

    /** Summary of the week starting on [weekStartDay], compared with the week before. */
    fun weekReport(
        state: GameState,
        weekStartDay: Long,
        appMinutes: Map<GuardedApp, Int> = emptyMap(),
        prevAppMinutes: Map<GuardedApp, Int> = emptyMap(),
    ): WeekReport {
        val days = weekStartDay..weekStartDay + 6
        val logs = days.map { it to (state.log[it] ?: DayLog()) }
        val prev = (weekStartDay - 7 until weekStartDay).map { state.log[it] ?: DayLog() }
        var due = 0
        var done = 0
        state.habits.forEach { h ->
            if (h.freq == HabitFreq.WEEKLY) {
                if (weekStartDay + 6 >= h.createdDay) {
                    due += h.perWeek
                    done += minOf(h.perWeek, h.done.count { it in days })
                }
            } else {
                days.filter { HabitLogic.isScheduled(h, it) }.forEach { d -> due++; if (d in h.done) done++ }
            }
        }
        val best = logs.maxByOrNull { it.second.xp }?.takeIf { it.second.xp > 0 }
        return WeekReport(
            weekStart = weekStartDay,
            xp = logs.sumOf { it.second.xp },
            gold = logs.sumOf { it.second.gold },
            quests = logs.sumOf { it.second.quests },
            focus = logs.sumOf { it.second.focus },
            cleanHours = logs.sumOf { it.second.cleanHours },
            habitsDone = done,
            habitsDue = due,
            prevXp = prev.sumOf { it.xp },
            prevQuests = prev.sumOf { it.quests },
            bestDay = best?.first,
            bestDayXp = best?.second?.xp ?: 0,
            appMinutes = appMinutes,
            prevAppMinutes = prevAppMinutes,
        )
    }

    // ---------------------------------------------------------------- reward side effects

    /**
     * Drains [points] from a stat: trained points first, then allocated ones. Never drops below the base value.
     */
    fun drainStat(p: Player, stat: Stat, points: Int): Player {
        var left = points
        var trained = p.statXp[stat] ?: 0
        var alloc = p.allocated[stat] ?: 0
        val fromTrained = min(left, trained / STAT_XP_PER_POINT)
        trained -= fromTrained * STAT_XP_PER_POINT
        left -= fromTrained
        val fromAlloc = min(left, alloc)
        alloc -= fromAlloc
        return p.copy(statXp = p.statXp + (stat to trained), allocated = p.allocated + (stat to alloc))
    }

    const val FOCUS_XP = 30
    const val FOCUS_GOLD = 4

    fun allocate(state: GameState, stat: Stat): GameState {
        val p = state.player ?: return state
        if (p.statPoints <= 0) return state
        return state.copy(
            player = p.copy(
                statPoints = p.statPoints - 1,
                allocated = p.allocated + (stat to (p.allocated[stat] ?: 0) + 1),
            )
        )
    }

    fun addQuest(state: GameState, title: String, stat: Stat, difficulty: Difficulty, daily: Boolean, snoozedUntil: Long = 0): GameState =
        state.copy(
            quests = state.quests + Quest(state.nextId, title.trim(), stat, difficulty, daily, snoozedUntil = if (daily) 0 else snoozedUntil),
            nextId = state.nextId + 1,
        )

    fun setAvatar(state: GameState, avatar: String): GameState =
        state.copy(player = state.player?.copy(avatar = avatar))

    fun rename(state: GameState, name: String): GameState =
        if (name.isBlank()) state else state.copy(player = state.player?.copy(name = name.trim().take(20)))

    /**
     * Edits a dungeon. A cleared dungeon only allows its title to change, because its rewards were
     * already paid at the old rank; revert the clear first to change anything else.
     */
    fun editQuest(state: GameState, id: Long, title: String, stat: Stat, difficulty: Difficulty, daily: Boolean): GameState =
        state.copy(quests = state.quests.map { q ->
            when {
                q.id != id -> q
                q.done -> q.copy(title = title.trim().ifEmpty { q.title })
                else -> q.copy(title = title.trim().ifEmpty { q.title }, stat = stat, difficulty = difficulty, daily = daily)
            }
        })

    /** Removes XP, dropping levels (and the points they gave) if needed. */
    fun removeXp(p: Player, amount: Int): Player {
        var level = p.level
        var xp = p.xp - amount
        var points = p.statPoints
        while (xp < 0 && level > 1) {
            level--
            xp += xpForLevel(level)
            points = maxOf(0, points - POINTS_PER_LEVEL)
        }
        return p.copy(level = level, xp = xp.coerceAtLeast(0), statPoints = points)
    }

    /** Un-clears a dungeon raided by mistake, taking back exactly what it paid. */
    fun uncompleteQuest(state: GameState, id: Long): Result =
        Devil.settle(state, plainUncompleteQuest(state, id))

    private fun plainUncompleteQuest(state: GameState, id: Long): Result {
        val p = state.player ?: return Result(state)
        val q = state.quests.find { it.id == id } ?: return Result(state)
        if (!q.done) return Result(state)
        val d = q.difficulty
        val revertBonus = q.daily && state.dailyBonusClaimed
        var xp = if (q.paidXp > 0) q.paidXp else d.xp
        var gold = if (q.paidXp > 0) q.paidGold else d.gold
        var streak = p.streak
        if (revertBonus) {
            xp += DAILY_BONUS_XP
            gold += DAILY_BONUS_GOLD
            streak = maxOf(0, streak - 1)
        }
        // Taking a reward back may push gold below zero: the debt stays until it's earned back.
        val reverted = removeXp(
            p.copy(
                gold = p.gold - gold,
                questsCleared = maxOf(0, p.questsCleared - 1),
                statXp = p.statXp + (q.stat to maxOf(0, (p.statXp[q.stat] ?: 0) - d.xp)),
                streak = streak,
            ),
            xp,
        )
        return Result(
            state.copy(
                player = reverted,
                quests = state.quests.map { if (it.id == id) it.copy(done = false, paidXp = 0, paidGold = 0) else it },
                dailyBonusClaimed = if (revertBonus) false else state.dailyBonusClaimed,
                army = ShadowLogic.onQuestReverted(state.army, q),
            ).logged { it.copy(xp = it.xp - xp, gold = it.gold - gold, quests = maxOf(0, it.quests - 1)) }
        )
    }

    fun deleteQuest(state: GameState, id: Long): GameState =
        state.copy(quests = state.quests.filterNot { it.id == id })

    fun addReward(
        state: GameState, title: String, cost: Int, passMinutes: Int = 0, passApp: GuardedApp = GuardedApp.YOUTUBE,
        penaltyStat: Stat? = null, penaltyPoints: Int = 0,
    ): GameState =
        state.copy(
            rewards = state.rewards + Reward(
                state.nextId, title.trim(), cost, passMinutes.coerceAtLeast(0), passApp,
                penaltyStat.takeIf { penaltyPoints > 0 }, if (penaltyStat == null) 0 else penaltyPoints.coerceIn(0, 5),
            ),
            nextId = state.nextId + 1,
        )

    /** Edits a reward in place (same id). */
    fun editReward(state: GameState, r: Reward): GameState =
        state.copy(rewards = state.rewards.map {
            if (it.id != r.id) it else r.copy(
                title = r.title.trim().ifEmpty { it.title }, cost = r.cost.coerceAtLeast(0),
                penaltyStat = r.penaltyStat.takeIf { r.penaltyPoints > 0 },
                penaltyPoints = if (r.penaltyStat == null) 0 else r.penaltyPoints.coerceIn(0, 5),
            )
        })

    /** Older saves: give the built-in unhealthy rewards the stat cost new players start with. */
    fun addDefaultPenalties(state: GameState): GameState = state.copy(rewards = state.rewards.map { r ->
        if (r.penaltyStat != null) r else when (r.title) {
            "Favourite snack" -> r.copy(penaltyStat = Stat.VIT, penaltyPoints = 1)
            "Lazy morning" -> r.copy(penaltyStat = Stat.AGI, penaltyPoints = 1)
            else -> r
        }
    })

    fun deleteReward(state: GameState, id: Long): GameState =
        state.copy(rewards = state.rewards.filterNot { it.id == id })

    /** The Shop's mana crystal: gold for a permanent +10 max mana (each one costs more). */
    fun buyManaCrystal(state: GameState): Result =
        Devil.settle(state, plainBuyManaCrystal(state))

    private fun plainBuyManaCrystal(state: GameState): Result {
        val p = state.player ?: return Result(state)
        val a = state.army
        val cost = ShadowLogic.crystalCost(a)
        if (!a.unlocked || p.gold < cost) return Result(state)
        return Result(
            state.copy(player = p.copy(gold = p.gold - cost), army = ShadowLogic.buyCrystal(a)),
            listOf(SystemMessage.RewardClaimed("Mana Crystal · +${ShadowLogic.CRYSTAL_MANA} max mana", cost)),
        )
    }

    /** A Shadow Market item: resupply, elixir, tonic or rune. */
    fun buyMarket(state: GameState, item: MarketItem): Result =
        Devil.settle(state, plainBuyMarket(state, item))

    private fun plainBuyMarket(state: GameState, item: MarketItem): Result {
        val p = state.player ?: return Result(state)
        val a = state.army
        if (!a.unlocked || p.gold < item.price || ShadowLogic.marketBlock(a, item) != null) return Result(state)
        return Result(
            state.copy(player = p.copy(gold = p.gold - item.price), army = ShadowLogic.useMarket(a, item)),
            listOf(SystemMessage.RewardClaimed(item.label, item.price)),
        )
    }

    /** Buys a reward. Unhealthy rewards also drain attribute points. */
    fun buyReward(state: GameState, id: Long): Result =
        Devil.settle(state, plainBuyReward(state, id))

    private fun plainBuyReward(state: GameState, id: Long): Result {
        val p = state.player ?: return Result(state)
        val reward = state.rewards.find { it.id == id } ?: return Result(state)
        if (p.gold < reward.cost || Devil.passBlock(state, reward) != null) return Result(state)
        val loan = if (reward.isPass && Devil.usesBorrowed(state, reward.cost)) state.loan?.let { it.copy(passes = it.passes + 1) } else state.loan
        var paid = p.copy(gold = p.gold - reward.cost)
        if (reward.hasPenalty) paid = drainStat(paid, reward.penaltyStat!!, reward.penaltyPoints)
        return Result(
            state.copy(player = paid, loan = loan),
            listOf(
                SystemMessage.RewardClaimed(
                    reward.title, reward.cost, reward.passMinutes, reward.passApp,
                    reward.penaltyStat.takeIf { reward.hasPenalty }, if (reward.hasPenalty) reward.penaltyPoints else 0,
                )
            ),
        )
    }
}
