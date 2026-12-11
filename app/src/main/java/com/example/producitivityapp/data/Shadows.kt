package com.example.producitivityapp.data

import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random

// ==================================================================== the army's pieces

/** A shadow's body is decided by the stat it came from. */
enum class ShadowForm(val stat: Stat, val label: String, val weapon: String, val buff: String) {
    KNIGHT(Stat.STR, "Knight", "Shadow blade", "EXP on STR dungeons · attack in battle"),
    GUARDIAN(Stat.VIT, "Guardian", "Blade and shadow ward", "EXP on VIT dungeons · softens penalties"),
    ASSASSIN(Stat.AGI, "Assassin", "Phantom blade", "EXP on AGI dungeons · extra gold"),
    MAGE(Stat.INT, "Mage", "Blade and void orb", "EXP on INT dungeons · focus-session EXP"),
    SCOUT(Stat.SEN, "Scout", "Wind-touched blade", "EXP on SEN dungeons · more mana");

    companion object {
        fun of(stat: Stat) = entries.first { it.stat == stat }
    }
}

/**
 * [cost] is the mana a shadow of this grade takes to hold and to keep summoned, [might] its base
 * strength in battle, [buff] what each active shadow adds to its form's bonus.
 */
enum class ShadowGrade(val label: String, val minPower: Int, val cost: Int, val might: Int, val buff: Float) {
    SOLDIER("Soldier", 0, 10, 20, .01f),
    ELITE("Elite", 100, 15, 50, .02f),
    KNIGHT("Knight", 300, 25, 100, .03f),
    COMMANDER("Commander", 800, 40, 200, .05f),
    MARSHAL("Marshal", 2000, 60, 400, .08f),
}

enum class ShadowSource(val label: String) {
    DUNGEON("Hard dungeon"),
    HABIT("Habit milestone"),
    PERFECT_WEEK("Perfect week"),
    BOSS("Weekly boss"),
}

data class Shadow(
    val id: Long,
    val name: String,
    val stat: Stat,
    val source: ShadowSource,
    /** What it was extracted from, in words. */
    val origin: String,
    val born: Long,
    val power: Int = 0,
    /** 0–100. Neglect wears it down; at 0 the shadow fades. */
    val loyalty: Int = 80,
    val grade: ShadowGrade = ShadowGrade.SOLDIER,
    /** Hurt in battle: resting until healed with mana. */
    val injured: Boolean = false,
    /** Habit this shadow is bound to (0 = none). */
    val habitId: Long = 0,
    /** Check-ins and battles it represents. */
    val kills: Int = 0,
    /** A name given by the player (Commanders and above). */
    val title: String = "",
) {
    val form get() = ShadowForm.of(stat)
    val displayName get() = title.ifBlank { name }
    val might get() = grade.might + power
    /** Seed for the shadow's look: the same shadow always looks the same. */
    val seed get() = (id * 7919 + name.hashCode()).toInt()
    val snap get() = ShadowSnap(displayName, form, grade, seed)
}

data class FallenShadow(val shadow: Shadow, val day: Long, val reason: String, val revivable: Boolean)

/** A defeated dungeon, habit or boss whose shadow can still be extracted. */
data class ExtractionOffer(
    val id: Long,
    val name: String,
    val stat: Stat,
    val source: ShadowSource,
    val origin: String,
    /** Difficulty rank for dungeons (B = 3 … S = 5); 0 otherwise. */
    val tier: Int,
    val startPower: Int,
    /** Cleared through a focus clock: easier to extract. */
    val focused: Boolean,
    val day: Long,
    val habitId: Long = 0,
    val questId: Long = 0,
    val attempts: Int = 0,
)

/** This week's army story, for the Sunday review. */
data class ArmyWeek(
    val extracted: Int = 0,
    val promoted: Int = 0,
    val fallen: Int = 0,
    val won: Int = 0,
    val lost: Int = 0,
    val powerAtStart: Int = 0,
    val manaGained: Int = 0,
)

data class Army(
    val unlocked: Boolean = false,
    /** B, A and S rank dungeons cleared: one of the unlock requirements. */
    val hardClears: Int = 0,
    val shadows: List<Shadow> = emptyList(),
    val fallen: List<FallenShadow> = emptyList(),
    val offers: List<ExtractionOffer> = emptyList(),
    val mana: Int = 0,
    val maxMana: Int = 0,
    /** Mana crystals bought in the Shop (each one costs more). */
    val crystals: Int = 0,
    /** Highest level already paid out in max mana. */
    val manaLevel: Int = 0,
    /** Days in a row with every daily cleared. */
    val perfectDays: Int = 0,
    val nextId: Long = 1,
    val week: ArmyWeek = ArmyWeek(),
    /** Binding runes from the Shadow Market: each makes one ARISE easier. */
    val runes: Int = 0,
    /** The last day a shadow was raised, and how many were raised that day. */
    val ariseDay: Long = 0,
    val ariseCount: Int = 0,
    /** The shadow the devil holds until an overdue loan is paid (see [Devil]). Not part of the army meanwhile. */
    val hostage: Shadow? = null,
    /** The free first shadow has been given (once, when the army awakens). */
    val starterGiven: Boolean = false,
)

/** One-off goods in the Shop's Shadow Market (the Mana Crystal is separate: it raises max mana). */
enum class MarketItem(val label: String, val blurb: String, val price: Int) {
    RESUPPLY("Mana Resupply", "Refills ${ShadowLogic.RESUPPLY_MANA} mana now. Doesn't raise max mana.", 40),
    ELIXIR("Healing Elixir", "Heals every injured shadow at once.", 60),
    TONIC("Loyalty Tonic", "+${ShadowLogic.TONIC_LOYALTY} loyalty for every shadow.", 50),
    RUNE("Binding Rune", "Your next ARISE is +${ShadowLogic.RUNE_BONUS}% likely to succeed. Holds up to ${ShadowLogic.MAX_RUNES}.", 70),
}

/** What happened when the player held ARISE. */
sealed interface ExtractResult {
    /** [absorbed] above 0: the army was at full size, so the remains gave this shadow that much power instead. */
    data class Success(val shadow: Shadow, val absorbed: Int = 0) : ExtractResult
    data class Failed(val attemptsLeft: Int, val nextChance: Int) : ExtractResult
    data object Lost : ExtractResult
    data object NoRoom : ExtractResult
    /** Today's extractions are used up. */
    data object Spent : ExtractResult
}

/** A figure shown in a battle scene. */
data class ShadowSnap(val name: String, val form: ShadowForm, val grade: ShadowGrade, val seed: Int)

/**
 * One blow in a battle, replayed by the battle scene. [actor] indexes the fighters (-1 = the boss);
 * [target] is the shadow the boss hit. HP values are what is left after the blow.
 */
data class BattleBeat(
    val round: Int,
    val actor: Int,
    val target: Int,
    val damage: Int,
    val crit: Boolean = false,
    /** A shadow of the form the boss is weak to (1.5× damage). */
    val weak: Boolean = false,
    /** The boss's blow was softened by Guardians this round. */
    val guarded: Boolean = false,
    val bossHp: Int,
    val armyHp: Int,
)

// ==================================================================== the rules

object ShadowLogic {
    const val UNLOCK_LEVEL = 10
    const val UNLOCK_HARD_CLEARS = 10
    const val START_MANA = 100
    const val MAX_ATTEMPTS = 3
    const val OFFER_DAYS = 3
    /** Shadows that can be raised in one day. */
    const val ARISE_PER_DAY = 2
    /** A medium army: past this size, remains strengthen a shadow you already have. */
    const val MAX_ARMY = 20
    const val REVIVE_COST = 40
    const val MANA_PER_LEVEL = 10
    const val MANA_PER_RANK = 40
    const val PERFECT_WEEK_MANA = 25
    const val WEEKLY_BOSS_MANA = 30
    const val DAY_COMPLETE_MANA = 15
    const val HABIT_THRESHOLD_DAYS = 21
    const val HABIT_THRESHOLD_WEEKS = 6

    fun crystalCost(a: Army) = 60 + 20 * a.crystals
    const val CRYSTAL_MANA = 10
    const val RESUPPLY_MANA = 50
    const val TONIC_LOYALTY = 25
    const val RUNE_BONUS = 15
    const val MAX_RUNES = 3

    /** Why a market item can't be used right now, or null if it can. */
    fun marketBlock(a: Army, item: MarketItem): String? = when (item) {
        MarketItem.RESUPPLY -> if (a.mana >= a.maxMana) "Mana is full" else null
        MarketItem.ELIXIR -> if (a.shadows.none { it.injured }) "No one is injured" else null
        MarketItem.TONIC -> if (a.shadows.isEmpty() || a.shadows.all { it.loyalty >= 100 }) "Loyalty is full" else null
        MarketItem.RUNE -> if (a.runes >= MAX_RUNES) "Holding $MAX_RUNES already" else null
    }

    fun useMarket(a: Army, item: MarketItem): Army = when (item) {
        MarketItem.RESUPPLY -> a.copy(mana = min(a.maxMana, a.mana + RESUPPLY_MANA))
        MarketItem.ELIXIR -> a.copy(shadows = a.shadows.map { it.copy(injured = false) })
        MarketItem.TONIC -> a.copy(shadows = a.shadows.map { it.copy(loyalty = (it.loyalty + TONIC_LOYALTY).coerceAtMost(100)) })
        MarketItem.RUNE -> a.copy(runes = (a.runes + 1).coerceAtMost(MAX_RUNES))
    }

    // ---------------------------------------------------------------- capacity and summoning

    /** Max mana tied up by the shadows held. */
    fun held(a: Army) = a.shadows.sumOf { it.grade.cost }

    /** Every shadow that is yours, the one the devil holds included. */
    fun size(a: Army) = a.shadows.size + if (a.hostage != null) 1 else 0

    fun atFullSize(a: Army) = size(a) >= MAX_ARMY

    /** Enough max mana to hold one more. */
    fun hasMana(a: Army, grade: ShadowGrade = ShadowGrade.SOLDIER) = held(a) + grade.cost <= a.maxMana

    fun hasRoom(a: Army, grade: ShadowGrade = ShadowGrade.SOLDIER) = hasMana(a, grade) && !atFullSize(a)

    /** Remains can't be raised for want of mana (at full size they are absorbed, which needs none). */
    fun noManaToRaise(a: Army) = !atFullSize(a) && !hasMana(a)

    /** Shadows that can still be raised today. */
    fun ariseLeft(a: Army, today: Long) = (ARISE_PER_DAY - if (a.ariseDay == today) a.ariseCount else 0).coerceAtLeast(0)

    /** At full size, the shadow that takes in remains of [stat]: the weakest of that form, else the weakest of all. */
    fun absorber(a: Army, stat: Stat): Shadow? =
        a.shadows.filter { it.stat == stat }.ifEmpty { a.shadows }.minByOrNull { it.power }

    /**
     * The shadows today's mana can keep summoned, strongest first. Injured shadows rest; the rest
     * stay dormant (no buffs, no battles) and slowly lose loyalty until mana is restored.
     */
    fun active(a: Army): List<Shadow> {
        var left = a.mana
        val out = ArrayList<Shadow>()
        a.shadows.filter { !it.injured }
            .sortedWith(compareByDescending<Shadow> { it.grade.ordinal }.thenByDescending { it.power })
            .forEach { s -> if (s.grade.cost <= left) { left -= s.grade.cost; out += s } }
        return out
    }

    fun armyPower(a: Army) = active(a).sumOf { it.might }

    /** Mana the army burns each working day to stay summoned. */
    fun upkeep(a: Army) = (held(a) * .15f).roundToInt()

    fun strongest(a: Army): Shadow? =
        a.shadows.maxWithOrNull(compareBy<Shadow> { it.grade.ordinal }.thenBy { it.power })

    /** The form that colours the army's sound: its best Commander, otherwise its strongest shadow. */
    fun signatureForm(a: Army): ShadowForm? =
        (a.shadows.filter { it.grade >= ShadowGrade.COMMANDER }.maxByOrNull { it.might } ?: strongest(a))?.form

    // ---------------------------------------------------------------- buffs (active shadows only, capped)

    private fun share(a: Army, form: ShadowForm) = active(a).filter { it.form == form }.sumOf { it.grade.buff.toDouble() }.toFloat()

    fun xpBonus(a: Army, stat: Stat) = share(a, ShadowForm.of(stat)).coerceAtMost(.25f)
    fun goldBonus(a: Army) = share(a, ShadowForm.ASSASSIN).coerceAtMost(.20f)
    fun penaltyShield(a: Army) = (share(a, ShadowForm.GUARDIAN) * 2).coerceAtMost(.40f)
    fun focusBonus(a: Army) = share(a, ShadowForm.MAGE).coerceAtMost(.25f)
    fun manaBonus(a: Army) = (share(a, ShadowForm.SCOUT) * 1.5f).coerceAtMost(.30f)
    fun attackBonus(a: Army) = (share(a, ShadowForm.KNIGHT) * 2).coerceAtMost(.50f)

    // ---------------------------------------------------------------- mana

    fun gainMana(a: Army, amount: Int): Army {
        if (!a.unlocked || amount <= 0) return a
        val gain = (amount * (1 + manaBonus(a))).roundToInt()
        val mana = min(a.maxMana, a.mana + gain)
        return a.copy(mana = mana, week = a.week.copy(manaGained = a.week.manaGained + (mana - a.mana)))
    }

    fun spendMana(a: Army, amount: Int) = a.copy(mana = (a.mana - amount).coerceAtLeast(0))

    // ---------------------------------------------------------------- growth and promotion

    /** The grade [s] has earned with its power, keeping one Commander per form and one Marshal. */
    private fun earnedGrade(a: Army, s: Shadow, marshalAllowed: Boolean): ShadowGrade {
        var g = ShadowGrade.entries.last { s.power >= it.minPower }
        // A hostage keeps its seat: it will be back.
        val all = a.shadows + listOfNotNull(a.hostage)
        if (g == ShadowGrade.MARSHAL && (!marshalAllowed || all.any { it.id != s.id && it.grade == ShadowGrade.MARSHAL }))
            g = ShadowGrade.COMMANDER
        if (g == ShadowGrade.COMMANDER && all.any { it.id != s.id && it.form == s.form && it.grade >= ShadowGrade.COMMANDER })
            g = ShadowGrade.KNIGHT
        return maxOf(g, s.grade)
    }

    fun promote(a: Army, marshalAllowed: Boolean): Pair<Army, List<SystemMessage>> {
        var army = a
        val msgs = ArrayList<SystemMessage>()
        // Strongest first, so the best shadow of a form claims its Commander seat.
        a.shadows.sortedByDescending { it.power }.forEach { s0 ->
            val s = army.shadows.first { it.id == s0.id }
            val g = earnedGrade(army, s, marshalAllowed)
            if (g != s.grade) {
                army = army.copy(
                    shadows = army.shadows.map { if (it.id == s.id) it.copy(grade = g) else it },
                    week = army.week.copy(promoted = army.week.promoted + 1),
                )
                msgs += SystemMessage.ShadowPromoted(s.displayName, s.form, s.grade, g, s.seed)
            }
        }
        return army to msgs
    }

    /** Adds power and loyalty to every shadow matching [which], then checks promotions. */
    fun feed(a: Army, power: Int, loyalty: Int, kills: Int = 0, marshalAllowed: Boolean = false, which: (Shadow) -> Boolean): Pair<Army, List<SystemMessage>> {
        if (!a.unlocked) return a to emptyList()
        val fed = a.copy(shadows = a.shadows.map {
            if (which(it)) it.copy(power = (it.power + power).coerceAtLeast(0), loyalty = (it.loyalty + loyalty).coerceIn(0, 100), kills = (it.kills + kills).coerceAtLeast(0))
            else it
        })
        return promote(fed, marshalAllowed)
    }

    private fun marshalAllowed(p: Player) = p.rank == Rank.S

    // ---------------------------------------------------------------- unlocking

    const val STARTER_NAME = "Shadow of the First Gate"

    /** The free first shadow, given once when the army awakens (only if it has none yet). */
    fun withStarter(a: Army, today: Long): Army {
        if (a.starterGiven) return a
        if (a.shadows.isNotEmpty() || a.fallen.isNotEmpty() || a.hostage != null || a.ariseDay != 0L) return a.copy(starterGiven = true)
        val s = Shadow(a.nextId, STARTER_NAME, Stat.STR, ShadowSource.DUNGEON, "Rose with the army on the day it awakened", today, power = 20, loyalty = 90)
        return a.copy(shadows = listOf(s), nextId = a.nextId + 1, starterGiven = true)
    }

    /** The army awakens: max mana to start with, and its first soldier, free. */
    fun awaken(a: Army, p: Player, today: Long): Army =
        if (a.unlocked) a else withStarter(a.copy(unlocked = true, maxMana = START_MANA, mana = START_MANA, manaLevel = p.level, week = ArmyWeek()), today)

    fun requirementsMet(a: Army, level: Int) = level >= UNLOCK_LEVEL && a.hardClears >= UNLOCK_HARD_CLEARS

    /** Unlocks the army the moment the requirements are met; pays max mana for new levels. */
    fun sync(a: Army, p: Player): Pair<Army, List<SystemMessage>> {
        var army = a
        val msgs = ArrayList<SystemMessage>()
        if (!army.unlocked && requirementsMet(army, p.level)) {
            army = army.copy(unlocked = true, maxMana = START_MANA, mana = START_MANA, manaLevel = p.level, week = ArmyWeek())
            msgs += SystemMessage.ArmyAwakened
        }
        // The army never starts empty: its first soldier rises with it, free.
        if (army.unlocked && !army.starterGiven) army = withStarter(army, java.time.LocalDate.now().toEpochDay())
        if (army.unlocked && p.level > army.manaLevel) {
            val levels = p.level - army.manaLevel
            val ranks = Rank.entries.count { it.minLevel in (army.manaLevel + 1)..p.level }
            val extra = levels * MANA_PER_LEVEL + ranks * MANA_PER_RANK
            army = army.copy(maxMana = army.maxMana + extra, mana = army.mana + extra, manaLevel = p.level)
        }
        return army to msgs
    }

    // ---------------------------------------------------------------- feeding events

    /** A dungeon was cleared: counts toward the unlock, trains its stat's shadows, pays mana, may offer a shadow. */
    fun onQuestCleared(a: Army, p: Player, q: Quest, focused: Boolean, today: Long): Pair<Army, List<SystemMessage>> {
        val hard = q.difficulty >= Difficulty.B
        var army = if (hard) a.copy(hardClears = a.hardClears + 1) else a
        val msgs = ArrayList<SystemMessage>()
        val (synced, m0) = sync(army, p)
        army = synced; msgs += m0
        if (!army.unlocked) return army to msgs
        army = gainMana(army, when (q.difficulty) {
            Difficulty.E -> 1; Difficulty.D -> 2; Difficulty.C -> 4; Difficulty.B -> 6; Difficulty.A -> 9; Difficulty.S -> 12
        })
        val (fed, m1) = feed(army, 1 + q.difficulty.ordinal, 3, kills = 1, marshalAllowed = marshalAllowed(p)) { it.stat == q.stat }
        army = fed; msgs += m1
        if (hard) {
            army = addOffer(army, ExtractionOffer(
                army.nextId, "Shadow of ${q.title}", q.stat, ShadowSource.DUNGEON,
                "${q.difficulty.name}-rank dungeon \"${q.title}\"" + if (focused) ", cleared in a focus raid" else "",
                tier = q.difficulty.ordinal, startPower = when (q.difficulty) { Difficulty.B -> 20; Difficulty.A -> 45; else -> 80 } + if (focused) 10 else 0,
                focused = focused, day = today, questId = q.id,
            ))
            // Once today's two are raised, remains wait quietly in the realm.
            if (ariseLeft(army, today) > 0) msgs += SystemMessage.Extraction(army.offers.last().id)
        }
        return army to msgs
    }

    /** A cleared dungeon was taken back: its offer goes, and so does its unlock credit if still locked. */
    fun onQuestReverted(a: Army, q: Quest): Army {
        val hard = q.difficulty >= Difficulty.B
        return a.copy(
            hardClears = if (hard && !a.unlocked) (a.hardClears - 1).coerceAtLeast(0) else a.hardClears,
            offers = a.offers.filterNot { it.questId == q.id && it.source == ShadowSource.DUNGEON },
        )
    }

    /** Every daily cleared today. */
    fun onDayComplete(a: Army) = gainMana(a, DAY_COMPLETE_MANA)

    /**
     * A habit was checked in. Its bound shadow grows; a long enough streak offers a new shadow
     * (only if the habit has none alive).
     */
    fun onHabitChecked(a: Army, p: Player, h: Habit, lite: Boolean, streakBefore: Int, streakNow: Int, weekly: Boolean, today: Long): Pair<Army, List<SystemMessage>> {
        if (!a.unlocked) return a to emptyList()
        var army = gainMana(a, if (lite) 1 else 3)
        val msgs = ArrayList<SystemMessage>()
        val (fed, m1) = feed(army, if (lite) 2 else 5, 4, kills = 1, marshalAllowed = marshalAllowed(p)) { it.habitId == h.id }
        army = fed; msgs += m1
        val need = if (weekly) HABIT_THRESHOLD_WEEKS else HABIT_THRESHOLD_DAYS
        val hasShadow = army.shadows.any { it.habitId == h.id } || army.offers.any { it.habitId == h.id } || army.hostage?.habitId == h.id
        if (streakBefore < need && streakNow >= need && !hasShadow) {
            army = addOffer(army, ExtractionOffer(
                army.nextId, "Shadow of ${h.name}", h.stat, ShadowSource.HABIT,
                "A ${streakNow}-${if (weekly) "week" else "day"} streak of \"${h.name}\"",
                tier = 0, startPower = 30, focused = false, day = today, habitId = h.id,
            ))
            if (ariseLeft(army, today) > 0) msgs += SystemMessage.Extraction(army.offers.last().id)
        }
        return army to msgs
    }

    /** A habit check-in was undone: take back what it gave. */
    fun onHabitUnchecked(a: Army, h: Habit, lite: Boolean): Army {
        if (!a.unlocked) return a
        return a.copy(
            mana = (a.mana - if (lite) 1 else 3).coerceAtLeast(0),
            shadows = a.shadows.map { if (it.habitId == h.id) it.copy(power = (it.power - if (lite) 2 else 5).coerceAtLeast(0), kills = (it.kills - 1).coerceAtLeast(0)) else it },
        )
    }

    /** Focus sessions feed the Mages and pay mana. */
    fun onFocus(a: Army, p: Player, sessions: Int): Pair<Army, List<SystemMessage>> {
        if (!a.unlocked) return a to emptyList()
        return feed(gainMana(a, 5 * sessions), 3 * sessions, 2, marshalAllowed = marshalAllowed(p)) { it.form == ShadowForm.MAGE }
    }

    fun onCleanHours(a: Army, hours: Int) = gainMana(a, hours)

    /** A habit was deleted: its shadow is laid to rest for good. */
    fun onHabitDeleted(a: Army, habitId: Long, today: Long): Army {
        val bound = a.shadows.filter { it.habitId == habitId }
        return a.copy(
            shadows = a.shadows - bound.toSet(),
            fallen = a.fallen + bound.map { FallenShadow(it.copy(injured = false), today, "Laid to rest with its habit", revivable = false) },
            offers = a.offers.filterNot { it.habitId == habitId },
            hostage = a.hostage?.let { if (it.habitId == habitId) it.copy(habitId = 0) else it },
        )
    }

    private fun addOffer(a: Army, o: ExtractionOffer) = a.copy(offers = a.offers + o, nextId = a.nextId + 1)

    // ---------------------------------------------------------------- extraction

    /** Chance (0–100) that the next ARISE succeeds. Each failure makes the next try easier. */
    fun chance(o: ExtractionOffer, streak: Int, runes: Int = 0): Int {
        val base = when (o.source) {
            ShadowSource.DUNGEON -> when (o.tier) { 3 -> 60; 4 -> 50; else -> 42 }
            ShadowSource.HABIT -> 70
            ShadowSource.PERFECT_WEEK -> 62
            ShadowSource.BOSS -> 38
        }
        return (base + (if (o.focused) 15 else 0) + min(15, streak) + o.attempts * 12 + if (runes > 0) RUNE_BONUS else 0).coerceIn(20, 95)
    }

    /** Most the ARISE ritual (resonance + binding taps) can add to one try. */
    const val MAX_RITUAL_BONUS = 25

    /**
     * One ARISE. [roll] is 0..1 (random in the app, fixed in tests). [bonus] is what the player's
     * ritual earned this try: releasing in the resonance zone and binding taps (0..[MAX_RITUAL_BONUS]).
     */
    fun attempt(a: Army, p: Player, offerId: Long, roll: Float, today: Long, bonus: Int = 0): Triple<Army, ExtractResult, List<SystemMessage>> {
        val o = a.offers.find { it.id == offerId } ?: return Triple(a, ExtractResult.Lost, emptyList())
        if (ariseLeft(a, today) <= 0) return Triple(a, ExtractResult.Spent, emptyList())
        if (noManaToRaise(a)) return Triple(a, ExtractResult.NoRoom, emptyList())
        val pct = min(95, chance(o, p.streak, a.runes) + bonus.coerceIn(0, MAX_RITUAL_BONUS))
        // A binding rune is spent on this try, whatever happens.
        @Suppress("NAME_SHADOWING") val a = if (a.runes > 0) a.copy(runes = a.runes - 1) else a
        if (roll * 100 < pct) {
            val count = if (a.ariseDay == today) a.ariseCount + 1 else 1
            absorber(a, o.stat)?.takeIf { atFullSize(a) }?.let { eater ->
                val fed = a.copy(
                    shadows = a.shadows.map { if (it.id == eater.id) it.copy(power = it.power + o.startPower, loyalty = (it.loyalty + 10).coerceAtMost(100)) else it },
                    offers = a.offers - o, week = a.week.copy(extracted = a.week.extracted + 1), ariseDay = today, ariseCount = count,
                )
                val (army, promoted) = promote(fed, marshalAllowed(p))
                return Triple(army, ExtractResult.Success(army.shadows.first { it.id == eater.id }, absorbed = o.startPower), promoted)
            }
            val s = Shadow(
                id = a.nextId, name = o.name, stat = o.stat, source = o.source, origin = o.origin, born = today,
                power = o.startPower, loyalty = 85, habitId = o.habitId,
            )
            var army = a.copy(
                shadows = a.shadows + s, offers = a.offers - o, nextId = a.nextId + 1,
                week = a.week.copy(extracted = a.week.extracted + 1), ariseDay = today, ariseCount = count,
            )
            // A strong start can promote at once (boss and perfect-week shadows), but silently:
            // the extraction scene already shows the grade.
            army = promote(army, marshalAllowed(p)).first
            return Triple(army, ExtractResult.Success(army.shadows.first { it.id == s.id }), emptyList())
        }
        val tried = o.copy(attempts = o.attempts + 1)
        return if (tried.attempts >= MAX_ATTEMPTS) Triple(a.copy(offers = a.offers - o), ExtractResult.Lost, emptyList())
        else Triple(a.copy(offers = a.offers.map { if (it.id == o.id) tried else it }), ExtractResult.Failed(MAX_ATTEMPTS - tried.attempts, chance(tried, p.streak, a.runes)), emptyList())
    }

    fun dismissOffer(a: Army, offerId: Long) = a.copy(offers = a.offers.filterNot { it.id == offerId })

    // ---------------------------------------------------------------- care

    fun healCost(s: Shadow) = s.grade.cost

    fun heal(a: Army, id: Long): Army {
        val s = a.shadows.find { it.id == id && it.injured } ?: return a
        if (a.mana < healCost(s)) return a
        return spendMana(a, healCost(s)).copy(shadows = a.shadows.map { if (it.id == id) it.copy(injured = false) else it })
    }

    /** Lets a shadow go free. Half its mana cost flows back. */
    fun release(a: Army, id: Long): Army {
        val s = a.shadows.find { it.id == id } ?: return a
        return a.copy(shadows = a.shadows - s, mana = min(a.maxMana, a.mana + s.grade.cost / 2))
    }

    fun rename(a: Army, id: Long, title: String) =
        a.copy(shadows = a.shadows.map { if (it.id == id && it.grade >= ShadowGrade.COMMANDER) it.copy(title = title.trim().take(24)) else it })

    /** A fallen shadow returns as a Soldier: its name and story stay, its power is gone. */
    fun revive(a: Army, index: Int, habits: List<Habit>): Army {
        val f = a.fallen.getOrNull(index) ?: return a
        if (!f.revivable || a.mana < REVIVE_COST || !hasRoom(a)) return a
        val habitOk = f.shadow.habitId != 0L && habits.any { it.id == f.shadow.habitId } && a.shadows.none { it.habitId == f.shadow.habitId }
        val back = f.shadow.copy(
            id = a.nextId, power = 0, grade = ShadowGrade.SOLDIER, loyalty = 60, injured = false,
            habitId = if (habitOk) f.shadow.habitId else 0, title = "",
        )
        return spendMana(a, REVIVE_COST).copy(shadows = a.shadows + back, fallen = a.fallen.filterIndexed { i, _ -> i != index }, nextId = a.nextId + 1)
    }

    // ---------------------------------------------------------------- loss

    private fun bury(a: Army, dead: List<Shadow>, reason: String, today: Long): Army {
        if (dead.isEmpty()) return a
        val ids = dead.map { it.id }.toSet()
        return a.copy(
            shadows = a.shadows.filterNot { it.id in ids },
            fallen = (a.fallen + dead.map { FallenShadow(it.copy(injured = false, loyalty = 0), today, reason, revivable = true) }).takeLast(60),
            week = a.week.copy(fallen = a.week.fallen + dead.size),
        )
    }

    /**
     * End of the day(s). Neglect wears loyalty down: idle days, dormant shadows (not enough mana to
     * keep them summoned), slipped habits and penalties. Shadows at 0 loyalty fade to the Fallen Wall.
     * A penalty also makes the army fight a boss.
     */
    fun rollover(
        state: GameState, today: Long, missedDays: Int, slippedHabits: Set<Long>, rnd: Random,
    ): Pair<Army, List<SystemMessage>> {
        var a = state.army
        val p = state.player ?: return a to emptyList()
        val msgs = ArrayList<SystemMessage>()
        val finished = (state.lastResetDay until today)

        // Perfect days (counted even before the army awakens).
        var perfect = a.perfectDays
        finished.forEach { d ->
            when {
                d in state.restDays -> {}
                d == state.lastResetDay && state.dailyBonusClaimed -> perfect++
                else -> perfect = 0
            }
        }
        val newWeeks = perfect / 7 - a.perfectDays / 7
        a = a.copy(perfectDays = perfect, offers = a.offers.filter { it.day > today - OFFER_DAYS })
        if (!a.unlocked) return a to msgs
        if (newWeeks > 0) {
            val stat = Stat.entries.maxBy { p.statValue(it) }
            a = a.copy(maxMana = a.maxMana + PERFECT_WEEK_MANA * newWeeks)
            a = addOffer(a, ExtractionOffer(
                a.nextId, "Shadow of the Perfect Week", stat, ShadowSource.PERFECT_WEEK,
                "Seven days in a row with every daily cleared", tier = 0, startPower = 110, focused = false, day = today,
            ))
            msgs += SystemMessage.Extraction(a.offers.last().id)
        }

        // Upkeep: keeping the army summoned burns mana every working day.
        val workDays = finished.filter { it !in state.restDays && !state.onVacation(it) }
        a = spendMana(a, upkeep(a) * workDays.size)

        // Neglect.
        val idle = workDays.count { (state.log[it]?.xp ?: 0) == 0 }
        val awake = active(a).map { it.id }.toSet()
        val dormantDays = workDays.size
        a = a.copy(shadows = a.shadows.map { s ->
            var l = s.loyalty - idle * 4
            if (s.id !in awake && !s.injured) l -= dormantDays * 3
            if (s.habitId in slippedHabits) l -= 20
            if (missedDays > 0) l -= 5
            s.copy(loyalty = l.coerceAtMost(100))
        })
        val faded = a.shadows.filter { it.loyalty <= 0 }
        if (faded.isNotEmpty()) {
            a = bury(a, faded, "Faded: its loyalty broke", today)
            msgs += SystemMessage.ShadowsFaded(faded.map { it.snap })
        }

        // A failed day: the System sends a boss after the army.
        if (missedDays > 0) {
            val (fought, m) = battle(a, p, severity = min(missedDays, 3), weekly = false, rnd = rnd, today = today)
            a = fought; m?.let { msgs += it }
        }
        return a to msgs
    }

    private val BOSSES = mapOf(
        Stat.STR to "The Iron Golem of Excuses",
        Stat.VIT to "The Sloth Wraith",
        Stat.AGI to "The Hollow Hound",
        Stat.INT to "The Fog Lich",
        Stat.SEN to "The Blind Watcher",
    )

    fun bossPower(level: Int, severity: Int, weekly: Boolean) =
        if (weekly) 80 + level * 20 else 30 + level * 8 + 25 * severity

    /** Each boss is weak to one kind of shadow, which deals 1.5× damage to it. */
    fun weaknessOf(bossStat: Stat): ShadowForm = when (bossStat) {
        Stat.STR -> ShadowForm.MAGE
        Stat.VIT -> ShadowForm.ASSASSIN
        Stat.AGI -> ShadowForm.GUARDIAN
        Stat.INT -> ShadowForm.SCOUT
        Stat.SEN -> ShadowForm.KNIGHT
    }

    /** At most this many shadows take the field (the strongest summoned ones). */
    const val SQUAD = 7
    const val MAX_ROUNDS = 5

    /** The order shadows act in each round: Scouts mark the boss, Guardians raise shields, then the blades and spells. */
    private val actOrder = listOf(ShadowForm.SCOUT, ShadowForm.GUARDIAN, ShadowForm.KNIGHT, ShadowForm.ASSASSIN, ShadowForm.MAGE)

    /**
     * The army fights a boss, round by round (up to [MAX_ROUNDS]):
     * - Scouts mark the boss (+10% damage for everyone) and hit lightly.
     * - Guardians raise shields: each takes 30% off the boss's next blow (up to 60%).
     * - Knights hit hard, Assassins crit often (35%, double damage), Mages hit hard.
     * - Shadows of the boss's weakness deal 1.5×.
     * - Then the boss strikes one shadow, and the blow hurts the whole line.
     * The side that runs out of HP first loses; after the last round the healthier side wins.
     *
     * Win: shadows that took the boss's blows are injured (heal them with mana), the squad grows.
     * Lose: one or two of the battered shadows fall. A weekly win also raises max mana and lets you
     * extract the boss. [forceWin] fixes the outcome (developer panel).
     */
    fun battle(a: Army, p: Player, severity: Int, weekly: Boolean, rnd: Random, today: Long, forceWin: Boolean? = null): Pair<Army, SystemMessage.ShadowBattle?> {
        val active = active(a)
        if (!a.unlocked || active.isEmpty()) return a to null
        val stat = Stat.entries.minBy { p.statValue(it) + rnd.nextInt(3) }
        val weak = weaknessOf(stat)
        val bossName = (if (weekly) "Weekly Boss: " else "") + BOSSES.getValue(stat)
        val fighters = active.sortedByDescending { it.might }.take(SQUAD)
        val atk = 1 + attackBonus(a)
        val army = (fighters.sumOf { it.might } * atk).roundToInt()
        val bossEff = (bossPower(p.level, severity, weekly) * (1 - penaltyShield(a) / 2)).roundToInt()

        // ---- the fight
        val bossMax = bossEff * 3
        val armyMax = (fighters.sumOf { it.might } * 3).coerceAtLeast(1)
        var bossHp = bossMax
        var armyHp = armyMax
        val armyMul = when (forceWin) { true -> 5f; false -> .25f; null -> 1f }
        val bossMul = when (forceWin) { true -> .2f; false -> 5f; null -> 1f }
        val marked = fighters.any { it.form == ShadowForm.SCOUT }
        val order = fighters.indices.sortedBy { actOrder.indexOf(fighters[it].form) }
        val beats = ArrayList<BattleBeat>()
        val taken = IntArray(fighters.size)
        var round = 0
        while (round < MAX_ROUNDS && bossHp > 0 && armyHp > 0) {
            round++
            var guard = 0f
            for (i in order) {
                if (bossHp <= 0) break
                val s = fighters[i]
                if (s.form == ShadowForm.GUARDIAN) guard = (guard + .3f).coerceAtMost(.6f)
                val crit = rnd.nextFloat() < when (s.form) { ShadowForm.ASSASSIN -> .35f; ShadowForm.KNIGHT -> .12f; else -> .06f }
                val role = when (s.form) {
                    ShadowForm.KNIGHT -> 1.15f; ShadowForm.GUARDIAN -> .6f; ShadowForm.ASSASSIN -> 1f; ShadowForm.MAGE -> 1.1f; ShadowForm.SCOUT -> .8f
                }
                val isWeak = s.form == weak
                val dmg = (s.might * atk * .75f * role * (.8f + .4f * rnd.nextFloat()) *
                    (if (crit) 2f else 1f) * (if (isWeak) 1.5f else 1f) * (if (marked) 1.1f else 1f) * armyMul).roundToInt().coerceAtLeast(1)
                bossHp = (bossHp - dmg).coerceAtLeast(if (forceWin == false) bossMax / 8 + 1 else 0)
                beats += BattleBeat(round, i, -1, dmg, crit, isWeak, bossHp = bossHp, armyHp = armyHp)
            }
            if (bossHp <= 0) break
            val target = rnd.nextInt(fighters.size)
            val dmg = (bossEff * .6f * (.75f + .5f * rnd.nextFloat()) * (1 - guard) * bossMul).roundToInt().coerceAtLeast(1)
            armyHp = (armyHp - dmg).coerceAtLeast(0)
            taken[target] += dmg
            beats += BattleBeat(round, -1, target, dmg, guarded = guard > 0f, bossHp = bossHp, armyHp = armyHp)
        }
        val won = forceWin ?: when {
            bossHp <= 0 -> true
            armyHp <= 0 -> false
            else -> bossHp.toFloat() / bossMax < armyHp.toFloat() / armyMax
        }
        // The last blow always lands, so the replay ends the way the battle did.
        if (won && bossHp > 0) {
            beats += BattleBeat(round, 0, -1, bossHp, crit = true, weak = fighters[0].form == weak, bossHp = 0, armyHp = armyHp)
            bossHp = 0
        }
        if (!won && armyHp > 0) {
            val target = taken.indices.maxBy { taken[it] }
            taken[target] += armyHp
            beats += BattleBeat(round, -1, target, armyHp, bossHp = bossHp, armyHp = 0)
            armyHp = 0
        }

        // ---- what it cost
        var out = a
        val injured = ArrayList<String>()
        val fallen = ArrayList<String>()
        var reward = ""
        // Hardest-hit first.
        val battered = fighters.indices.sortedByDescending { taken[it] }.map { fighters[it] }
        if (won) {
            val wasHit = battered.filter { taken[fighters.indexOf(it)] > 0 && it.grade != ShadowGrade.MARSHAL }
            val hurt = wasHit.take(3).ifEmpty { fighters.filter { it.grade != ShadowGrade.MARSHAL }.shuffled(rnd).take(1) }
            injured += hurt.map { it.displayName }
            val hurtIds = hurt.map { it.id }.toSet()
            val ids = fighters.map { it.id }.toSet()
            out = out.copy(
                shadows = out.shadows.map { s ->
                    if (s.id in ids) s.copy(power = s.power + if (weekly) 20 else 10, kills = s.kills + 1, injured = s.id in hurtIds || s.injured) else s
                },
                week = out.week.copy(won = out.week.won + 1),
            )
            out = promote(out, marshalAllowed(p)).first
            if (weekly) {
                out = out.copy(maxMana = out.maxMana + WEEKLY_BOSS_MANA)
                out = addOffer(out, ExtractionOffer(
                    out.nextId, BOSSES.getValue(stat), stat, ShadowSource.BOSS, "Defeated as the weekly boss",
                    tier = 0, startPower = 160, focused = false, day = today,
                ))
                reward = "+$WEEKLY_BOSS_MANA MAX MANA · The boss can be extracted"
            }
        } else {
            val deaths = if (bossEff > army * 1.5f) 2 else 1
            // The shadows that took the most punishment fall; the weakest if no one was hit.
            val dead = battered.take(min(deaths, fighters.size))
            fallen += dead.map { it.displayName }
            out = bury(out, dead, "Fell to ${BOSSES.getValue(stat)}", today)
            out = out.copy(week = out.week.copy(lost = out.week.lost + 1))
        }
        val msg = SystemMessage.ShadowBattle(
            bossName = bossName, bossStat = stat, bossPower = bossEff, armyPower = army, won = won, weekly = weekly,
            fighters = fighters.map { it.snap },
            injured = injured, fallen = fallen, reward = reward,
            bossMaxHp = bossMax, armyMaxHp = armyMax, beats = beats, weakness = weak,
        )
        return out to msg
    }

    /**
     * What commanding a battle yourself changes. The blows are already decided; your guards decide
     * who pays for them: each perfect guard in a won battle spares one shadow its injury, and in a
     * lost battle, a perfect guard against every one of the boss's strikes saves one shadow from falling.
     */
    data class Spared(val healed: List<String>, val saved: String?)

    fun spared(m: SystemMessage.ShadowBattle, perfect: Int, strikes: Int): Spared =
        // A boss that never struck while you commanded hurt no one.
        if (m.won) Spared(if (strikes == 0) m.injured else m.injured.take(perfect.coerceAtLeast(0)), null)
        else Spared(emptyList(), if (strikes > 0 && perfect >= strikes) m.fallen.firstOrNull() else null)

    fun applySpared(a: Army, s: Spared): Army {
        var out = a.copy(shadows = a.shadows.map { if (it.displayName in s.healed && it.injured) it.copy(injured = false) else it })
        s.saved?.let { name ->
            val i = out.fallen.indexOfLast { it.shadow.displayName == name }
            if (i >= 0) {
                val f = out.fallen[i]
                out = out.copy(fallen = out.fallen.filterIndexed { j, _ -> j != i }, shadows = out.shadows + f.shadow.copy(injured = true))
            }
        }
        return out
    }

    /** A new week: the weekly boss, then the army review. Resets the week's tally. */
    fun weekly(a: Army, p: Player, rnd: Random, today: Long): Pair<Army, List<SystemMessage>> {
        if (!a.unlocked) return a to emptyList()
        val msgs = ArrayList<SystemMessage>()
        val (fought, battle) = if (a.shadows.size >= 3) battle(a, p, 1, weekly = true, rnd = rnd, today = today) else a to null
        battle?.let { msgs += it }
        val w = fought.week
        val top = strongest(fought)
        msgs += SystemMessage.ArmyReview(
            powerBefore = w.powerAtStart, powerNow = armyPower(fought), size = fought.shadows.size,
            extracted = w.extracted, promoted = w.promoted, fallen = w.fallen, won = w.won, lost = w.lost, manaGained = w.manaGained,
            top = top?.snap,
        )
        return fought.copy(week = ArmyWeek(powerAtStart = armyPower(fought))) to msgs
    }

    /** The Shop's mana crystal: permanently raises max mana. */
    fun buyCrystal(a: Army) = a.copy(maxMana = a.maxMana + CRYSTAL_MANA, mana = a.mana + CRYSTAL_MANA, crystals = a.crystals + 1)
}
