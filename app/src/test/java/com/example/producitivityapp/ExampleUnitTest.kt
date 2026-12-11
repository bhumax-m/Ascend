package com.example.producitivityapp

import com.example.producitivityapp.data.Difficulty
import com.example.producitivityapp.data.GameLogic
import com.example.producitivityapp.data.Player
import com.example.producitivityapp.data.Quotes
import com.example.producitivityapp.data.Suggestions
import com.example.producitivityapp.data.Stat
import com.example.producitivityapp.data.SystemMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GameLogicTest {
    private val day = 20_000L

    @Test
    fun xpRollsOverIntoMultipleLevels() {
        val (p, msgs) = GameLogic.grantXp(Player("a"), 100 + 140 + 5)
        assertEquals(3, p.level)
        assertEquals(5, p.xp)
        assertEquals(6, p.statPoints)
        assertTrue(msgs.first() is SystemMessage.LevelUp)
    }

    @Test
    fun clearingAllDailiesPaysBonusOnceAndBumpsStreak() {
        var s = GameLogic.awaken("a", day)
        s.quests.filter { it.daily }.forEach { s = GameLogic.completeQuest(s, it.id).state }
        assertEquals(1, s.player!!.streak)
        assertTrue(s.dailyBonusClaimed)
        val again = GameLogic.completeQuest(s, s.quests.first().id)
        assertTrue(again.messages.isEmpty())
    }

    @Test
    fun missedDailiesPenaliseAndResetStreak() {
        var s = GameLogic.awaken("a", day)
        s = s.copy(player = s.player!!.copy(xp = 80, gold = 100, streak = 4))
        val r = GameLogic.rollover(s, day + 1)
        val penalty = r.messages.single() as SystemMessage.Penalty
        assertEquals(1, penalty.missedDays)
        assertEquals(25, penalty.xpLost)
        assertEquals(0, r.state.player!!.streak)
        assertTrue(r.state.quests.none { it.done })
    }

    @Test
    fun completedDayRollsOverCleanlyAndDropsClearedOneOffs() {
        var s = GameLogic.awaken("a", day)
        s = GameLogic.addQuest(s, "Ship it", Stat.INT, Difficulty.B, daily = false)
        s.quests.forEach { s = GameLogic.completeQuest(s, it.id).state }
        val r = GameLogic.rollover(s, day + 1)
        assertTrue(r.messages.isEmpty())
        assertEquals(1, r.state.player!!.streak)
        assertTrue(r.state.quests.all { it.daily && !it.done })
    }

    @Test
    fun focusSessionsGrantExpGoldAndTrainStat() {
        val s = GameLogic.awaken("a", day)
        val r = GameLogic.focusReward(s, 2, Stat.AGI, "Short Break")
        val p = r.state.player!!
        assertEquals(2 * GameLogic.FOCUS_GOLD, p.gold)
        assertEquals(2 * GameLogic.FOCUS_XP, p.xp)
        assertEquals(2 * GameLogic.FOCUS_XP, p.statXp[Stat.AGI])
        assertTrue(r.messages.first() is SystemMessage.FocusComplete)
    }

    @Test
    fun clearingADungeonReportsItsRank() {
        var s = GameLogic.awaken("a", day)
        s = GameLogic.addQuest(s, "Boss", Stat.STR, Difficulty.S, daily = false)
        val r = GameLogic.completeQuest(s, s.quests.last().id)
        val cleared = r.messages.first() as SystemMessage.QuestCleared
        assertEquals(Difficulty.S, cleared.difficulty)
        // S-rank pays 200 EXP: enough for level 2 (100) and most of level 3.
        assertTrue(r.messages.any { it is SystemMessage.LevelUp })
    }

    @Test
    fun suggestionsAreStableForADayAndVaried() {
        val a = Suggestions.pick(day, 0, 3, emptySet())
        val b = Suggestions.pick(day, 0, 3, emptySet())
        assertEquals(a, b)
        assertEquals(3, a.size)
        assertEquals(3, a.map { it.category }.distinct().size)
        assertTrue(Suggestions.pick(day, 1, 3, emptySet()) != a || Suggestions.pick(day, 2, 3, emptySet()) != a)
    }

    @Test
    fun acceptedSuggestionsDropOut() {
        val first = Suggestions.pick(day, 0, 3, emptySet())
        val next = Suggestions.pick(day, 0, 3, setOf(first[0].title))
        assertTrue(next.none { it.title == first[0].title })
    }

    @Test
    fun avatarAndRenameUpdatePlayer() {
        var s = GameLogic.awaken("a", day)
        s = GameLogic.setAvatar(s, "preset:4")
        s = GameLogic.rename(s, "  Shadow  ")
        assertEquals("preset:4", s.player!!.avatar)
        assertEquals("Shadow", s.player!!.name)
        assertEquals("Shadow", GameLogic.rename(s, "   ").player!!.name)
    }

    @Test
    fun quotesAreNonEmptyAndAttributed() {
        assertTrue(Quotes.all.size >= 30)
        assertTrue(Quotes.all.all { it.text.isNotBlank() && it.author.isNotBlank() })
    }

    @Test
    fun questExpTrainsItsStat() {
        var s = GameLogic.awaken("a", day)
        repeat(3) { s = GameLogic.addQuest(s, "q$it", Stat.STR, Difficulty.D, daily = false) }
        s.quests.filter { !it.daily }.forEach { s = GameLogic.completeQuest(s, it.id).state }
        assertEquals(11, s.player!!.statValue(Stat.STR)) // 60 STR exp -> +1
    }
}
