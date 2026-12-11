package com.example.producitivityapp

import androidx.test.core.app.ApplicationProvider
import com.example.producitivityapp.data.Army
import com.example.producitivityapp.data.Devil
import com.example.producitivityapp.data.Difficulty
import com.example.producitivityapp.data.ExtractResult
import com.example.producitivityapp.data.ExtractionOffer
import com.example.producitivityapp.data.GameLogic
import com.example.producitivityapp.data.GameState
import com.example.producitivityapp.data.Player
import com.example.producitivityapp.data.Quest
import com.example.producitivityapp.data.Rank
import com.example.producitivityapp.data.Reward
import com.example.producitivityapp.data.Shadow
import com.example.producitivityapp.data.ShadowGrade
import com.example.producitivityapp.data.ShadowLogic
import com.example.producitivityapp.data.ShadowSource
import com.example.producitivityapp.data.Stat
import com.example.producitivityapp.data.Storage
import com.example.producitivityapp.data.SystemMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The devil's loans, and the rules of a medium army. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DevilTest {
    private val day = 20_000L

    private fun s(id: Long, stat: Stat = Stat.STR, power: Int = 20, g: ShadowGrade = ShadowGrade.SOLDIER, habit: Long = 0) =
        Shadow(id, "Shadow $id", stat, ShadowSource.DUNGEON, "", day, power = power, grade = g, habitId = habit)

    private fun army(vararg s: Shadow) = Army(unlocked = true, hardClears = 10, shadows = s.toList(), mana = 900, maxMana = 900, manaLevel = 10, nextId = 100)
    private fun state(gold: Int = 0, a: Army = Army()) = GameState(
        player = Player("T", level = 12, gold = gold), lastResetDay = day, nextId = 50, army = a,
        rewards = listOf(Reward(1, "YouTube", 30, passMinutes = 15), Reward(2, "Episode", 40)),
        quests = listOf(Quest(9, "Gate", Stat.INT, Difficulty.C, daily = false), Quest(10, "Second", Stat.INT, Difficulty.C, daily = false)),
    )
    private fun GameState.gold() = player!!.gold
    private fun late(gold: Int = 0, a: Army = Army()) = Devil.devLate(Devil.borrow(state(a = a), 50).state).state.let { st -> st.copy(player = st.player!!.copy(gold = gold)) }

    // ---------------------------------------------------------------- the loan

    @Test fun borrowingPaysNowAndDebtGrowsATenthADay() {
        val r = Devil.borrow(state(5), 50)
        assertEquals(55, r.state.gold())
        assertEquals(50, r.state.loan!!.owed)
        assertTrue(r.messages.single() is SystemMessage.LoanTaken)
        assertEquals(listOf(50, 55, 61, 68, 75, 83, 92, 102), (0..7).map { Devil.owedAfter(50, it) })
        // One midnight.
        val next = GameLogic.rollover(r.state, day + 1).state
        assertEquals(55, next.loan!!.owed)
        assertEquals(55, next.gold())
        // It stops growing at three times the loan.
        assertEquals(150, Devil.owedAfter(50, 60))
    }

    @Test fun limitsOneAtATimeAndAWeekApart() {
        assertEquals(50, Devil.limit(Rank.E)); assertEquals(100, Devil.limit(Rank.S))
        val st = state()
        assertSame(st, Devil.borrow(st, 61).state) // D-rank: 60
        assertSame(st, Devil.borrow(st, 0).state)
        val one = Devil.borrow(st, 60).state
        assertSame(one, Devil.borrow(one, 10).state)
        val paid = Devil.repay(one, 60).state
        assertNull(paid.loan)
        assertNotNull(Devil.block(paid)) // repaid the same day: still a week's wait
        assertNull(Devil.block(paid.copy(lastResetDay = day + 7)))
    }

    @Test fun onTimeHeTakesNothingOfWhatYouEarn() {
        val st = Devil.borrow(state(), 50).state
        val r = GameLogic.completeQuest(st, 9)
        assertEquals(50 + Difficulty.C.gold, r.state.gold())
        assertEquals(50, r.state.loan!!.owed)
        assertTrue(r.messages.none { it is SystemMessage.DevilCut })
    }

    @Test fun lateHeTakesHalfAndItCountsTowardsTheDebt() {
        val st = late()
        val r = GameLogic.completeQuest(st, 9)
        assertEquals(5, r.state.gold()) // 10 earned
        assertEquals(st.loan!!.owed - 5, r.state.loan!!.owed)
        assertEquals(SystemMessage.DevilCut(5, st.loan!!.owed - 5), r.messages.filterIsInstance<SystemMessage.DevilCut>().single())
        // Clean hours and focus pass him too.
        assertEquals(2, GameLogic.cleanHoursReward(st, 4 / com.example.producitivityapp.data.CleanHours.GOLD_PER_HOUR).state.gold())
        assertEquals(GameLogic.FOCUS_GOLD / 2, GameLogic.focusReward(st, 1, Stat.INT, "").state.gold())
        // Spending is not earning.
        assertEquals(0, GameLogic.buyReward(st.copy(player = st.player!!.copy(gold = 40)), 2).state.gold())
    }

    @Test fun lateOnlyAfterTheDueDay() {
        val st = Devil.borrow(state(a = army(s(1), s(2, power = 900, g = ShadowGrade.COMMANDER))), 50).state
        var cur = st
        for (d in 1..7) cur = GameLogic.rollover(cur, day + d).state
        assertFalse(cur.loan!!.late)
        assertEquals(0, Devil.daysLeft(cur))
        val due = GameLogic.rollover(st, day + 7)
        assertTrue(due.messages.any { it == SystemMessage.LoanDue(102, 0) })
        val over = GameLogic.rollover(cur, day + 8)
        assertTrue(over.state.loan!!.late)
        // The strongest is taken, out of the army but not dead.
        assertEquals(2L, over.state.army.hostage!!.id)
        assertEquals(listOf(1L), over.state.army.shadows.map { it.id })
        assertTrue(over.state.army.fallen.isEmpty())
        assertTrue(over.messages.any { it is SystemMessage.LoanLate && it.hostage?.name == "Shadow 2" })
        // He takes one only.
        assertEquals(listOf(1L), GameLogic.rollover(over.state, day + 9).state.army.shadows.map { it.id })
    }

    @Test fun payingBringsTheHostageHome() {
        val st = late(gold = 300, a = army(s(1), s(2, power = 900, g = ShadowGrade.COMMANDER, habit = 77)))
        val part = Devil.repay(st, 20)
        assertEquals(st.loan!!.owed - 20, part.state.loan!!.owed)
        assertNotNull(part.state.army.hostage)
        val r = Devil.repay(part.state, 999)
        assertNull(r.state.loan); assertNull(r.state.army.hostage)
        assertEquals(setOf(1L, 2L), r.state.army.shadows.map { it.id }.toSet())
        assertEquals(300 - st.loan!!.owed, r.state.gold())
        // Its habit is gone: it comes back unbound.
        assertEquals(0L, r.state.army.shadows.first { it.id == 2L }.habitId)
        assertEquals(SystemMessage.LoanRepaid(st.loan!!.owed, st.army.hostage!!.snap), r.messages.single())
    }

    @Test fun hisShareCanSettleTheDebt() {
        val st = late(a = army(s(1))).let { it.copy(loan = it.loan!!.copy(owed = 3)) }
        val r = GameLogic.completeQuest(st, 9)
        assertNull(r.state.loan)
        assertEquals(Difficulty.C.gold - 3, r.state.gold())
        assertEquals(1, r.state.army.shadows.size)
        assertTrue(r.messages.any { it is SystemMessage.LoanRepaid })
    }

    @Test fun borrowedGoldBuysTwoPassesAndOwnGoldIsSpentFirst() {
        // 30 own + 60 borrowed: the first pass is paid with own gold, the next two with his.
        var st = Devil.borrow(state(30), 60).state
        st = GameLogic.buyReward(st, 1).state
        assertEquals(0, st.loan!!.passes)
        st = GameLogic.buyReward(st, 1).state
        assertEquals(1, st.loan!!.passes)
        st = GameLogic.buyReward(st, 1).state
        assertEquals(2, st.loan!!.passes); assertEquals(0, st.gold()); assertEquals(0, st.loan!!.borrowedLeft)
        // With borrowed gold left, a third pass is refused, but other rewards are not.
        val third = Devil.borrow(state(0), 60).state.let { it.copy(loan = it.loan!!.copy(passes = 2)) }
        assertSame(third, GameLogic.buyReward(third, 1).state)
        assertNotNull(Devil.passBlock(third, third.rewards[0]))
        assertEquals(20, GameLogic.buyReward(third, 2).state.gold())
        // Earn enough of your own and passes open again.
        val rich = third.copy(player = third.player!!.copy(gold = 90))
        assertEquals(60, GameLogic.buyReward(rich, 1).state.gold())
        assertEquals(2, GameLogic.buyReward(rich, 1).state.loan!!.passes)
    }

    @Test fun borrowedGoldSpentIsGoneForGood() {
        // Spend the loan, then earn: the new gold is yours, and buys passes freely.
        var st = Devil.borrow(state(0), 60).state.let { it.copy(loan = it.loan!!.copy(passes = 2)) }
        st = GameLogic.buyReward(st, 2).state
        assertEquals(20, st.loan!!.borrowedLeft)
        st = GameLogic.completeQuest(st, 9).state
        st = GameLogic.completeQuest(st, 10).state
        assertEquals(40, st.gold())
        assertTrue(Devil.usesBorrowed(st, 30))
        assertFalse(Devil.usesBorrowed(st, 20))
    }

    @Test fun vacationFreezesTheDebt() {
        val st = Devil.borrow(state(), 50).state.copy(restDays = (day until day + 5).toSet())
        val r = GameLogic.rollover(st, day + 5).state
        assertEquals(50, r.loan!!.owed)
        assertEquals(7, Devil.daysLeft(r))
    }

    @Test fun theSaveKeepsTheDebtAndTheHostage() {
        val storage = Storage(ApplicationProvider.getApplicationContext())
        val st = late(gold = 12, a = army(s(1), s(2, power = 500)).copy(ariseDay = day, ariseCount = 2))
        storage.save(st)
        val back = storage.load()
        assertEquals(st.loan, back.loan); assertEquals(st.lastLoanDay, back.lastLoanDay)
        assertEquals(st.army.hostage, back.army.hostage)
        assertEquals(2, back.army.ariseCount); assertEquals(day, back.army.ariseDay)
        // A save from before loans existed.
        storage.save(state())
        val old = storage.parse(storage.raw()!!.replace(Regex(",?\"lastLoan\":-?\\d+"), ""))
        assertNull(old.loan); assertNull(Devil.block(old))
    }

    // ---------------------------------------------------------------- a medium army

    private fun offer(id: Long, stat: Stat = Stat.STR) = ExtractionOffer(id, "Shadow of $id", stat, ShadowSource.DUNGEON, "", 4, 45, false, day)

    @Test fun twoExtractionsADay() {
        val p = Player("T", level = 12)
        var a = army().copy(offers = listOf(offer(1), offer(2), offer(3)))
        assertEquals(2, ShadowLogic.ariseLeft(a, day))
        a = ShadowLogic.attempt(a, p, 1, 0f, day).first
        // A failed try is not an extraction.
        a = ShadowLogic.attempt(a, p, 2, .99f, day).first
        assertEquals(1, ShadowLogic.ariseLeft(a, day))
        a = ShadowLogic.attempt(a, p, 2, 0f, day).first
        val (same, r, _) = ShadowLogic.attempt(a, p, 3, 0f, day)
        assertEquals(ExtractResult.Spent, r); assertSame(a, same)
        assertEquals(1, same.offers.size) // it waits
        assertTrue(ShadowLogic.attempt(a, p, 3, 0f, day + 1).second is ExtractResult.Success)
    }

    @Test fun onlyBAndHarderDungeonsLeaveRemains() {
        val p = Player("T", level = 12)
        Difficulty.entries.forEach { d ->
            val (a, m) = ShadowLogic.onQuestCleared(army(), p, Quest(1, "x", Stat.STR, d, false), focused = true, today = day)
            assertEquals(d.name, d >= Difficulty.B, a.offers.isNotEmpty())
            assertEquals(d >= Difficulty.B, m.any { it is SystemMessage.Extraction })
        }
        // With today's two raised, remains still wait, but no scene interrupts.
        val (a, m) = ShadowLogic.onQuestCleared(army().copy(ariseDay = day, ariseCount = 2), p, Quest(1, "x", Stat.STR, Difficulty.S, false), false, day)
        assertEquals(1, a.offers.size)
        assertTrue(m.none { it is SystemMessage.Extraction })
    }

    @Test fun atFullSizeRemainsStrengthenAShadow() {
        val p = Player("T", level = 12)
        val full = army(*(1L..20L).map { s(it, if (it <= 2) Stat.AGI else Stat.STR, power = 10 + it.toInt()) }.toTypedArray()).copy(offers = listOf(offer(40, Stat.AGI)))
        assertTrue(ShadowLogic.atFullSize(full))
        val (a, r, _) = ShadowLogic.attempt(full, p, 40, 0f, day)
        r as ExtractResult.Success
        assertEquals(45, r.absorbed); assertEquals(1L, r.shadow.id) // the weaker of the two Assassins
        assertEquals(56, r.shadow.power)
        assertEquals(20, a.shadows.size); assertTrue(a.offers.isEmpty())
        assertEquals(1, ShadowLogic.ariseLeft(a, day))
        // A hostage keeps its place.
        assertTrue(ShadowLogic.atFullSize(full.copy(shadows = full.shadows.drop(1), hostage = full.shadows[0])))
    }
}
