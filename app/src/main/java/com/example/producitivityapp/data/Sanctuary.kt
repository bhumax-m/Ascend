package com.example.producitivityapp.data

/**
 * The Sanctuary: every habit grows a plant. Checking in is how you water it (no extra tap), it
 * grows through five stages as the check-ins add up, droops after a missed day, and when a habit
 * is missed twice in a row monsters raid it at night. A shadow standing guard drives them off;
 * an unguarded plant loses ground (nothing ever dies). The first raid is when the army first rises.
 */
enum class Species(val label: String, val stat: Stat, val argb: Long, val blurb: String) {
    EMBER_OAK("Ember Oak", Stat.STR, 0xFFFF7A45, "A sapling with coals for sap. Strength habits."),
    HEARTBLOOM("Heartbloom", Stat.VIT, 0xFF5BEA6E, "Soft leaves, a flower like a heartbeat. Health habits."),
    WINDREED("Windreed", Stat.AGI, 0xFF3FE0D0, "Thin blades that sing in the wind. Movement habits."),
    MOON_LILY("Moon Lily", Stat.INT, 0xFF7FB2FF, "Opens only under the moon. Study habits."),
    STAR_FERN("Star Fern", Stat.SEN, 0xFFB98CFF, "Fronds that hold starlight. Mind habits.");

    companion object { fun of(stat: Stat) = entries.first { it.stat == stat } }
}

enum class Stage(val label: String, val at: Int) {
    SEED("Seed", 0), SPROUT("Sprout", 3), BUD("Bud", 7), BLOOM("Bloom", 14), GROWN("Grown", 21);
}

/** Per habit: a chosen species (default: by the habit's stat), ground lost to raids, the chosen guard. */
data class Plant(
    val habitId: Long,
    val species: Species? = null,
    /** Raids it lost: each takes [SanctuaryLogic.RAID_LOSS] check-ins of growth. */
    val losses: Int = 0,
    /** 0 = a guard is chosen for it automatically, -1 = left unguarded, else that shadow. */
    val guardId: Long = 0,
    val defended: Int = 0,
)

data class Sanctuary(val plants: Map<Long, Plant> = emptyMap(), val firstRaid: Boolean = false)

/** One plant's night in a raid. */
data class RaidResult(val habit: String, val species: Species, val stage: Stage, val guard: ShadowSnap?, val dropped: Boolean)

object SanctuaryLogic {
    const val RAID_LOSS = 3
    const val GUARD_POWER = 3

    fun plant(s: GameState, h: Habit) = s.sanctuary.plants[h.id] ?: Plant(h.id)
    fun species(h: Habit, p: Plant?) = p?.species ?: Species.of(h.stat)

    /** Check-ins that count as growth. */
    fun care(h: Habit, p: Plant?) = (h.done.size - (p?.losses ?: 0) * RAID_LOSS).coerceAtLeast(0)
    fun stage(care: Int) = Stage.entries.last { care >= it.at }
    fun next(care: Int) = Stage.entries.firstOrNull { it.at > care }
    /** 0..1 of the way from this stage to the next. */
    fun progress(care: Int): Float {
        val s = stage(care); val n = next(care) ?: return 1f
        return (care - s.at) / (n.at - s.at).toFloat()
    }

    /** Thirsty: it was due yesterday and not done, and isn't done yet today. */
    fun drooping(h: Habit, today: Long) = today !in h.done && HabitLogic.isScheduled(h, today - 1) && (today - 1) !in h.done && today - 1 >= h.createdDay

    /** Who guards each plant: the chosen shadow if it's summoned and well, else the next free one (Guardians first). */
    fun guards(s: GameState): Map<Long, Shadow?> {
        if (!s.army.unlocked) return s.habits.associate { it.id to null }
        val ready = ShadowLogic.active(s.army).filter { !it.injured }
        val chosen = s.habits.mapNotNull { h -> plant(s, h).guardId.takeIf { it > 0 }?.let { id -> ready.find { it.id == id }?.let { h.id to it } } }.toMap()
        val pool = (ready - chosen.values.toSet()).sortedWith(compareByDescending<Shadow> { it.form == ShadowForm.GUARDIAN }.thenByDescending { it.might }).toMutableList()
        return s.habits.associate { h ->
            val g = plant(s, h).guardId
            h.id to when {
                g == -1L -> null
                h.id in chosen -> chosen[h.id]
                else -> pool.removeFirstOrNull()
            }
        }
    }

    fun setGuard(s: GameState, habitId: Long, guardId: Long) = edit(s, habitId) { it.copy(guardId = guardId) }
    fun setSpecies(s: GameState, habitId: Long, species: Species?) = edit(s, habitId) { it.copy(species = species) }

    private fun edit(s: GameState, habitId: Long, f: (Plant) -> Plant) =
        s.copy(sanctuary = s.sanctuary.copy(plants = s.sanctuary.plants + (habitId to f(s.sanctuary.plants[habitId] ?: Plant(habitId)))))

    /**
     * Night raids on the habits missed twice in a row ([slipped]). A guarded plant is defended (its
     * guard grows a little stronger); an unguarded one loses ground.
     */
    fun raids(s: GameState, slipped: Set<Long>): Pair<GameState, SystemMessage.SanctuaryRaid?> {
        if (slipped.isEmpty()) return s to null
        val guards = guards(s)
        var state = s
        val out = ArrayList<RaidResult>()
        val strengthened = HashSet<Long>()
        for (h in s.habits.filter { it.id in slipped }) {
            val p = plant(state, h)
            val g = guards[h.id]
            val before = stage(care(h, p))
            if (g != null) {
                strengthened += g.id
                state = edit(state, h.id) { it.copy(defended = it.defended + 1) }
                out += RaidResult(h.name, species(h, p), before, g.snap, dropped = false)
            } else {
                state = edit(state, h.id) { it.copy(losses = it.losses + 1) }
                val after = stage(care(h, plant(state, h)))
                out += RaidResult(h.name, species(h, p), after, null, dropped = after < before)
            }
        }
        if (strengthened.isNotEmpty()) state = state.copy(army = state.army.copy(shadows = state.army.shadows.map {
            if (it.id in strengthened) it.copy(power = it.power + GUARD_POWER, kills = it.kills + 1) else it
        }))
        return state to SystemMessage.SanctuaryRaid(out)
    }

    /**
     * The first raid, once: as soon as a plant has sprouted, monsters come for it. If the army
     * hasn't awakened yet, it awakens now, its first soldier rising to defend the sprout.
     */
    fun firstRaid(s: GameState, today: Long): Pair<GameState, List<SystemMessage>> {
        val p = s.player ?: return s to emptyList()
        if (s.sanctuary.firstRaid) return s to emptyList()
        val h = s.habits.firstOrNull { care(it, plant(s, it)) >= Stage.SPROUT.at } ?: return s to emptyList()
        val awakened = !s.army.unlocked
        var state = if (awakened) s.copy(army = ShadowLogic.awaken(s.army, p, today)) else s
        state = state.copy(sanctuary = state.sanctuary.copy(firstRaid = true))
        val defender = guards(state)[h.id] ?: ShadowLogic.strongest(state.army)
            ?: return state to emptyList()
        state = state.copy(army = state.army.copy(shadows = state.army.shadows.map { if (it.id == defender.id) it.copy(power = it.power + GUARD_POWER, kills = it.kills + 1) else it }))
        val pl = plant(state, h)
        val msgs = listOf<SystemMessage>(SystemMessage.FirstRaid(h.name, species(h, pl), stage(care(h, pl)), defender.snap, awakened)) +
            if (awakened) listOf(SystemMessage.ArmyAwakened) else emptyList()
        return state to msgs
    }
}
