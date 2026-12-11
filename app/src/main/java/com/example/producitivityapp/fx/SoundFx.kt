package com.example.producitivityapp.fx

import android.content.Context
import android.content.SharedPreferences
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.example.producitivityapp.R
import com.example.producitivityapp.data.Difficulty
import kotlin.random.Random

/**
 * Every sound the System makes. Sounds with several [variants] pick one at random, and small UI
 * sounds get a slight random pitch ([jitter]) so repeated taps never feel copy-pasted.
 */
enum class Sfx(
    val variants: IntArray,
    val volume: Float = 1f,
    val jitter: Float = 0f,
    /** If true, a new play cuts off the previous one instead of stacking. */
    val mono: Boolean = false,
    /** Minimum gap between plays, to stop rapid-fire sounds turning into a buzz. */
    val minGapMs: Long = 0,
) {
    CLICK(intArrayOf(R.raw.sfx_click_1, R.raw.sfx_click_2, R.raw.sfx_click_3), .5f, .04f),
    /** Your uploaded menu pop, used for typewriter text. */
    TYPE(intArrayOf(R.raw.sfx_user_menu_pop), .45f, .05f, mono = true, minGapMs = 85),
    /** Your uploaded level-up hit, layered on the level-up / registration flash. */
    LEVEL_UP_HIT(intArrayOf(R.raw.sfx_user_level_up)),
    WHOOSH(intArrayOf(R.raw.sfx_whoosh_1, R.raw.sfx_whoosh_2, R.raw.sfx_whoosh_3), .45f, .05f),
    TOGGLE_ON(intArrayOf(R.raw.sfx_toggle_on), .7f),
    TOGGLE_OFF(intArrayOf(R.raw.sfx_toggle_off), .6f),
    /** Your uploaded System pop-up, used whenever a System window appears. */
    SYSTEM_OPEN(intArrayOf(R.raw.sfx_user_system_popup), .85f),
    /** The synthesized chimes, kept for lighter moments. */
    CHIME(intArrayOf(R.raw.sfx_system_open_1, R.raw.sfx_system_open_2, R.raw.sfx_system_open_3), .75f),
    PANEL_CLOSE(intArrayOf(R.raw.sfx_panel_close), .5f),
    DENY(intArrayOf(R.raw.sfx_deny), .6f),
    SELECT(intArrayOf(R.raw.sfx_select), .7f),
    GATE_OPEN(intArrayOf(R.raw.sfx_gate_open), .85f),
    SEAL(intArrayOf(R.raw.sfx_seal), .8f),
    SHING(intArrayOf(R.raw.sfx_shing), .6f, .04f),
    QUEST_ACCEPT(intArrayOf(R.raw.sfx_quest_accept), .8f),
    DUNGEON_CLEAR_LOW(intArrayOf(R.raw.sfx_dungeon_clear_low)),
    DUNGEON_CLEAR(intArrayOf(R.raw.sfx_dungeon_clear)),
    DUNGEON_CLEAR_HIGH(intArrayOf(R.raw.sfx_dungeon_clear_high)),
    RAID_ENTER(intArrayOf(R.raw.sfx_raid_enter)),
    LEVEL_UP(intArrayOf(R.raw.sfx_level_up)),
    RANK_UP(intArrayOf(R.raw.sfx_rank_up)),
    PENALTY(intArrayOf(R.raw.sfx_penalty)),
    GLITCH(intArrayOf(R.raw.sfx_glitch_1, R.raw.sfx_glitch_2), .55f, .06f),
    COIN(intArrayOf(R.raw.sfx_coin_1, R.raw.sfx_coin_2), .65f, .03f),
    COUNT_TICK(intArrayOf(R.raw.sfx_count_tick), .35f, .05f),
    REWARD(intArrayOf(R.raw.sfx_reward), .85f),
    STAT_UP(intArrayOf(R.raw.sfx_stat_up_1, R.raw.sfx_stat_up_2), .75f, .03f),
    HEARTBEAT(intArrayOf(R.raw.sfx_heartbeat)),
    POWER_DOWN(intArrayOf(R.raw.sfx_power_down)),
    QUOTE(intArrayOf(R.raw.sfx_quote), .8f),
    TIMER_START(intArrayOf(R.raw.sfx_timer_start), .75f),
    BREAK_START(intArrayOf(R.raw.sfx_break_start), .7f),
    LAP(intArrayOf(R.raw.sfx_lap), .6f, .03f),
    TIMER_RESET(intArrayOf(R.raw.sfx_timer_reset), .55f),
    ALARM(intArrayOf(R.raw.sfx_alarm)),
    // ---- shadow army
    ARISE_CHARGE(intArrayOf(R.raw.sfx_arise_charge), .8f, mono = true),
    ARISE(intArrayOf(R.raw.sfx_arise)),
    ARISE_FAIL(intArrayOf(R.raw.sfx_arise_fail), .85f),
    SHADOW_MARCH(intArrayOf(R.raw.sfx_shadow_march), .7f, .04f),
    CLASH(intArrayOf(R.raw.sfx_clash), .75f, .06f),
    BOSS_ROAR(intArrayOf(R.raw.sfx_boss_roar), .9f),
    SHADOW_FALL(intArrayOf(R.raw.sfx_shadow_fall), .85f),
    PROMOTE(intArrayOf(R.raw.sfx_promote), .9f),
    REALM_OPEN(intArrayOf(R.raw.sfx_realm_open), .75f, mono = true),
    ACCENT_KNIGHT(intArrayOf(R.raw.sfx_accent_knight), .55f),
    ACCENT_MAGE(intArrayOf(R.raw.sfx_accent_mage), .55f),
    ACCENT_ASSASSIN(intArrayOf(R.raw.sfx_accent_assassin), .55f),
    ACCENT_GUARDIAN(intArrayOf(R.raw.sfx_accent_guardian), .6f),
    ACCENT_SCOUT(intArrayOf(R.raw.sfx_accent_scout), .55f),
    // ---- shadow army v2: realm, cards, extraction, battle
    REALM_RUMBLE(intArrayOf(R.raw.sfx_realm_rumble), .9f, mono = true),
    REALM_GATE(intArrayOf(R.raw.sfx_realm_gate), .85f),
    SHADOW_WHISPER(intArrayOf(R.raw.sfx_shadow_whisper), .5f),
    EYES_IGNITE(intArrayOf(R.raw.sfx_eyes_ignite), .6f, .05f, minGapMs = 60),
    CARD_FLIP(intArrayOf(R.raw.sfx_card_flip), .7f, .04f),
    CARD_REVEAL(intArrayOf(R.raw.sfx_card_reveal), .7f),
    RESONANCE(intArrayOf(R.raw.sfx_resonance), .85f),
    BIND_TAP(intArrayOf(R.raw.sfx_bind_tap), .8f, .08f, minGapMs = 50),
    SLASH(intArrayOf(R.raw.sfx_slash), .7f, .07f),
    ARROW(intArrayOf(R.raw.sfx_arrow), .7f, .07f),
    ORB(intArrayOf(R.raw.sfx_orb), .7f, .05f),
    SHIELD_BASH(intArrayOf(R.raw.sfx_shield_bash), .75f, .05f),
    BOSS_HIT(intArrayOf(R.raw.sfx_boss_hit), .85f, .04f),
    CRIT(intArrayOf(R.raw.sfx_crit), .8f, .04f),
    BOSS_SHATTER(intArrayOf(R.raw.sfx_boss_shatter), .95f);

    companion object {
        /** Bigger gates sound bigger when cleared. */
        fun clearFor(d: Difficulty) = when (d) {
            Difficulty.E, Difficulty.D -> DUNGEON_CLEAR_LOW
            Difficulty.C, Difficulty.B -> DUNGEON_CLEAR
            Difficulty.A, Difficulty.S -> DUNGEON_CLEAR_HIGH
        }
    }
}

/** Low-latency sound effects through a single shared SoundPool. */
object SoundFx {
    private var pool: SoundPool? = null
    private val ids = HashMap<Int, Int>()
    private lateinit var prefs: SharedPreferences

    var enabled: Boolean = true
        set(value) {
            field = value
            if (::prefs.isInitialized) prefs.edit().putBoolean("sound", value).apply()
        }

    /** Master volume, 0..1. */
    var volume: Float = 1f
        set(value) {
            field = value.coerceIn(0f, 1f)
            if (::prefs.isInitialized) prefs.edit().putFloat("volume", field).apply()
        }

    fun init(context: Context) {
        if (pool != null) return
        prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        enabled = prefs.getBoolean("sound", true)
        volume = prefs.getFloat("volume", 1f)
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        pool = SoundPool.Builder().setMaxStreams(20).setAudioAttributes(attrs).build().also { p ->
            Sfx.entries.flatMap { it.variants.toList() }.distinct().forEach { res -> ids[res] = p.load(context, res, 1) }
        }
    }

    private val lastStream = HashMap<Sfx, Int>()
    private val lastPlayed = HashMap<Sfx, Long>()

    fun play(sfx: Sfx, rate: Float = 1f, gain: Float = 1f) {
        if (!enabled || volume <= 0f) return
        val p = pool ?: return
        val now = android.os.SystemClock.uptimeMillis()
        if (sfx.minGapMs > 0 && now - (lastPlayed[sfx] ?: 0L) < sfx.minGapMs) return
        lastPlayed[sfx] = now
        val res = sfx.variants[Random.nextInt(sfx.variants.size)]
        val id = ids[res] ?: return
        val v = (sfx.volume * gain * volume).coerceIn(0f, 1f)
        val r = rate * (1f + (Random.nextFloat() * 2f - 1f) * sfx.jitter)
        if (sfx.mono) lastStream[sfx]?.let(p::stop)
        val stream = p.play(id, v, v, 1, 0, r.coerceIn(0.5f, 2f))
        if (sfx.mono) lastStream[sfx] = stream
    }

    /** Cuts off the last play of a [Sfx.mono] sound (e.g. the ARISE charge when the hold is released). */
    fun stop(sfx: Sfx) {
        val p = pool ?: return
        lastStream.remove(sfx)?.let(p::stop)
    }
}

/** Vibration patterns that land with the big moments. */
object Haptics {
    private var vibrator: Vibrator? = null
    private lateinit var prefs: SharedPreferences

    var enabled: Boolean = true
        set(value) {
            field = value
            if (::prefs.isInitialized) prefs.edit().putBoolean("haptics", value).apply()
        }

    fun init(context: Context) {
        prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        enabled = prefs.getBoolean("haptics", true)
        vibrator = if (android.os.Build.VERSION.SDK_INT >= 31) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        }
    }

    private fun wave(timings: LongArray, amps: IntArray) {
        if (!enabled) return
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        v.vibrate(VibrationEffect.createWaveform(timings, amps, -1))
    }

    fun tick() = wave(longArrayOf(0, 12), intArrayOf(0, 90))
    fun impact() = wave(longArrayOf(0, 40, 30, 25), intArrayOf(0, 255, 0, 120))
    fun heavy() = wave(longArrayOf(0, 90, 40, 60, 40, 140), intArrayOf(0, 255, 0, 200, 0, 255))
    fun alarm() = wave(longArrayOf(0, 300, 150, 300, 150, 300), intArrayOf(0, 255, 0, 255, 0, 255))
    fun heartbeat() = wave(longArrayOf(0, 60, 220, 50), intArrayOf(0, 200, 0, 120))
    fun fade() = wave(longArrayOf(0, 200, 100, 150, 100, 100), intArrayOf(0, 180, 0, 110, 0, 50))
}
