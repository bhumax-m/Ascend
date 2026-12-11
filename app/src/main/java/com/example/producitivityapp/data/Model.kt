package com.example.producitivityapp.data

/** The five attributes a Player can grow. Every quest trains exactly one. */
enum class Stat(val label: String, val full: String) {
    STR("STR", "Strength"),
    VIT("VIT", "Vitality"),
    AGI("AGI", "Agility"),
    INT("INT", "Intelligence"),
    SEN("SEN", "Sense"),
}

/** Quest grade. Harder quests pay more XP and gold. Gold is deliberately scarce. */
enum class Difficulty(val xp: Int, val gold: Int) {
    E(10, 2),
    D(20, 5),
    C(40, 10),
    B(70, 18),
    A(120, 32),
    S(200, 55),
}

/** Hunter rank, derived from level. */
enum class Rank(val minLevel: Int, val title: String) {
    E(1, "Unawakened"),
    D(10, "Apprentice"),
    C(20, "Seasoned"),
    B(35, "Veteran"),
    A(50, "Elite"),
    S(75, "Monarch of Habit");

    companion object {
        fun forLevel(level: Int): Rank = entries.last { level >= it.minLevel }
    }
}

data class Quest(
    val id: Long,
    val title: String,
    val stat: Stat,
    val difficulty: Difficulty,
    val daily: Boolean,
    val done: Boolean = false,
    /** One-off gates can be snoozed: hidden from the board until this epoch day. */
    val snoozedUntil: Long = 0,
    /** What clearing it actually paid (shadow bonuses included), so a revert takes back exactly that. */
    val paidXp: Int = 0,
    val paidGold: Int = 0,
) {
    fun snoozed(today: Long) = !daily && !done && snoozedUntil > today
}

data class Reward(
    val id: Long,
    val title: String,
    val cost: Int,
    /** Above 0, this reward is an app pass worth that many minutes of screen time in [passApp]. */
    val passMinutes: Int = 0,
    val passApp: GuardedApp = GuardedApp.YOUTUBE,
    /** Unhealthy rewards cost attribute points too, e.g. a snack drains VIT. */
    val penaltyStat: Stat? = null,
    val penaltyPoints: Int = 0,
) {
    val isPass get() = passMinutes > 0
    val hasPenalty get() = penaltyStat != null && penaltyPoints > 0
}

/** Colourful palette shared by habits, courses and custom event types. */
val PALETTE: List<Long> = listOf(
    0xFF3FA9FF, 0xFF52D6FF, 0xFF52F0B4, 0xFF9BE15D, 0xFFFFC94D, 0xFFFF8A3D,
    0xFFFF4D6A, 0xFFFF8AD8, 0xFFA77BFF, 0xFF7D6BFF, 0xFFCFE8FF, 0xFF9AA7BD,
)

enum class HabitFreq(val label: String) {
    DAILY("Daily"),
    WEEKLY("Weekly"),
    DAYS("Set days"),
}

/** How a habit is phrased (Atomic Habits). */
enum class HabitForm(val label: String) {
    PLAIN("Simple"),
    /** "After I [anchor], I will [habit]." */
    STACK("Habit stack"),
    /** "After I [habit I need], I will [habit I want]." */
    BUNDLE("Temptation bundle"),
    /** "I will [habit] at [time] in [location]." */
    PLAN("Time & place"),
}

/** What a habit's intensity is measured in. */
enum class Measure(val label: String, val unit: String) {
    NONE("Just do it", ""),
    TIMES("Times", "×"),
    MINUTES("Minutes", "min"),
    REPS("Reps × sets", "reps"),
}

/** A habit the player is building. Completion is recorded per day. */
data class Habit(
    val id: Long,
    val name: String,
    val argb: Long = PALETTE[0],
    val stat: Stat = Stat.SEN,
    val freq: HabitFreq = HabitFreq.DAILY,
    /** ISO weekdays (1 = Monday … 7 = Sunday) for [HabitFreq.DAYS]. */
    val days: Set<Int> = emptySet(),
    /** Completions wanted per week for [HabitFreq.WEEKLY]. */
    val perWeek: Int = 1,
    val createdDay: Long = 0,
    /** Epoch days on which the habit was done (at full or lite intensity). */
    val done: Set<Long> = emptySet(),
    // ---- blueprint
    val form: HabitForm = HabitForm.PLAIN,
    /** STACK: the routine it follows. If [anchorId] is set, that's another habit. */
    val anchor: String = "",
    val anchorId: Long = 0,
    /** BUNDLE: the treat that comes after. */
    val want: String = "",
    /** Minutes after midnight (PLAN, and when reminders start). -1 = not set. */
    val time: Int = -1,
    val location: String = "",
    // ---- intensity
    val measure: Measure = Measure.NONE,
    val target: Int = 0,
    val sets: Int = 1,
    /** How many times the intensity was raised. Each level pays a little more. */
    val level: Int = 0,
    val raisedOn: Long = 0,
    /** Days done at a lower intensity: they keep the streak but pay half. Subset of [done]. */
    val lite: Set<Long> = emptySet(),
    /** Vacation days: the habit isn't expected on them. */
    val paused: Set<Long> = emptySet(),
    // ---- reminders
    val remind: Boolean = true,
    /** Loud alarms in the evening if it's still not done (0–2). */
    val alarms: Int = 0,
    /** Reminders silenced for this epoch day only. */
    val mutedDay: Long = -1,
)

/** A planned break: streaks freeze, penalties and reminders pause. Days are inclusive. */
data class Vacation(val from: Long, val to: Long, val pauseClasses: Boolean = true) {
    fun covers(day: Long) = day in from..to
}

/** What happened on one day, for the weekly report. */
data class DayLog(
    val xp: Int = 0,
    val gold: Int = 0,
    val quests: Int = 0,
    val habits: Int = 0,
    val focus: Int = 0,
    val cleanHours: Int = 0,
)

/** A week's summary, shown when a new week starts. */
data class WeekReport(
    val weekStart: Long,
    val xp: Int,
    val gold: Int,
    val quests: Int,
    val focus: Int,
    val cleanHours: Int,
    val habitsDone: Int,
    val habitsDue: Int,
    val prevXp: Int,
    val prevQuests: Int,
    val bestDay: Long?,
    val bestDayXp: Int,
    /** Minutes spent in each social app this week and the week before (empty without usage access). */
    val appMinutes: Map<GuardedApp, Int> = emptyMap(),
    val prevAppMinutes: Map<GuardedApp, Int> = emptyMap(),
)

/** Time-wasting apps the System can lock. Each has its own pass and its own lock. */
enum class GuardedApp(val label: String, val argb: Long, val packages: Set<String>) {
    YOUTUBE("YouTube", 0xFFFF4D6A, setOf("com.google.android.youtube", "app.revanced.android.youtube", "com.vanced.android.youtube")),
    INSTAGRAM("Instagram", 0xFFFF8AD8, setOf("com.instagram.android", "com.instagram.lite")),
    REDDIT("Reddit", 0xFFFF8A3D, setOf("com.reddit.frontpage")),
    THREADS("Threads", 0xFFCFE8FF, setOf("com.instagram.barcelona")),
    X("X (Twitter)", 0xFF9AA7BD, setOf("com.twitter.android", "com.twitter.android.lite"));

    companion object {
        fun forPackage(pkg: String): GuardedApp? = entries.firstOrNull { pkg in it.packages }
    }
}

data class Player(
    val name: String,
    val level: Int = 1,
    /** XP earned inside the current level. */
    val xp: Int = 0,
    val gold: Int = 0,
    val statPoints: Int = 0,
    /** Points the player allocated manually on level-up. */
    val allocated: Map<Stat, Int> = Stat.entries.associateWith { 0 },
    /** XP earned per stat from clearing quests; every 50 adds +1 to that stat. */
    val statXp: Map<Stat, Int> = Stat.entries.associateWith { 0 },
    val streak: Int = 0,
    val bestStreak: Int = 0,
    val questsCleared: Int = 0,
    /** "preset:<n>" for a built-in sigil, or "custom" for the user's own image. */
    val avatar: String = "preset:0",
    /** Epoch day each rank was reached, for the rank gallery. */
    val rankDays: Map<Rank, Long> = emptyMap(),
) {
    val rank: Rank get() = Rank.forLevel(level)
    val xpToNext: Int get() = GameLogic.xpForLevel(level)

    fun statValue(stat: Stat): Int =
        GameLogic.BASE_STAT + (allocated[stat] ?: 0) + (statXp[stat] ?: 0) / GameLogic.STAT_XP_PER_POINT
}

data class GameState(
    val player: Player? = null,
    val quests: List<Quest> = emptyList(),
    val rewards: List<Reward> = emptyList(),
    /** Epoch day on which daily quests were last reset. */
    val lastResetDay: Long = 0,
    /** Whether today's all-dailies-cleared bonus has already been paid. */
    val dailyBonusClaimed: Boolean = false,
    val nextId: Long = 1,
    val habits: List<Habit> = emptyList(),
    /** Per-day activity, keyed by epoch day. */
    val log: Map<Long, DayLog> = emptyMap(),
    val vacation: Vacation? = null,
    /** Days the daily-quest penalty doesn't apply (vacation days and the recovery day after). */
    val restDays: Set<Long> = emptySet(),
    val army: Army = Army(),
    /** The gold owed to the devil, if any, and the day of the last loan. */
    val loan: Loan? = null,
    val lastLoanDay: Long = Devil.NEVER,
    /** A plant for every habit (see [SanctuaryLogic]). */
    val sanctuary: Sanctuary = Sanctuary(),
) {
    fun onVacation(day: Long) = vacation?.covers(day) == true
}

/** A habit missed on two scheduled days (or weeks) in a row. */
data class HabitSlip(val name: String, val argb: Long, val stat: Stat, val gold: Int, val points: Int)

/** How a dungeon is raided when entered with FOCUS. */
enum class RaidMode(val label: String) {
    POMODORO("Pomodoro"),
    TIMER("Timer"),
    STOPWATCH("Stopwatch"),
}

/** Cinematic notifications the System shows the player. */
sealed interface SystemMessage {
    data class QuestCleared(val title: String, val xp: Int, val gold: Int, val stat: Stat, val difficulty: Difficulty, /** Shown as a short banner. */ val quick: Boolean = false) : SystemMessage
    data class RaidEntry(val questId: Long, val title: String, val difficulty: Difficulty, val mode: RaidMode, val minutes: Int) : SystemMessage
    data class DailyQuote(val quote: Quote) : SystemMessage
    data class FocusComplete(val sessions: Int, val xp: Int, val gold: Int, val stat: Stat, val nextPhase: String) : SystemMessage
    data class TimerAlert(val title: String, val subtitle: String) : SystemMessage
    data class LevelUp(val level: Int, val points: Int) : SystemMessage
    data class RankUp(val rank: Rank) : SystemMessage
    data class DailyCleared(val xp: Int, val gold: Int, val streak: Int) : SystemMessage
    data class Penalty(val missedDays: Int, val xpLost: Int, val goldLost: Int) : SystemMessage
    data class RewardClaimed(
        val title: String, val cost: Int, val passMinutes: Int = 0, val passApp: GuardedApp = GuardedApp.YOUTUBE,
        val penaltyStat: Stat? = null, val penaltyPoints: Int = 0,
    ) : SystemMessage
    data class CleanHours(val hours: Int, val gold: Int) : SystemMessage
    data class WeeklyReport(val report: WeekReport) : SystemMessage
    data class HabitMilestone(val name: String, val streak: Int, val argb: Long, val unit: String) : SystemMessage
    /** Never miss twice: [warned] were missed once (no cost yet), [slips] were missed twice in a row. */
    data class HabitSlips(val warned: List<String>, val slips: List<HabitSlip>) : SystemMessage
    /** Habit intensity raised: the bar goes up, and so does the pay. */
    data class IntensityUp(val name: String, val argb: Long, val newTarget: String, val gold: Int, val xp: Int) : SystemMessage
    /** Temptation bundle: you did the habit, now enjoy the treat. */
    data class BundleUnlocked(val habit: String, val want: String, val argb: Long) : SystemMessage
    data class VacationStarted(val to: Long) : SystemMessage
    data class WelcomeBack(val days: Int) : SystemMessage

    // ---- the devil's loans
    /** A loan was signed. */
    data class LoanTaken(val amount: Int, val dueDay: Long) : SystemMessage
    /** Due today (0) or tomorrow (1). */
    data class LoanDue(val owed: Int, val days: Int) : SystemMessage
    /** Overdue: the devil takes a shadow ([hostage], if there was one to take) and half of all gold from now on. */
    data class LoanLate(val owed: Int, val hostage: ShadowSnap?) : SystemMessage
    /** Half of what was just earned went to an overdue debt. */
    data class DevilCut(val amount: Int, val owed: Int) : SystemMessage
    data class LoanRepaid(val paid: Int, val hostage: ShadowSnap?) : SystemMessage

    // ---- shadow army
    /** The hidden requirement is met: shadow extraction unlocked. */
    data object ArmyAwakened : SystemMessage
    /** A defeated dungeon / habit / boss can be extracted: plays the ARISE scene. */
    data class Extraction(val offerId: Long) : SystemMessage
    data class ShadowPromoted(val name: String, val form: ShadowForm, val from: ShadowGrade, val to: ShadowGrade, val seed: Int) : SystemMessage
    /** Shadows lost to neglect ([laidToRest] = their habit was deleted, so they rest at peace). */
    data class ShadowsFaded(val shadows: List<ShadowSnap>, val laidToRest: Boolean = false) : SystemMessage
    /** A Commander was given a name. */
    data class ShadowNamed(val shadow: ShadowSnap, val name: String) : SystemMessage
    /** Monsters raided the Sanctuary at night: the plants of habits missed twice in a row. */
    data class SanctuaryRaid(val results: List<RaidResult>) : SystemMessage
    /** The first raid on the Sanctuary, when a shadow first rises to defend ([awakened] = the army awoke with it). */
    data class FirstRaid(val habit: String, val species: Species, val stage: Stage, val defender: ShadowSnap, val awakened: Boolean) : SystemMessage
    /** A fallen shadow was brought back from the Fallen Wall, for [mana]. */
    data class ShadowRevived(val shadow: ShadowSnap, val mana: Int) : SystemMessage
    data class ShadowBattle(
        val bossName: String, val bossStat: Stat, val bossPower: Int, val armyPower: Int, val won: Boolean, val weekly: Boolean,
        val fighters: List<ShadowSnap>, val injured: List<String>, val fallen: List<String>, val reward: String,
        /** The fight itself, blow by blow, for the scene to replay (empty = the scene improvises one). */
        val bossMaxHp: Int = 0, val armyMaxHp: Int = 0, val beats: List<BattleBeat> = emptyList(), val weakness: ShadowForm? = null,
    ) : SystemMessage
    data class ArmyReview(
        val powerBefore: Int, val powerNow: Int, val size: Int, val extracted: Int, val promoted: Int, val fallen: Int,
        val won: Int, val lost: Int, val manaGained: Int, val top: ShadowSnap?,
    ) : SystemMessage
}
