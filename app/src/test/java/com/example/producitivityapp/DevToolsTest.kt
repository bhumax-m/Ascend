package com.example.producitivityapp

import com.example.producitivityapp.data.DevTools
import com.example.producitivityapp.data.Difficulty
import com.example.producitivityapp.data.GameLogic
import com.example.producitivityapp.data.GameState
import com.example.producitivityapp.data.Habit
import com.example.producitivityapp.data.Player
import com.example.producitivityapp.data.Quest
import com.example.producitivityapp.data.ShadowForm
import com.example.producitivityapp.data.ShadowGrade
import com.example.producitivityapp.data.ShadowLogic
import com.example.producitivityapp.data.ShadowSource
import com.example.producitivityapp.data.Stat
import com.example.producitivityapp.data.SystemMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DevToolsTest {
    private val day = 20_000L
    private fun base() = GameState(player = Player("T", level = 12), lastResetDay = day, nextId = 10)

    @Test fun addLevelsLevelsUpWithMessages() {
        val r = DevTools.addLevels(base(), 3)
        assertEquals(15, r.state.player!!.level)
        assertTrue(r.messages.any { it is SystemMessage.LevelUp })
    }

    @Test fun addedShadowsAlwaysFitAndAreSummoned() {
        var s = DevTools.setUnlocked(base(), true)
        repeat(6) { s = DevTools.addShadow(s, ShadowForm.MAGE, ShadowGrade.COMMANDER) }
        assertEquals(6, s.army.shadows.size)
        assertTrue(ShadowLogic.held(s.army) <= s.army.maxMana)
        assertEquals(800, s.army.shadows.first().power)
    }

    @Test fun spawnedOffersCanBeExtracted() {
        val (s, id) = DevTools.spawnOffer(DevTools.setUnlocked(base(), true), ShadowSource.BOSS, Stat.VIT)
        val (a, r, _) = ShadowLogic.attempt(s.army, s.player!!, id, 0f, day)
        assertTrue(r is com.example.producitivityapp.data.ExtractResult.Success)
        assertEquals(ShadowForm.GUARDIAN, a.shadows.single().form)
    }

    @Test fun endingTheDayJudgesTodaysDailies() {
        val s = base().copy(quests = listOf(Quest(1, "Push-ups", Stat.STR, Difficulty.D, daily = true)), player = Player("T", level = 12, gold = 100, streak = 4))
        val r = DevTools.endDay(s, 1)
        assertTrue(r.messages.any { it is SystemMessage.Penalty })
        assertEquals(day, r.state.lastResetDay)
        assertEquals(0, r.state.player!!.streak)
        // A day with every daily done is a clean pass.
        val done = GameLogic.completeQuest(s, 1).state
        val clean = DevTools.endDay(done, 1)
        assertFalse(clean.messages.any { it is SystemMessage.Penalty })
        assertFalse(clean.state.quests.single().done)
    }

    @Test fun habitHistoryLeadsToAShadowOnDay21() {
        val s = DevTools.setUnlocked(base().copy(habits = listOf(Habit(3, "Read", createdDay = day))), true)
        val primed = DevTools.habitHistory(s, 3, 20)
        val r = GameLogic.toggleHabit(primed, 3, day)
        assertTrue(r.messages.any { it is SystemMessage.Extraction })
    }

    @Test fun forcedBattlesGoTheWayYouChose() {
        var s = DevTools.setUnlocked(base(), true)
        repeat(3) { s = DevTools.addShadow(s, ShadowForm.KNIGHT, ShadowGrade.SOLDIER) }
        val win = DevTools.battle(s, weekly = false, win = true).messages.single() as SystemMessage.ShadowBattle
        val lose = DevTools.battle(s, weekly = true, win = false).messages.single() as SystemMessage.ShadowBattle
        assertTrue(win.won)
        assertFalse(lose.won)
    }

    @Test fun promoteAllRaisesEveryone() {
        var s = DevTools.setUnlocked(base(), true)
        s = DevTools.addShadow(s, ShadowForm.SCOUT, ShadowGrade.SOLDIER)
        s = DevTools.addShadow(s, ShadowForm.ASSASSIN, ShadowGrade.ELITE)
        val r = DevTools.promoteAll(s)
        assertEquals(listOf(ShadowGrade.ELITE, ShadowGrade.KNIGHT), r.state.army.shadows.map { it.grade })
        assertEquals(2, r.messages.size)
    }
}
