package com.example.producitivityapp

import androidx.test.core.app.ApplicationProvider
import com.example.producitivityapp.data.Army
import com.example.producitivityapp.data.ExtractResult
import com.example.producitivityapp.data.ExtractionOffer
import com.example.producitivityapp.data.GameLogic
import com.example.producitivityapp.data.GameState
import com.example.producitivityapp.data.MarketItem
import com.example.producitivityapp.data.Player
import com.example.producitivityapp.data.Shadow
import com.example.producitivityapp.data.ShadowForm
import com.example.producitivityapp.data.ShadowGrade
import com.example.producitivityapp.data.ShadowLogic
import com.example.producitivityapp.data.ShadowSource
import com.example.producitivityapp.data.Stat
import com.example.producitivityapp.guard.AdultFilter
import com.example.producitivityapp.prefs.UserPrefs
import com.example.producitivityapp.schedule.ClassKind
import com.example.producitivityapp.schedule.Course
import com.example.producitivityapp.schedule.CourseSession
import com.example.producitivityapp.schedule.Reminder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NewFeaturesTest {
    private val day = 20_000L
    private fun shadow(id: Long, stat: Stat = Stat.STR, power: Int = 0, injured: Boolean = false, loyalty: Int = 80) =
        Shadow(id, "Shadow $id", stat, ShadowSource.DUNGEON, "test", day, power = power, injured = injured, loyalty = loyalty)
    private fun army(vararg s: Shadow, mana: Int = 100, max: Int = 200) =
        Army(unlocked = true, hardClears = 10, shadows = s.toList(), mana = mana, maxMana = max, manaLevel = 10, nextId = 100)

    // ---------------------------------------------------------------- 12-hour clock

    @Test fun clockShowsTwelveOrTwentyFourHours() {
        UserPrefs.init(ApplicationProvider.getApplicationContext())
        UserPrefs.setClock12h(false)
        assertEquals("14:30", UserPrefs.clock(14 * 60 + 30))
        assertEquals("00:05", UserPrefs.clock(5))
        UserPrefs.setClock12h(true)
        assertEquals("2:30 PM", UserPrefs.clock(14 * 60 + 30))
        assertEquals("12:05 AM", UserPrefs.clock(5))
        assertEquals("12:00 PM", UserPrefs.clock(12 * 60))
        assertEquals("12:00 AM", UserPrefs.clock(24 * 60))
        UserPrefs.setClock12h(false)
    }

    // ---------------------------------------------------------------- per-class reminders

    @Test fun aClassCanHaveItsOwnAlarmsInsideACourse() {
        val lab = CourseSession(ClassKind.LAB, setOf(4), 8 * 60, 10 * 60, reminders = listOf(Reminder(60, alarm = true)))
        val lecture = CourseSession(ClassKind.LECTURE, setOf(1, 3), 10 * 60, 11 * 60)
        val c = Course(1, "CS F211", "Data Structures", 0xFF3FA9FF, listOf(lab, lecture), startDay = day, reminders = listOf(Reminder(10)))
        val events = c.toEvents()
        assertEquals(listOf(Reminder(60, alarm = true)), events.single { it.typeLabel == "Lab" }.reminders)
        assertEquals(listOf(Reminder(10)), events.single { it.typeLabel == "Lecture" }.reminders)
    }

    // ---------------------------------------------------------------- adult-site blocker

    @Test fun adultSitesAndSearchesAreBlocked() {
        listOf("pornhub.com", "https://www.xvideos.com/video123", "m.xhamster.com", "something.xxx", "onlyfans.com/someone",
            "free porn videos", "hentai", "reddit.com/r/nsfw").forEach { assertTrue(it, AdultFilter.isBlocked(it)) }
    }

    @Test fun ordinarySitesAreNot() {
        listOf("google.com", "youtube.com/watch?v=abc", "essex.ac.uk", "en.wikipedia.org/wiki/Middlesex", "therapist near me",
            "analysis of sextant navigation", "github.com/android", "", null).forEach { assertFalse(it ?: "null", AdultFilter.isBlocked(it)) }
        assertEquals("pornhub.com", AdultFilter.host("https://www.pornhub.com/x?y"))
        assertNull(AdultFilter.host("two words"))
    }

    // ---------------------------------------------------------------- shadow market

    @Test fun marketGoodsDoWhatTheySay() {
        val a = army(shadow(1, injured = true, loyalty = 50), shadow(2, loyalty = 90), mana = 30, max = 200)
        val s = GameState(player = Player("T", gold = 500), army = a, lastResetDay = day)
        val resupplied = GameLogic.buyMarket(s, MarketItem.RESUPPLY).state
        assertEquals(30 + ShadowLogic.RESUPPLY_MANA, resupplied.army.mana)
        assertEquals(200, resupplied.army.maxMana)
        assertEquals(500 - MarketItem.RESUPPLY.price, resupplied.player!!.gold)
        assertTrue(GameLogic.buyMarket(s, MarketItem.ELIXIR).state.army.shadows.none { it.injured })
        assertEquals(listOf(75, 100), GameLogic.buyMarket(s, MarketItem.TONIC).state.army.shadows.map { it.loyalty })
        assertEquals(1, GameLogic.buyMarket(s, MarketItem.RUNE).state.army.runes)
        // Nothing to heal: the elixir can't be bought.
        val healthy = s.copy(army = a.copy(shadows = listOf(shadow(3))))
        assertEquals(healthy, GameLogic.buyMarket(healthy, MarketItem.ELIXIR).state)
    }

    @Test fun aRuneAndTheRitualRaiseTheOddsAndTheRuneIsSpent() {
        val offer = ExtractionOffer(5, "Shadow of X", Stat.INT, ShadowSource.DUNGEON, "test", tier = 3, startPower = 20, focused = false, day = day)
        val a = army(mana = 100).copy(offers = listOf(offer), runes = 1)
        val p = Player("T", streak = 0)
        assertEquals(ShadowLogic.chance(offer, 0) + ShadowLogic.RUNE_BONUS, ShadowLogic.chance(offer, 0, runes = 1))
        // Base 60% + rune 15% = 75%: a roll of .8 fails, but with a +10 ritual bonus (85%) it succeeds.
        val (failed, r1, _) = ShadowLogic.attempt(a, p, 5, .8f, day)
        assertTrue(r1 is ExtractResult.Failed)
        assertEquals(0, failed.runes)
        val (_, r2, _) = ShadowLogic.attempt(a, p, 5, .8f, day, bonus = 10)
        assertTrue(r2 is ExtractResult.Success)
        // The ritual can't push past the cap.
        val (_, r3, _) = ShadowLogic.attempt(a.copy(runes = 0), p, 5, .96f, day, bonus = 99)
        assertTrue(r3 is ExtractResult.Failed)
    }

    // ---------------------------------------------------------------- battles

    @Test fun theBattleReplayEndsTheWayTheBattleDid() {
        val a = army(shadow(1, power = 150), shadow(2, Stat.INT, power = 150), shadow(3, Stat.AGI, power = 150), mana = 100)
        repeat(30) { seed ->
            val (_, m) = ShadowLogic.battle(a, Player("T", level = 14), 1, weekly = seed % 2 == 0, rnd = Random(seed), today = day)
            val last = m!!.beats.last()
            if (m.won) assertEquals(0, last.bossHp) else assertEquals(0, last.armyHp)
            assertTrue(m.beats.all { it.actor in -1 until m.fighters.size })
            assertEquals(ShadowLogic.weaknessOf(m.bossStat), m.weakness)
        }
    }

    @Test fun shadowsOfTheBossWeaknessHitHarderAndForcedResultsHold() {
        val a = army(*Array(3) { shadow(it + 1L, Stat.INT, power = 100) }, mana = 100)
        val (_, m) = ShadowLogic.battle(a, Player("T", level = 10), 1, false, Random(3), day)
        val hits = m!!.beats.filter { it.actor >= 0 }
        if (m.weakness == ShadowForm.MAGE) assertTrue(hits.all { it.weak }) else assertTrue(hits.none { it.weak })
        assertTrue(ShadowLogic.battle(a, Player("T", level = 60), 3, true, Random(1), day, forceWin = true).second!!.won)
        assertFalse(ShadowLogic.battle(a, Player("T", level = 1), 1, false, Random(1), day, forceWin = false).second!!.won)
    }

    @Test fun ratingsClimbWithMight() {
        val r = ShadowGrade.entries.map { g -> com.example.producitivityapp.ui.screens.shadowRating(shadow(1, power = g.minPower).copy(grade = g)) }
        assertEquals(r.sorted(), r)
        assertTrue(r.first() >= 30 && r.last() <= 99)
    }
}
