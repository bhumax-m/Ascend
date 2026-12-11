package com.example.producitivityapp

import com.example.producitivityapp.data.Army
import com.example.producitivityapp.data.DevTools
import com.example.producitivityapp.data.GameLogic
import com.example.producitivityapp.data.GameState
import com.example.producitivityapp.data.Habit
import com.example.producitivityapp.data.Plant
import com.example.producitivityapp.data.Player
import com.example.producitivityapp.data.Sanctuary
import com.example.producitivityapp.data.SanctuaryLogic
import com.example.producitivityapp.data.Shadow
import com.example.producitivityapp.data.ShadowGrade
import com.example.producitivityapp.data.ShadowLogic
import com.example.producitivityapp.data.ShadowSource
import com.example.producitivityapp.data.Species
import com.example.producitivityapp.data.Stage
import com.example.producitivityapp.data.Stat
import com.example.producitivityapp.data.SystemMessage
import com.example.producitivityapp.ui.theme.AppTheme
import com.example.producitivityapp.ui.theme.ThemeState
import com.example.producitivityapp.ui.theme.Themes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SanctuaryTest {
    private val today = 20_000L
    private fun habit(id: Long, done: Int, stat: Stat = Stat.INT, missed: Int = 0) =
        Habit(id, "Habit $id", stat = stat, createdDay = today - done - missed - 5, done = (today - done - missed until today - missed).toSet())
    private fun sh(id: Long, stat: Stat, power: Int = 50, grade: ShadowGrade = ShadowGrade.SOLDIER, injured: Boolean = false) =
        Shadow(id, "Shadow $id", stat, ShadowSource.DUNGEON, "t", today - 3, power = power, grade = grade, injured = injured)
    private fun state(habits: List<Habit>, army: Army = Army(), sanctuary: Sanctuary = Sanctuary(firstRaid = true)) =
        GameState(player = Player("T", level = 8), lastResetDay = today, habits = habits, army = army, sanctuary = sanctuary)

    @Test fun plantsGrowWithCheckInsAndRaidsSetThemBack() {
        val h = habit(1, 8)
        assertEquals(Stage.BUD, SanctuaryLogic.stage(SanctuaryLogic.care(h, null)))
        assertEquals(Stage.SPROUT, SanctuaryLogic.stage(SanctuaryLogic.care(h, Plant(1, losses = 1))))
        assertEquals(Stage.SEED, SanctuaryLogic.stage(0))
        assertEquals(Stage.GROWN, SanctuaryLogic.stage(21))
        assertEquals(Species.MOON_LILY, SanctuaryLogic.species(h, null))
        assertEquals(Species.EMBER_OAK, SanctuaryLogic.species(h, Plant(1, species = Species.EMBER_OAK)))
        assertEquals(1f / 7, SanctuaryLogic.progress(8), .001f)
    }

    @Test fun aMissedDayMakesItDroop() {
        assertTrue(SanctuaryLogic.drooping(habit(1, 5, missed = 1), today))
        assertFalse(SanctuaryLogic.drooping(habit(1, 5), today))
    }

    @Test fun guardiansStandGuardFirstAndChoicesAreKept() {
        val army = Army(unlocked = true, mana = 500, maxMana = 500, shadows = listOf(sh(10, Stat.STR, 300), sh(11, Stat.VIT, 40), sh(12, Stat.INT, 90, injured = true)))
        val s = state(listOf(habit(1, 3), habit(2, 3), habit(3, 3)), army)
        val g = SanctuaryLogic.guards(s)
        assertEquals(11L, g[1L]?.id) // the Guardian, though weaker
        assertEquals(10L, g[2L]?.id)
        assertNull(g[3L]) // the injured Mage can't stand guard
        val chosen = SanctuaryLogic.setGuard(SanctuaryLogic.setGuard(s, 3, 10), 1, -1)
        val g2 = SanctuaryLogic.guards(chosen)
        assertEquals(10L, g2[3L]?.id)
        assertNull(g2[1L])
        assertEquals(11L, g2[2L]?.id)
        assertTrue(SanctuaryLogic.guards(state(s.habits)).values.all { it == null }) // no army, no guards
    }

    @Test fun raidsAreDefendedOrCostGround() {
        val army = Army(unlocked = true, mana = 500, maxMana = 500, shadows = listOf(sh(10, Stat.VIT, 60)))
        val s = SanctuaryLogic.setGuard(state(listOf(habit(1, 8), habit(2, 7)), army), 2, -1)
        val (after, msg) = SanctuaryLogic.raids(s, setOf(1L, 2L))
        val r = msg!!.results.associateBy { it.habit }
        assertTrue(r.getValue("Habit 1").guard != null)
        assertEquals(60 + SanctuaryLogic.GUARD_POWER, after.army.shadows.single().power)
        assertEquals(1, after.sanctuary.plants.getValue(1).defended)
        assertNull(r.getValue("Habit 2").guard)
        assertTrue(r.getValue("Habit 2").dropped) // 7 → 4: bud back to sprout
        assertEquals(Stage.SPROUT, r.getValue("Habit 2").stage)
        assertEquals(1, after.sanctuary.plants.getValue(2).losses)
        assertNull(SanctuaryLogic.raids(s, emptySet()).second)
    }

    @Test fun missingTwiceBringsARaidAtTheEndOfTheDay() {
        val s = state(listOf(habit(1, 9, missed = 2)))
        val r = GameLogic.rollover(s.copy(lastResetDay = today - 1), today)
        val raid = r.messages.filterIsInstance<SystemMessage.SanctuaryRaid>().single()
        assertEquals("Habit 1", raid.results.single().habit)
        assertEquals(1, r.state.sanctuary.plants.getValue(1).losses)
    }

    @Test fun theFirstSproutBringsTheFirstRaidAndTheArmy() {
        val s = state(listOf(habit(1, 2)), sanctuary = Sanctuary())
        assertTrue(SanctuaryLogic.firstRaid(s, today).second.isEmpty()) // not sprouted yet
        val sprouted = s.copy(habits = listOf(habit(1, 3)))
        val (after, msgs) = SanctuaryLogic.firstRaid(sprouted, today)
        assertTrue(after.army.unlocked)
        assertEquals(ShadowLogic.STARTER_NAME, after.army.shadows.single().name)
        val first = msgs.first() as SystemMessage.FirstRaid
        assertTrue(first.awakened)
        assertEquals(ShadowLogic.STARTER_NAME, first.defender.name)
        assertTrue(msgs.any { it is SystemMessage.ArmyAwakened })
        assertTrue(after.sanctuary.firstRaid)
        assertTrue(SanctuaryLogic.firstRaid(after, today).second.isEmpty()) // only once
        // An army that's already awake meets the first raid too, without awakening again.
        val awake = sprouted.copy(army = Army(unlocked = true, mana = 300, maxMana = 300, starterGiven = true, shadows = listOf(sh(5, Stat.STR))))
        val m2 = SanctuaryLogic.firstRaid(awake, today).second
        assertFalse((m2.single() as SystemMessage.FirstRaid).awakened)
    }

    @Test fun themesAreEarnedByShadows() {
        ThemeState.unlockAll = false
        val army = Army(unlocked = true, shadows = listOf(sh(1, Stat.VIT, 400, ShadowGrade.KNIGHT), sh(2, Stat.INT, 50), sh(3, Stat.VIT, 900, ShadowGrade.COMMANDER)))
        assertTrue(Themes.unlocked(AppTheme.SYSTEM, army))
        assertTrue(Themes.unlocked(AppTheme.GUARDIAN, army))
        assertFalse(Themes.unlocked(AppTheme.MAGE, army)) // only a Soldier
        assertFalse(Themes.unlocked(AppTheme.MONARCH, army))
        assertEquals(3L, Themes.commander(AppTheme.GUARDIAN, army)?.id)
        assertEquals(AppTheme.SYSTEM, Themes.effective(AppTheme.MAGE, army))
        assertEquals(AppTheme.GUARDIAN, Themes.effective(AppTheme.GUARDIAN, army))
        ThemeState.unlockAll = true
        assertTrue(Themes.unlocked(AppTheme.MONARCH, army))
        ThemeState.unlockAll = false
    }

    @Test fun developerToolsSetExactValues() {
        val s = state(listOf(habit(1, 2)))
        assertEquals(Stage.BLOOM, SanctuaryLogic.stage(SanctuaryLogic.care(DevTools.setCare(s, 1, 14).habits.single(), null)))
        assertTrue(SanctuaryLogic.drooping(DevTools.missDays(DevTools.setCare(s, 1, 10), 1, 1).habits.single(), today))
        val p = DevTools.setStat(s, Stat.STR, 25).player!!
        assertEquals(25, p.statValue(Stat.STR))
        assertEquals(40, DevTools.setLevel(s, 40).player!!.level)
        val passed = DevTools.passDays(s, 3, 1)
        assertEquals(today, passed.state.lastResetDay)
        assertEquals(30, DevTools.seedLog(s, 30).log.size)
    }
}
