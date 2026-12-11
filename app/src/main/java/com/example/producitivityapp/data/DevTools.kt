package com.example.producitivityapp.data

import kotlin.random.Random

/**
 * Playtesting shortcuts for the developer panel (debug builds only). Everything goes through the
 * real game rules where it can, so what you see is what a player would see.
 */
object DevTools {
    /** A random source whose float rolls are fixed: 0 = everything succeeds, .99 = everything fails. */
    fun fixedRoll(roll: Float) = object : Random() {
        override fun nextBits(bitCount: Int) = 0
        override fun nextFloat() = roll
    }

    // ---------------------------------------------------------------- player

    fun addLevels(s: GameState, levels: Int): GameLogic.Result {
        val p = s.player ?: return GameLogic.Result(s)
        val xp = (0 until levels).sumOf { GameLogic.xpForLevel(p.level + it) } - p.xp
        val (leveled, msgs) = GameLogic.grantXp(p, xp.coerceAtLeast(1))
        return GameLogic.Result(s.copy(player = leveled), msgs)
    }

    fun addGold(s: GameState, gold: Int) = s.copy(player = s.player?.let { it.copy(gold = it.gold + gold) })
    fun addStatPoints(s: GameState, n: Int) = s.copy(player = s.player?.let { it.copy(statPoints = it.statPoints + n) })

    // ---------------------------------------------------------------- army

    fun setUnlocked(s: GameState, on: Boolean): GameState {
        val p = s.player ?: return s
        val a = s.army
        return if (on) s.copy(army = a.copy(
            unlocked = true, hardClears = maxOf(a.hardClears, ShadowLogic.UNLOCK_HARD_CLEARS),
            maxMana = maxOf(a.maxMana, ShadowLogic.START_MANA), mana = maxOf(a.mana, ShadowLogic.START_MANA), manaLevel = maxOf(a.manaLevel, p.level),
        )) else s.copy(army = a.copy(unlocked = false))
    }

    fun addHardClears(s: GameState, n: Int) = s.copy(army = s.army.copy(hardClears = s.army.hardClears + n))
    fun fillMana(s: GameState) = s.copy(army = s.army.copy(mana = s.army.maxMana))
    fun emptyMana(s: GameState) = s.copy(army = s.army.copy(mana = 0))
    fun addMaxMana(s: GameState, n: Int) = s.copy(army = s.army.copy(maxMana = s.army.maxMana + n, mana = s.army.mana + n))

    /** A ready-made shadow of [form] at [grade]. Max mana grows if needed so it always fits. */
    fun addShadow(s: GameState, form: ShadowForm, grade: ShadowGrade): GameState {
        val a = s.army
        val names = mapOf(
            ShadowForm.KNIGHT to "Iron Morning", ShadowForm.GUARDIAN to "Eight Hours", ShadowForm.ASSASSIN to "Quick Errand",
            ShadowForm.MAGE to "Midnight Study", ShadowForm.SCOUT to "Still Mind",
        )
        val sh = Shadow(
            id = a.nextId, name = "Shadow of ${names.getValue(form)} ${a.nextId}", stat = form.stat, source = ShadowSource.DUNGEON,
            origin = "Summoned in the developer panel", born = s.lastResetDay, power = grade.minPower, grade = grade, loyalty = 85,
        )
        val need = ShadowLogic.held(a) + grade.cost
        return s.copy(army = a.copy(
            shadows = a.shadows + sh, nextId = a.nextId + 1,
            maxMana = maxOf(a.maxMana, need), mana = maxOf(a.mana, minOf(need, maxOf(a.maxMana, need))),
        ))
    }

    /** An extraction offer of [source]; returns the new state and the offer's id. */
    fun spawnOffer(s: GameState, source: ShadowSource, stat: Stat): Pair<GameState, Long> {
        val a = s.army
        val (name, origin, tier, power) = when (source) {
            ShadowSource.DUNGEON -> Quad("Shadow of Test Gate", "A-rank dungeon \"Test Gate\"", 4, 45)
            ShadowSource.HABIT -> Quad("Shadow of Test Habit", "A 21-day streak of \"Test Habit\"", 0, 30)
            ShadowSource.PERFECT_WEEK -> Quad("Shadow of the Perfect Week", "Seven days in a row with every daily cleared", 0, 110)
            ShadowSource.BOSS -> Quad("The Sloth Wraith", "Defeated as the weekly boss", 0, 160)
        }
        val o = ExtractionOffer(a.nextId, name, stat, source, origin, tier, power, focused = false, day = s.lastResetDay)
        return s.copy(army = a.copy(offers = a.offers + o, nextId = a.nextId + 1)) to o.id
    }

    private data class Quad(val a: String, val b: String, val c: Int, val d: Int)

    /** Every shadow climbs one grade (Commander and Marshal limits still apply). */
    fun promoteAll(s: GameState): GameLogic.Result {
        val p = s.player ?: return GameLogic.Result(s)
        val raised = s.army.copy(shadows = s.army.shadows.map { sh ->
            val next = ShadowGrade.entries.getOrNull(sh.grade.ordinal + 1) ?: return@map sh
            sh.copy(power = maxOf(sh.power, next.minPower))
        })
        val (army, msgs) = ShadowLogic.promote(raised, p.rank == Rank.S)
        return GameLogic.Result(s.copy(army = army), msgs)
    }

    fun injure(s: GameState, n: Int) = s.copy(army = s.army.copy(shadows = s.army.shadows.mapIndexed { i, sh -> if (i < n) sh.copy(injured = true) else sh }))
    fun drainLoyalty(s: GameState, by: Int) = s.copy(army = s.army.copy(shadows = s.army.shadows.map { it.copy(loyalty = (it.loyalty - by).coerceAtLeast(1)) }))
    fun clearFallen(s: GameState) = s.copy(army = s.army.copy(fallen = emptyList()))

    /** Kills the weakest shadow the way neglect would: it fades to the Fallen Wall. */
    fun killWeakest(s: GameState): GameLogic.Result {
        val weakest = s.army.shadows.minByOrNull { it.might } ?: return GameLogic.Result(s)
        val a = s.army
        return GameLogic.Result(
            s.copy(army = a.copy(
                shadows = a.shadows - weakest,
                fallen = a.fallen + FallenShadow(weakest.copy(loyalty = 0, injured = false), s.lastResetDay, "Faded: its loyalty broke", true),
                week = a.week.copy(fallen = a.week.fallen + 1),
            )),
            listOf(SystemMessage.ShadowsFaded(listOf(weakest.snap))),
        )
    }

    /** A battle with a fixed outcome, through the real battle rules. */
    fun battle(s: GameState, weekly: Boolean, win: Boolean): GameLogic.Result {
        val p = s.player ?: return GameLogic.Result(s)
        val (army, msg) = ShadowLogic.battle(s.army, p, 1, weekly, Random(System.nanoTime()), s.lastResetDay, forceWin = win)
        return GameLogic.Result(s.copy(army = army), listOfNotNull(msg))
    }

    // ---------------------------------------------------------------- exams

    /**
     * A ready-to-poke course scheme: the theory template, three topics linked to the mid-sem and
     * compre, Quiz 1 a few days ago (so it waits for marks), Quiz 2 in two days, the mid-sem in six
     * and the compre in a month.
     */
    fun sampleEvals(b: com.example.producitivityapp.evals.EvalBook, courseId: Long, today: Long): com.example.producitivityapp.evals.EvalBook {
        val L = com.example.producitivityapp.evals.EvalLogic
        var book = L.removeCourse(b, courseId)
        book = com.example.producitivityapp.evals.CourseTemplate.THEORY.parts.fold(book) { acc, p -> L.addComponents(acc, courseId, p.name, p.kind, p.count, p.max, p.best) }
        listOf("Recursion" to 2, "Trees" to 3, "Graphs" to 3).forEach { (n, d) -> book = L.addTopic(book, courseId, n, d) }
        val topics = L.topicsOf(book, courseId).map { it.id }
        val days = mapOf("Quiz 1" to today - 3, "Quiz 2" to today + 2, "Quiz 3" to today + 12, "Mid-sem" to today + 6, "Compre" to today + 30)
        return book.copy(evals = book.evals.map { e ->
            if (e.courseId != courseId) e
            else e.copy(day = days[e.name], topicIds = if (e.name == "Mid-sem" || e.name == "Compre") topics else e.topicIds)
        })
    }

    /** Random marks (40–100%) for everything of the course whose date has passed. */
    fun randomMarks(b: com.example.producitivityapp.evals.EvalBook, courseId: Long, today: Long, rnd: Random = Random(System.nanoTime())) =
        b.copy(evals = b.evals.map { e ->
            if (e.courseId == courseId && e.day != null && e.day < today && !e.graded) e.copy(score = (e.max * (.4f + rnd.nextFloat() * .6f) * 2).let { kotlin.math.round(it) / 2f })
            else e
        })

    /** Moves every dated component of the course [days] earlier (to test "enter your marks" and the plan). */
    fun shiftDates(b: com.example.producitivityapp.evals.EvalBook, courseId: Long, days: Int) =
        b.copy(evals = b.evals.map { if (it.courseId == courseId && it.day != null) it.copy(day = it.day - days) else it })

    // ---------------------------------------------------------------- time

    /**
     * Ends today right now: today's dailies are judged (penalty and boss fight if any are open),
     * upkeep is paid, loyalty decays, and the dailies reset. The date itself doesn't move.
     */
    fun endDay(s: GameState, weekStart: Int): GameLogic.Result {
        val today = s.lastResetDay
        val saved = s.log[today - 1]
        val shifted = s.copy(
            lastResetDay = today - 1,
            log = s.log + ((today - 1) to (s.log[today] ?: DayLog())),
        )
        val r = GameLogic.rollover(shifted, today, weekStart, Random(System.nanoTime()))
        val log = if (saved != null) r.state.log + ((today - 1) to saved) else r.state.log - (today - 1)
        return r.copy(state = r.state.copy(log = log))
    }

    /** Gives a habit [days] days of history ending yesterday, so checking it in today crosses a milestone. */
    fun habitHistory(s: GameState, habitId: Long, days: Int): GameState {
        val today = s.lastResetDay
        return s.copy(habits = s.habits.map { h ->
            if (h.id != habitId) h
            else h.copy(createdDay = minOf(h.createdDay, today - days), done = h.done + (today - days until today), paused = h.paused - (today - days until today).toSet())
        })
    }

    // ---------------------------------------------------------------- exact values

    private fun player(s: GameState, f: (Player) -> Player) = s.copy(player = s.player?.let(f))

    /** Jumps straight to [level] (no level-up scenes, no stat points), keeping EXP inside the level in range. */
    fun setLevel(s: GameState, level: Int) = player(s) { p -> val lv = level.coerceIn(1, 300); p.copy(level = lv, xp = p.xp.coerceAtMost(GameLogic.xpForLevel(lv) - 1)) }
    fun setXp(s: GameState, xp: Int) = player(s) { it.copy(xp = xp.coerceIn(0, it.xpToNext - 1)) }
    fun setGold(s: GameState, gold: Int) = player(s) { it.copy(gold = gold) }
    fun setStatPoints(s: GameState, n: Int) = player(s) { it.copy(statPoints = n.coerceAtLeast(0)) }
    fun setStreak(s: GameState, n: Int) = player(s) { it.copy(streak = n.coerceAtLeast(0), bestStreak = maxOf(it.bestStreak, n)) }
    /** Sets a stat's shown value by changing its allocated points (quest EXP in it stays). */
    fun setStat(s: GameState, stat: Stat, value: Int) = player(s) { p ->
        val other = p.statValue(stat) - (p.allocated[stat] ?: 0)
        p.copy(allocated = p.allocated + (stat to (value - other).coerceAtLeast(0)))
    }

    fun setMana(s: GameState, mana: Int, max: Int) = s.copy(army = s.army.copy(maxMana = max.coerceAtLeast(0), mana = mana.coerceIn(0, max.coerceAtLeast(0))))
    fun setHardClears(s: GameState, n: Int) = s.copy(army = s.army.copy(hardClears = n.coerceAtLeast(0)))

    fun editShadow(s: GameState, id: Long, f: (Shadow) -> Shadow) = s.copy(army = s.army.copy(shadows = s.army.shadows.map { if (it.id == id) f(it) else it }))
    fun deleteShadow(s: GameState, id: Long) = s.copy(army = s.army.copy(shadows = s.army.shadows.filterNot { it.id == id }))
    /** A shadow at [grade] gets at least that grade's power, and no more than the next grade's (so it stays there). */
    fun gradeShadow(s: GameState, id: Long, grade: ShadowGrade) = editShadow(s, id) { sh ->
        val cap = ShadowGrade.entries.getOrNull(grade.ordinal + 1)?.minPower?.minus(1) ?: Int.MAX_VALUE
        sh.copy(grade = grade, power = sh.power.coerceIn(grade.minPower, cap), title = if (grade >= ShadowGrade.COMMANDER) sh.title else "")
    }

    // ---------------------------------------------------------------- time and history

    /** [days] days go by with nothing done: the real end-of-day rules run for each (penalties, decay, raids). */
    fun passDays(s: GameState, days: Int, weekStart: Int): GameLogic.Result {
        val today = s.lastResetDay
        return GameLogic.rollover(s.copy(lastResetDay = today - days.coerceIn(1, 60)), today, weekStart, Random(System.nanoTime()))
    }

    /** [days] days of made-up activity ending yesterday, for the growth chart and reports. */
    fun seedLog(s: GameState, days: Int, rnd: Random = Random(System.nanoTime())): GameState {
        val today = s.lastResetDay
        val made = (today - days until today).associateWith {
            if (rnd.nextFloat() < .15f) DayLog() else DayLog(xp = 20 + rnd.nextInt(180), gold = 5 + rnd.nextInt(40), quests = 1 + rnd.nextInt(5), habits = rnd.nextInt(4), focus = rnd.nextInt(3))
        }
        return s.copy(log = s.log + made)
    }

    fun clearLog(s: GameState) = s.copy(log = emptyMap())

    // ---------------------------------------------------------------- sanctuary

    /** A habit's plant at exactly [care] check-ins: its history becomes the last [care] days before today. */
    fun setCare(s: GameState, habitId: Long, care: Int): GameState {
        val today = s.lastResetDay
        val c = care.coerceIn(0, 120)
        val withHabit = s.copy(habits = s.habits.map { h ->
            if (h.id != habitId) h
            else {
                val keepToday = today in h.done
                val days = (today - c + (if (keepToday) 1 else 0) until today).toSet() + if (keepToday) setOf(today) else emptySet()
                h.copy(done = days, lite = h.lite intersect days, createdDay = minOf(h.createdDay, today - c - 1), paused = h.paused - days)
            }
        })
        return withHabit.copy(sanctuary = withHabit.sanctuary.copy(plants = withHabit.sanctuary.plants + (habitId to (withHabit.sanctuary.plants[habitId] ?: Plant(habitId)).copy(losses = 0))))
    }

    /** The last [days] days before today become misses (one droops it; two invite a raid at the next end of day). */
    fun missDays(s: GameState, habitId: Long, days: Int): GameState {
        val today = s.lastResetDay
        val gone = (today - days until today).toSet()
        return s.copy(habits = s.habits.map { h ->
            if (h.id != habitId) h else h.copy(done = h.done - gone - today, lite = h.lite - gone - today, createdDay = minOf(h.createdDay, today - days - 1), paused = h.paused - gone)
        })
    }

    /** A night raid on one plant, right now, through the real rules. */
    fun raidNow(s: GameState, habitId: Long): GameLogic.Result {
        val (state, msg) = SanctuaryLogic.raids(s, setOf(habitId))
        return GameLogic.Result(state, listOfNotNull(msg))
    }

    fun resetFirstRaid(s: GameState) = s.copy(sanctuary = s.sanctuary.copy(firstRaid = false))
    fun clearRaidLosses(s: GameState) = s.copy(sanctuary = s.sanctuary.copy(plants = s.sanctuary.plants.mapValues { it.value.copy(losses = 0) }))

    // ---------------------------------------------------------------- scenes

    /** One of every cinematic, filled with believable numbers. */
    fun sampleScenes(s: GameState, weekStart: Int): List<Pair<String, SystemMessage>> {
        val p = s.player ?: Player("Hunter")
        val snaps = s.army.shadows.take(7).map { it.snap }.ifEmpty {
            ShadowForm.entries.mapIndexed { i, f -> ShadowSnap("Shadow ${i + 1}", f, ShadowGrade.entries[i % 3], i * 13 + 5) }
        }
        val ws = HabitLogic.weekStartOf(s.lastResetDay, weekStart) - 7
        return listOf(
            "Dungeon cleared" to SystemMessage.QuestCleared("Deadlift day", 70, 18, Stat.STR, Difficulty.B),
            "Daily quest done" to SystemMessage.DailyCleared(GameLogic.DAILY_BONUS_XP, GameLogic.DAILY_BONUS_GOLD, p.streak + 1),
            "Level up" to SystemMessage.LevelUp(p.level + 1, GameLogic.POINTS_PER_LEVEL),
            "Rank up" to SystemMessage.RankUp(Rank.entries.getOrElse(p.rank.ordinal + 1) { Rank.S }),
            "Penalty" to SystemMessage.Penalty(1, 40, 15),
            "Reward bought" to SystemMessage.RewardClaimed("Favourite snack", 80, penaltyStat = Stat.VIT, penaltyPoints = 1),
            "App pass bought" to SystemMessage.RewardClaimed("15 min of YouTube", 30, passMinutes = 15),
            "Focus complete" to SystemMessage.FocusComplete(1, GameLogic.FOCUS_XP, GameLogic.FOCUS_GOLD, Stat.INT, "Break · 5 min"),
            "Morning quote" to SystemMessage.DailyQuote(Quotes.random()),
            "Timer alert" to SystemMessage.TimerAlert("Time's up", "Your timer has finished."),
            "Clean hours" to SystemMessage.CleanHours(3, 3),
            "Habit milestone" to SystemMessage.HabitMilestone("Read", 21, PALETTE[2], "day"),
            "Never miss twice" to SystemMessage.HabitSlips(listOf("Stretch"), listOf(HabitSlip("Run", PALETTE[6], Stat.AGI, 5, 1))),
            "Intensity up" to SystemMessage.IntensityUp("Push-ups", PALETTE[5], "22 reps × 3", HabitLogic.RAISE_GOLD, HabitLogic.RAISE_XP),
            "Temptation bundle" to SystemMessage.BundleUnlocked("Finish 20 push-ups", "one episode", PALETTE[8]),
            "Vacation started" to SystemMessage.VacationStarted(s.lastResetDay + 5),
            "Welcome back" to SystemMessage.WelcomeBack(5),
            "Weekly report" to SystemMessage.WeeklyReport(GameLogic.weekReport(s, ws)),
            "Army awakened" to SystemMessage.ArmyAwakened,
            "Shadow promoted" to SystemMessage.ShadowPromoted(snaps.first().name, snaps.first().form, ShadowGrade.KNIGHT, ShadowGrade.COMMANDER, snaps.first().seed),
            "Shadow named" to SystemMessage.ShadowNamed(snaps.first().copy(grade = ShadowGrade.COMMANDER), "Vesper"),
            "Shadow revived" to SystemMessage.ShadowRevived(snaps.last().copy(grade = ShadowGrade.SOLDIER), ShadowLogic.REVIVE_COST),
            "Shadows faded" to SystemMessage.ShadowsFaded(snaps.take(2)),
            "Laid to rest" to SystemMessage.ShadowsFaded(snaps.takeLast(1), laidToRest = true),
            "Battle: victory" to SystemMessage.ShadowBattle("The Sloth Wraith", Stat.VIT, 220, 640, true, false, snaps, snaps.take(2).map { it.name }, emptyList(), ""),
            "Battle: defeat" to SystemMessage.ShadowBattle("Weekly Boss: The Fog Lich", Stat.INT, 900, 320, false, true, snaps, emptyList(), snaps.takeLast(1).map { it.name }, ""),
            "Weekly boss win" to SystemMessage.ShadowBattle("Weekly Boss: The Iron Golem of Excuses", Stat.STR, 500, 900, true, true, snaps, snaps.take(1).map { it.name }, emptyList(),
                "+${ShadowLogic.WEEKLY_BOSS_MANA} MAX MANA · The boss can be extracted"),
            "Devil: loan signed" to SystemMessage.LoanTaken(60, s.lastResetDay + Devil.TERM),
            "Devil: overdue" to SystemMessage.LoanLate(118, snaps.first()),
            "Devil: debt paid" to SystemMessage.LoanRepaid(118, snaps.first()),
            "Sanctuary: defended" to SystemMessage.SanctuaryRaid(listOf(RaidResult("Read", Species.MOON_LILY, Stage.BLOOM, snaps.first(), false))),
            "Sanctuary: set back" to SystemMessage.SanctuaryRaid(listOf(RaidResult("Stretch", Species.WINDREED, Stage.SPROUT, null, true))),
            "First raid" to SystemMessage.FirstRaid("Read", Species.MOON_LILY, Stage.SPROUT, snaps.first(), awakened = true),
            "Army review" to SystemMessage.ArmyReview(300, 720, snaps.size, 3, 1, 1, 2, 1, 140, snaps.first()),
        )
    }
}
