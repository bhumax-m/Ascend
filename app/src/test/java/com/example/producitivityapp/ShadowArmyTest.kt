package com.example.producitivityapp

import com.example.producitivityapp.data.Army
import com.example.producitivityapp.data.Difficulty
import com.example.producitivityapp.data.ExtractResult
import com.example.producitivityapp.data.GameLogic
import com.example.producitivityapp.data.GameState
import com.example.producitivityapp.data.Habit
import com.example.producitivityapp.data.Player
import com.example.producitivityapp.data.Quest
import com.example.producitivityapp.data.Shadow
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
import kotlin.random.Random

class ShadowArmyTest {
    private val day = 20_000L

    /** Always rolls 0 (every chance succeeds). */
    private val lucky = object : Random() { override fun nextBits(bitCount: Int) = 0 }
    /** Always rolls just under 1 (every chance fails). */
    private val cursed = object : Random() {
        override fun nextBits(bitCount: Int) = 0
        override fun nextFloat() = .99f
    }

    private fun shadow(id: Long, stat: Stat = Stat.STR, power: Int = 0, grade: ShadowGrade = ShadowGrade.SOLDIER, habit: Long = 0, loyalty: Int = 80) =
        Shadow(id, "Shadow $id", stat, ShadowSource.DUNGEON, "test", day, power = power, grade = grade, habitId = habit, loyalty = loyalty)

    private fun unlocked(vararg s: Shadow, mana: Int = 100, max: Int = 200) =
        Army(unlocked = true, hardClears = 10, shadows = s.toList(), mana = mana, maxMana = max, manaLevel = 10, nextId = 100)

    private fun state(army: Army, level: Int = 10) = GameState(player = Player("T", level = level), lastResetDay = day, nextId = 50, army = army)

    @Test fun armyAwakensOnTheTenthHardDungeonAndOffersItsShadow() {
        val q = Quest(1, "Deadlift day", Stat.STR, Difficulty.B, daily = false)
        val s = state(Army(hardClears = 9), level = 10).copy(quests = listOf(q))
        val r = GameLogic.completeQuest(s, 1)
        assertTrue(r.state.army.unlocked)
        assertTrue(r.messages.any { it is SystemMessage.ArmyAwakened })
        assertEquals(1, r.state.army.offers.size)
        assertTrue(r.messages.last() is SystemMessage.Extraction)
        assertEquals(ShadowLogic.START_MANA, r.state.army.maxMana)
    }

    @Test fun lockedArmyOnlyCountsHardClears() {
        val q = Quest(1, "Easy walk", Stat.AGI, Difficulty.D, daily = false)
        val hard = Quest(2, "Exam prep", Stat.INT, Difficulty.A, daily = false)
        val s = state(Army(), level = 3).copy(quests = listOf(q, hard))
        val a = GameLogic.completeQuest(GameLogic.completeQuest(s, 1).state, 2).state.army
        assertFalse(a.unlocked)
        assertEquals(1, a.hardClears)
        assertTrue(a.offers.isEmpty())
        // Taking the hard one back removes its credit too.
        val back = GameLogic.uncompleteQuest(GameLogic.completeQuest(s, 2).state, 2).state.army
        assertEquals(0, back.hardClears)
    }

    @Test fun extractionChanceRisesWithEachFailureAndFocus() {
        val o = com.example.producitivityapp.data.ExtractionOffer(1, "S", Stat.STR, ShadowSource.DUNGEON, "", 3, 20, false, day)
        assertEquals(60, ShadowLogic.chance(o, 0))
        assertEquals(75, ShadowLogic.chance(o.copy(focused = true), 0))
        assertEquals(72, ShadowLogic.chance(o.copy(attempts = 1), 0))
        assertEquals(95, ShadowLogic.chance(o.copy(attempts = 2, focused = true), 30))
    }

    @Test fun threeFailuresLoseTheShadowAndSuccessJoinsTheArmy() {
        val o = com.example.producitivityapp.data.ExtractionOffer(7, "Shadow of Run", Stat.AGI, ShadowSource.DUNGEON, "run", 4, 45, false, day)
        val p = Player("T", level = 10)
        var a = unlocked().copy(offers = listOf(o))
        repeat(2) {
            val (na, r, _) = ShadowLogic.attempt(a, p, 7, .99f, day)
            assertTrue(r is ExtractResult.Failed)
            a = na
        }
        val (lost, r3, _) = ShadowLogic.attempt(a, p, 7, .99f, day)
        assertEquals(ExtractResult.Lost, r3)
        assertTrue(lost.offers.isEmpty())

        val (won, r, _) = ShadowLogic.attempt(unlocked().copy(offers = listOf(o)), p, 7, 0f, day)
        assertTrue(r is ExtractResult.Success)
        assertEquals(ShadowForm.ASSASSIN, won.shadows.single().form)
        assertEquals(45, won.shadows.single().power)
        assertEquals(1, won.week.extracted)
    }

    @Test fun aFullArmyCannotExtract() {
        val o = com.example.producitivityapp.data.ExtractionOffer(7, "S", Stat.AGI, ShadowSource.DUNGEON, "", 3, 20, false, day)
        val a = unlocked(shadow(1), shadow(2), max = 20).copy(offers = listOf(o))
        assertEquals(ExtractResult.NoRoom, ShadowLogic.attempt(a, Player("T", level = 10), 7, 0f, day).second)
    }

    @Test fun manaDecidesWhoIsSummoned() {
        val a = unlocked(shadow(1, power = 10), shadow(2, power = 50), shadow(3, power = 30), mana = 20)
        assertEquals(listOf(2L, 3L), ShadowLogic.active(a).map { it.id })
        assertEquals(0.02f, ShadowLogic.xpBonus(a, Stat.STR), 1e-4f)
        // Injured shadows rest.
        val hurt = a.copy(shadows = a.shadows.map { if (it.id == 2L) it.copy(injured = true) else it })
        assertEquals(listOf(3L, 1L), ShadowLogic.active(hurt).map { it.id })
    }

    @Test fun neglectedShadowsFadeToTheFallenWallAndCanBeRevivedAsSoldiers() {
        val weak = shadow(1, loyalty = 3)
        val s = state(unlocked(weak, shadow(2), mana = 100))
        val (army, msgs) = ShadowLogic.rollover(s, day + 1, missedDays = 0, slippedHabits = emptySet(), rnd = lucky)
        assertEquals(listOf(2L), army.shadows.map { it.id }) // idle day: −4 loyalty
        assertEquals(1, army.fallen.size)
        assertTrue(msgs.any { it is SystemMessage.ShadowsFaded })
        val revived = ShadowLogic.revive(army.copy(mana = 60), 0, emptyList())
        assertEquals(2, revived.shadows.size)
        assertEquals(ShadowGrade.SOLDIER, revived.shadows.last().grade)
        assertEquals(0, revived.shadows.last().power)
        assertEquals(20, revived.mana)
    }

    @Test fun upkeepDrainsManaAndDormantShadowsLoseLoyalty() {
        val army = unlocked(shadow(1, power = 50), shadow(2, power = 10), mana = 13)
        val s = state(army).copy(log = mapOf(day to com.example.producitivityapp.data.DayLog(xp = 50)))
        val (a, _) = ShadowLogic.rollover(s, day + 1, 0, emptySet(), lucky)
        assertEquals(10, a.mana) // 20 held -> 3 upkeep; 10 left summons only the stronger one
        val dormant = a.shadows.first { it.id == 2L }
        assertEquals(77, dormant.loyalty)
        assertEquals(80, a.shadows.first { it.id == 1L }.loyalty)
    }

    @Test fun habitStreakOffersABoundShadowAndDeletionLaysItToRest() {
        val h = Habit(5, "Read", stat = Stat.INT, createdDay = day - 30, done = (day - 20 until day).toSet())
        val s = state(unlocked()).copy(habits = listOf(h))
        val r = GameLogic.toggleHabit(s, 5, day)
        val offer = r.state.army.offers.single()
        assertEquals(5L, offer.habitId)
        assertEquals(ShadowSource.HABIT, offer.source)
        val (a, res, _) = ShadowLogic.attempt(r.state.army, r.state.player!!, offer.id, 0f, day)
        assertTrue(res is ExtractResult.Success)
        val gone = GameLogic.deleteHabit(r.state.copy(army = a), 5).army
        assertTrue(gone.shadows.isEmpty())
        assertFalse(gone.fallen.single().revivable)
        assertEquals("Laid to rest with its habit", gone.fallen.single().reason)
    }

    @Test fun promotionKeepsOneCommanderPerForm() {
        val a = unlocked(shadow(1, power = 790), shadow(2, power = 900))
        val (fed, msgs) = ShadowLogic.feed(a, 20, 0) { true }
        assertEquals(ShadowGrade.COMMANDER, fed.shadows.first { it.id == 2L }.grade)
        assertEquals(ShadowGrade.KNIGHT, fed.shadows.first { it.id == 1L }.grade)
        assertEquals(2, msgs.count { it is SystemMessage.ShadowPromoted })
    }

    @Test fun aPenaltyMakesTheArmyFightAndWinningInjures() {
        val army = unlocked(shadow(1, power = 400), shadow(2, power = 400), mana = 100)
        // A strong army beats a penalty boss however the dice fall.
        val (won, m) = ShadowLogic.battle(army, Player("T", level = 10), 1, false, kotlin.random.Random(1), day)
        assertTrue(m!!.won)
        assertTrue(won.shadows.any { it.injured })
        assertTrue(won.fallen.isEmpty())
        // Three raw soldiers against a much stronger weekly boss lose; it's a rout, so two fall.
        val weak = unlocked(shadow(1), shadow(2), shadow(3), mana = 100)
        val (lost, m2) = ShadowLogic.battle(weak, Player("T", level = 40), 1, true, kotlin.random.Random(1), day)
        assertFalse(m2!!.won)
        assertEquals(2, lost.fallen.size)
        assertEquals(1, lost.shadows.size)
        // Healing an injured shadow costs mana.
        val hurt = won.shadows.first { it.injured }
        val healed = ShadowLogic.heal(won, hurt.id)
        assertFalse(healed.shadows.first { it.id == hurt.id }.injured)
        assertEquals(won.mana - hurt.grade.cost, healed.mana)
    }

    @Test fun takingARewardBackCanLeaveGoldNegative() {
        val q = Quest(1, "Run", Stat.AGI, Difficulty.C, daily = false)
        val s = GameState(player = Player("T", gold = 0), quests = listOf(q), lastResetDay = day)
        val cleared = GameLogic.completeQuest(s, 1).state
        val spent = cleared.copy(player = cleared.player!!.copy(gold = 2))
        assertEquals(2 - Difficulty.C.gold, GameLogic.uncompleteQuest(spent, 1).state.player!!.gold)
    }

    @Test fun shadowBonusesArePaidAndRevertedExactly() {
        val army = unlocked(*Array(10) { shadow(it + 1L, Stat.STR, grade = ShadowGrade.ELITE, power = 120) }, mana = 200)
        val q = Quest(1, "Gym", Stat.STR, Difficulty.C, daily = false)
        val s = state(army).copy(quests = listOf(q))
        val r = GameLogic.completeQuest(s, 1)
        val paid = r.state.quests.first().paidXp
        assertEquals(Math.round(Difficulty.C.xp * 1.2f), paid)
        val back = GameLogic.uncompleteQuest(r.state, 1).state
        assertEquals(s.player!!.xp, back.player!!.xp)
        assertEquals(s.player!!.level, back.player!!.level)
    }
}
