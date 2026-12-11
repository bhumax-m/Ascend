package com.example.producitivityapp.data

import kotlin.math.min

/** Gold borrowed from the devil. */
data class Loan(
    val principal: Int,
    val owed: Int,
    val takenDay: Long,
    /** The last day it can be paid on time. */
    val dueDay: Long,
    /** Borrowed gold not spent yet. The player's own gold always goes first. */
    val borrowedLeft: Int,
    /** App passes bought with borrowed gold. */
    val passes: Int = 0,
    val late: Boolean = false,
    /** Paid back so far, his share of earnings included. */
    val paid: Int = 0,
)

/**
 * Loans at a wicked rate.
 *
 * One at a time, up to [limit]. The debt grows by a tenth every midnight and is due [TERM] days
 * after it was signed. On time, he takes nothing but the debt. Overdue, half of all gold earned goes
 * to him (it counts towards the debt) and the strongest shadow is his hostage until it is paid.
 *
 * Borrowed gold buys anything, but only [MAX_PASSES] app passes per loan, and a new loan can be
 * signed only a week after the last one: otherwise it would be a way around the app lock.
 * Rest days (vacation) freeze the interest and push the due day back.
 */
object Devil {
    const val TERM = 7
    const val RATE = 10
    const val MAX_PASSES = 2
    const val STEP = 10
    /** The debt never grows past this many times the loan. */
    const val CEILING = 3
    const val NEVER = -100_000L

    /** The most he lends: 50 G at E-rank, 100 G at S-rank. */
    fun limit(rank: Rank) = 50 + 10 * rank.ordinal

    /** The debt one day later. He rounds up. */
    fun grow(owed: Int, principal: Int) = min(maxOf(owed, principal * CEILING), (owed * (100 + RATE) + 99) / 100)

    fun owedAfter(amount: Int, days: Int): Int = (0 until days).fold(amount) { o, _ -> grow(o, amount) }

    /** Days left to pay on time (negative = overdue). */
    fun daysLeft(s: GameState): Int = s.loan?.let { (it.dueDay - s.lastResetDay).toInt() } ?: 0

    /** Why he won't lend now, or null. */
    fun block(s: GameState): String? {
        val wait = s.lastLoanDay + TERM - s.lastResetDay
        return when {
            s.player == null || s.loan != null -> "One loan at a time"
            wait > 0 -> "He lends again in $wait day${if (wait == 1L) "" else "s"}"
            else -> null
        }
    }

    fun borrow(s: GameState, amount: Int): GameLogic.Result {
        val p = s.player ?: return GameLogic.Result(s)
        if (block(s) != null || amount !in 1..limit(p.rank)) return GameLogic.Result(s)
        val today = s.lastResetDay
        val loan = Loan(amount, amount, today, today + TERM, amount)
        val next = s.copy(player = p.copy(gold = p.gold + amount), loan = loan, lastLoanDay = today)
        return GameLogic.Result(tidy(next), listOf(SystemMessage.LoanTaken(amount, loan.dueDay)))
    }

    /** Pays back up to [amount] (never more than is owed or held). */
    fun repay(s: GameState, amount: Int): GameLogic.Result {
        val p = s.player ?: return GameLogic.Result(s)
        val l = s.loan ?: return GameLogic.Result(s)
        val pay = min(amount, min(l.owed, p.gold))
        if (pay <= 0) return GameLogic.Result(s)
        return reduce(s.copy(player = p.copy(gold = p.gold - pay)), pay)
    }

    /** Takes [pay] off the debt; at zero it is settled and the hostage comes home. */
    private fun reduce(s: GameState, pay: Int): GameLogic.Result {
        val l = s.loan ?: return GameLogic.Result(s)
        val left = l.owed - pay
        if (left > 0) return GameLogic.Result(tidy(s.copy(loan = l.copy(owed = left, paid = l.paid + pay))))
        val held = s.army.hostage
        val back = held?.copy(habitId = if (s.habits.any { it.id == held.habitId }) held.habitId else 0)
        return GameLogic.Result(
            s.copy(loan = null, army = s.army.copy(hostage = null, shadows = s.army.shadows + listOfNotNull(back))),
            listOf(SystemMessage.LoanRepaid(l.paid + pay, held?.snap)),
        )
    }

    /** Borrowed gold can't outlast the purse it's in. */
    private fun tidy(s: GameState): GameState {
        val l = s.loan ?: return s
        val left = min(l.borrowedLeft, maxOf(0, s.player?.gold ?: 0))
        return if (left == l.borrowedLeft) s else s.copy(loan = l.copy(borrowedLeft = left))
    }

    /** Would paying [cost] dip into borrowed gold? */
    fun usesBorrowed(s: GameState, cost: Int): Boolean {
        val l = s.loan ?: return false
        return cost > 0 && (s.player?.gold ?: 0) - cost < l.borrowedLeft
    }

    /** Why this app pass can't be bought, or null. */
    fun passBlock(s: GameState, r: Reward): String? {
        val l = s.loan ?: return null
        return if (r.isPass && l.passes >= MAX_PASSES && usesBorrowed(s, r.cost)) "Borrowed gold has bought its $MAX_PASSES passes" else null
    }

    /** After any change of gold: an overdue debt swallows half of what was earned. */
    fun settle(before: GameState, r: GameLogic.Result): GameLogic.Result {
        val l = r.state.loan ?: return r
        val p = r.state.player ?: return r
        if (r.state === before) return r
        val earned = p.gold - (before.player?.gold ?: 0)
        val cut = if (l.late && earned > 0) min(l.owed, earned / 2) else 0
        if (cut <= 0) return r.copy(state = tidy(r.state))
        val taken = reduce(r.state.copy(player = p.copy(gold = p.gold - cut)), cut)
        return GameLogic.Result(taken.state, r.messages + SystemMessage.DevilCut(cut, l.owed - cut) + taken.messages)
    }

    /** New days have begun: interest, and what happens when the debt is overdue. */
    fun newDays(before: GameState, r: GameLogic.Result, today: Long): GameLogic.Result {
        var l = r.state.loan ?: return r
        (before.lastResetDay until today).forEach { d ->
            l = when {
                d !in before.restDays -> l.copy(owed = grow(l.owed, l.principal))
                l.late -> l
                else -> l.copy(dueDay = l.dueDay + 1)
            }
        }
        return collect(GameLogic.Result(tidy(r.state.copy(loan = l)), r.messages), today)
    }

    private fun collect(r: GameLogic.Result, today: Long): GameLogic.Result {
        val l = r.state.loan ?: return r
        if (today <= l.dueDay) {
            val days = (l.dueDay - today).toInt()
            return if (days <= 1) r.copy(messages = r.messages + SystemMessage.LoanDue(l.owed, days)) else r
        }
        val a = r.state.army
        // Overdue already, but he had no one to take until now.
        val prey = if (a.unlocked && a.hostage == null) ShadowLogic.strongest(a) else null
        if (l.late && prey == null) return r
        val army = if (prey == null) a else a.copy(shadows = a.shadows - prey, hostage = prey.copy(injured = false))
        return GameLogic.Result(r.state.copy(loan = l.copy(late = true), army = army), r.messages + SystemMessage.LoanLate(l.owed, prey?.snap))
    }

    // ---------------------------------------------------------------- developer panel

    /** One day passes for the loan alone. */
    fun devDay(s: GameState): GameLogic.Result {
        val l = s.loan ?: return GameLogic.Result(s)
        return collect(GameLogic.Result(s.copy(loan = l.copy(takenDay = l.takenDay - 1, dueDay = l.dueDay - 1, owed = grow(l.owed, l.principal)))), s.lastResetDay)
    }

    /** Overdue now. */
    fun devLate(s: GameState): GameLogic.Result {
        val l = s.loan ?: return GameLogic.Result(s)
        return collect(GameLogic.Result(s.copy(loan = l.copy(dueDay = s.lastResetDay - 1))), s.lastResetDay)
    }
}
