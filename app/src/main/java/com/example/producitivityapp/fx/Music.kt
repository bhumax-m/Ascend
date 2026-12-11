package com.example.producitivityapp.fx

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaPlayer
import android.net.Uri
import com.example.producitivityapp.prefs.MusicSource
import com.example.producitivityapp.prefs.UserPrefs
import com.example.producitivityapp.timer.PomoPhase
import com.example.producitivityapp.timer.TimerEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

// ==================================================================== the pieces

/**
 * One piece in the built-in rotation: a key, two chord progressions and a feel. The notes
 * themselves are composed live from this seed, so a piece is a little different every time.
 */
class Piece internal constructor(
    val name: String,
    val mood: String,
    /** Tonic as a MIDI note (the melody sits an octave above, the left hand an octave below). */
    val root: Int,
    val scale: IntArray,
    /** Chords as scale degrees (0 = tonic), one per bar, for the A and B sections. */
    val progA: IntArray,
    val progB: IntArray,
    val bpm: Float,
    val beats: Int,
    /** Left-hand pattern, see [Composer.leftHand]. */
    val lh: Int,
    /** Melody on a music box instead of the piano. */
    val box: Boolean,
    /** How busy the melody is, 0..1. */
    val density: Float,
)

private val MAJOR = intArrayOf(0, 2, 4, 5, 7, 9, 11)
private val MINOR = intArrayOf(0, 2, 3, 5, 7, 8, 10)
private val DORIAN = intArrayOf(0, 2, 3, 5, 7, 9, 10)
private val LYDIAN = intArrayOf(0, 2, 4, 6, 7, 9, 11)

val PIECES = listOf(
    Piece("Dawn Gate", "Warm, hopeful piano", 53, MAJOR, intArrayOf(0, 2, 3, 0), intArrayOf(5, 3, 0, 4), 66f, 4, 0, false, .7f),
    Piece("Hunter's Rest", "Slow and thoughtful", 50, DORIAN, intArrayOf(0, 3, 0, 6), intArrayOf(2, 3, 4, 3), 58f, 4, 1, false, .5f),
    Piece("Quiet Dungeon", "Music-box waltz", 57, MINOR, intArrayOf(0, 5, 2, 6), intArrayOf(3, 0, 5, 4), 62f, 3, 2, true, .6f),
    Piece("Silver Mana", "Bright and floating", 55, LYDIAN, intArrayOf(0, 1, 0, 1), intArrayOf(5, 3, 1, 0), 70f, 4, 0, false, .6f),
    Piece("Morning Log", "Steady, gentle chords", 48, MAJOR, intArrayOf(0, 5, 3, 4), intArrayOf(3, 0, 1, 4), 72f, 4, 3, false, .75f),
    Piece("Moonlit Floor", "Soft night waltz", 52, MINOR, intArrayOf(0, 3, 5, 4), intArrayOf(5, 6, 0, 0), 56f, 3, 2, false, .45f),
)

/** A note to play [t] seconds into a piece. */
internal class Ev(val t: Float, val midi: Int, val vel: Float, val box: Boolean)

/** Writes a piece: intro, A, B, A again, and a rolled final chord. */
internal object Composer {
    private class MN(val bar: Int, val pos: Float, val idx: Int, val vel: Float)

    fun deg(p: Piece, d: Int): Int = p.root + p.scale[Math.floorMod(d, 7)] + 12 * Math.floorDiv(d, 7)

    /** Returns the notes (sorted by time) and the length in seconds, including the final ring. */
    fun compose(p: Piece, rnd: Random): Pair<List<Ev>, Float> {
        val beat = 60f / p.bpm
        val bar = beat * p.beats
        val out = ArrayList<Ev>()
        fun add(barIdx: Int, pos: Float, midi: Int, vel: Float, box: Boolean = false) {
            val humanise = (rnd.nextFloat() - .5f) * .024f
            out += Ev((barIdx * bar + pos * beat + humanise).coerceAtLeast(0f), midi, vel.coerceIn(.05f, .9f), box)
        }

        val melA = phrase(p, p.progA, rnd, sparse = false)
        val melB = phrase(p, p.progB, rnd, sparse = true)
        var b = 0
        // Intro: two bars of left hand alone.
        repeat(2) { leftHand(p, p.progA[it % p.progA.size], b++, rnd, ::add) }
        // A, B, A' (thinner, sometimes an octave up).
        val lift = if (rnd.nextFloat() < .4f) 12 else 0
        listOf(Triple(p.progA, melA, 0), Triple(p.progB, melB, 0), Triple(p.progA, melA, lift)).forEachIndexed { s, (prog, mel, up) ->
            for (i in 0 until 8) leftHand(p, prog[i % prog.size], b + i, rnd, ::add)
            mel.forEach { n ->
                if (s == 2 && n.pos != 0f && rnd.nextFloat() < .3f) return@forEach
                val midi = deg(p, n.idx) + 12 + up
                add(b + n.bar, n.pos, if (midi > 91) midi - 12 else midi, n.vel * if (s == 1) .9f else 1f, p.box)
            }
            b += 8
        }
        // Ending: the tonic chord, rolled slowly upwards.
        add(b, 0f, deg(p, 0) - 12, .42f)
        listOf(0, 2, 4, 7).forEachIndexed { i, d -> add(b, .35f + i * .3f, deg(p, d) + 12, .36f - i * .04f, p.box && i == 3) }
        out.sortBy { it.t }
        return out to (b + 1) * bar + 6f
    }

    /** One bar of accompaniment on chord degree [d]. */
    private fun leftHand(p: Piece, d: Int, barIdx: Int, rnd: Random, add: (Int, Float, Int, Float, Boolean) -> Unit) {
        val root = deg(p, d) - 12
        val fifth = deg(p, d + 4) - 12
        val third = deg(p, d + 2)
        val v = .3f + rnd.nextFloat() * .05f
        when (p.lh) {
            0 -> { add(barIdx, 0f, root, v + .06f, false); add(barIdx, 1f, fifth, v, false); add(barIdx, 2f, third, v - .04f, false); add(barIdx, 3f, fifth, v - .06f, false) }
            1 -> { add(barIdx, 0f, root, v + .06f, false); add(barIdx, 1.5f, fifth, v - .02f, false); add(barIdx, 2f, third, v - .04f, false) }
            2 -> { add(barIdx, 0f, root, v + .06f, false); add(barIdx, 1f, fifth, v - .03f, false); add(barIdx, 2f, third, v - .05f, false) }
            else -> {
                add(barIdx, 0f, root, v + .04f, false); add(barIdx, .05f, fifth, v - .04f, false); add(barIdx, .1f, third, v - .06f, false)
                add(barIdx, 2f, fifth, v - .08f, false); add(barIdx, 2.05f, third, v - .1f, false)
            }
        }
    }

    /** An 8-bar melody: motif, motif reshaped, a second motif, and a cadence. */
    private fun phrase(p: Piece, prog: IntArray, rnd: Random, sparse: Boolean): List<MN> {
        val three = p.beats == 3
        val firstBars = if (three) listOf(floatArrayOf(0f, 1f, 2f), floatArrayOf(0f, 2f), floatArrayOf(0f, 1f, 2.5f), floatArrayOf(1f, 2f))
        else listOf(floatArrayOf(0f, 1f, 2f), floatArrayOf(0f, 1.5f, 2f, 3f), floatArrayOf(0f, 2f, 3f), floatArrayOf(0f, 1f, 1.5f, 2f, 3f), floatArrayOf(0f, 3f), floatArrayOf(0f, 1f, 2f, 3f))
        val secondBars = if (three) listOf(floatArrayOf(0f), floatArrayOf(0f, 2f)) else listOf(floatArrayOf(0f), floatArrayOf(0f, 2f), floatArrayOf(0f, 3f))
        fun chord(bar: Int) = prog[bar % prog.size]
        fun snap(idx: Int, d: Int): Int {
            var best = idx; var bd = 99
            for (o in -1..2) for (c in intArrayOf(d, d + 2, d + 4)) {
                val v = c + 7 * o
                if (v in 0..10 && abs(v - idx) < bd) { bd = abs(v - idx); best = v }
            }
            return best
        }
        fun step(i: Int) = (i + intArrayOf(-2, -1, -1, 0, 1, 1, 2)[rnd.nextInt(7)]).coerceIn(0, 10)
        fun motif(bar: Int): List<Pair<Int, Pair<Float, Int>>> {
            val r1 = firstBars[rnd.nextInt(firstBars.size)]
            val r2 = secondBars[rnd.nextInt(secondBars.size)]
            var idx = snap(3 + rnd.nextInt(5), chord(bar))
            val notes = ArrayList<Pair<Int, Pair<Float, Int>>>()
            r1.forEachIndexed { i, pos -> if (i > 0) idx = step(idx); if (pos == 0f) idx = snap(idx, chord(bar)); notes += 0 to (pos to idx) }
            r2.forEachIndexed { i, pos -> idx = if (i == 0) snap(step(idx), chord(bar + 1)) else step(idx); notes += 1 to (pos to idx) }
            return notes
        }
        val res = ArrayList<MN>()
        fun put(bar: Int, pos: Float, idx: Int, vel: Float) {
            val keep = pos == 0f || rnd.nextFloat() < (if (sparse) p.density * .75f else p.density) + .25f
            if (keep) res += MN(bar, pos, idx, vel)
        }
        fun vel(pos: Float) = .46f + rnd.nextFloat() * .1f + if (pos == 0f) .05f else 0f
        val m1 = motif(0)
        m1.forEach { (bo, n) -> put(bo, n.first, n.second, vel(n.first)) }
        // Same shape over the next two chords: strong beats move to the new chord tones.
        m1.forEachIndexed { i, (bo, n) ->
            var idx = if (n.first == 0f) snap(n.second, chord(2 + bo)) else n.second
            if (i == m1.lastIndex) idx = step(idx)
            put(2 + bo, n.first, idx, vel(n.first) - .03f)
        }
        motif(4).forEach { (bo, n) -> put(4 + bo, n.first, n.second, vel(n.first)) }
        var last = 5
        m1.filter { it.first == 0 }.forEach { (_, n) ->
            last = if (n.first == 0f) snap(n.second, chord(6)) else n.second
            put(6, n.first, last, vel(n.first) - .04f)
        }
        res += MN(7, 0f, snap(last, chord(7)), .4f)
        return res
    }
}

// ==================================================================== the instruments

/**
 * One struck note: a handful of decaying partials. Piano partials are slightly stretched like real
 * strings, with the upper ones fading faster; the music box is a bright tine with a quick shimmer.
 * Oscillators are rotating phasors, so each sample costs a few multiplies instead of a sin().
 */
private class Voice(midi: Int, vel: Float, box: Boolean, sr: Int) {
    private val n: Int
    private val re: FloatArray
    private val im: FloatArray
    private val cr: FloatArray
    private val ci: FloatArray
    private val amp: FloatArray
    private val mul: FloatArray
    private var age = 0
    private val attack = (sr * if (box) .0015f else .005f).toInt().coerceAtLeast(1)
    private val maxAge = sr * 9
    var done = false
        private set

    init {
        val f = 440f * 2f.pow((midi - 69) / 12f)
        val ratios: FloatArray
        val amps: FloatArray
        val decays: FloatArray
        if (box) {
            ratios = floatArrayOf(1f, 2f, 5.4f, 8.9f)
            amps = floatArrayOf(1f, .16f, .09f, .03f)
            val base = 1.1f + f / 900f
            decays = floatArrayOf(base, base * 1.8f, base * 4f, base * 7f)
        } else {
            val bright = .45f + .5f * vel
            ratios = FloatArray(6) { val k = it + 1; k * sqrt(1f + .00035f * k * k) }
            amps = FloatArray(6) { val k = it + 1; (1f / k.toFloat().pow(1.5f)) * bright.pow(k - 1) }
            val base = .35f + f / 1100f
            decays = FloatArray(6) { base * (1f + .65f * it) }
        }
        val keep = ratios.indices.filter { f * ratios[it] < sr * .45f }
        n = keep.size
        re = FloatArray(n) { 1f }
        im = FloatArray(n)
        cr = FloatArray(n); ci = FloatArray(n); amp = FloatArray(n); mul = FloatArray(n)
        val scale = .16f * vel
        keep.forEachIndexed { j, i ->
            val w = 2.0 * PI * f * ratios[i] / sr
            cr[j] = cos(w).toFloat(); ci[j] = sin(w).toFloat()
            amp[j] = amps[i] * scale
            mul[j] = exp(-decays[i] / sr)
        }
    }

    fun next(): Float {
        var s = 0f
        for (i in 0 until n) {
            val r = re[i] * cr[i] - im[i] * ci[i]
            val m = re[i] * ci[i] + im[i] * cr[i]
            re[i] = r; im[i] = m
            s += m * amp[i]
            amp[i] *= mul[i]
        }
        age++
        if (age and 1023 == 0) {
            for (i in 0 until n) { val g = 1f / sqrt(re[i] * re[i] + im[i] * im[i]); re[i] *= g; im[i] *= g }
            if (n == 0 || amp[0] < 1.5e-4f || age > maxAge) done = true
        }
        return if (age < attack) s * age / attack else s
    }
}

/**
 * Plays the rotation: picks a piece, composes it, plays it, rests a while, picks another.
 * Synthesised on its own thread into an AudioTrack.
 */
private class MusicEngine {
    private val sr = 22050
    @Volatile private var target = 0f
    @Volatile private var running = false
    /** While a timer runs, the rests between pieces are short. */
    @Volatile var focus = false
    /** A piece to repeat instead of the shuffled rotation; -1 = shuffle. */
    @Volatile private var fixed = -1
    @Volatile private var switchNow = false
    private var thread: Thread? = null

    /** Changes the piece choice; a different choice starts right away instead of after the current piece. */
    fun choose(piece: Int) {
        if (piece == fixed) return
        fixed = piece
        switchNow = true
    }
    private var out: AudioTrack? = null

    val playing get() = running

    fun play(level: Float) {
        target = level
        if (!running) start()
    }

    /** Fades out, then stops. */
    fun fadeOut() { target = 0f }

    private fun start() {
        val min = AudioTrack.getMinBufferSize(sr, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT)
        val at = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(sr).setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(maxOf(min, 4096 * 4))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        }.getOrNull() ?: return
        out = at
        running = true
        runCatching { at.play() }
        thread = Thread({ loop(at) }, "ascend-music").apply { priority = Thread.NORM_PRIORITY; start() }
    }

    private fun loop(at: AudioTrack) {
        // A crash on this thread would take the whole app down (and switch the app lock off).
        try { render(at) } catch (t: Throwable) { android.util.Log.e("Music", "music stopped", t) }
        running = false
        runCatching { at.stop(); at.release() }
        if (out === at) out = null
    }

    private fun render(at: AudioTrack) {
        val n = 1024
        val buf = FloatArray(n)
        val rnd = Random(System.nanoTime())
        val dt = 1f / sr
        val voices = ArrayList<Voice>()
        var events: List<Ev> = emptyList()
        var evIdx = 0
        var pieceT = 0f
        var pieceLen = 0f
        var gapLeft = 2.5f
        val order = ArrayDeque<Int>()
        var lastPiece = -1
        var gain = 0f
        var lp = 0f
        val lpA = 1f - exp(-2f * PI.toFloat() * 3800f / sr)
        // Small-room Schroeder reverb.
        val combLen = intArrayOf(558, 594, 638, 678)
        val combs = Array(4) { FloatArray(combLen[it]) }
        val combIdx = IntArray(4)
        val combLp = FloatArray(4)
        val apLen = intArrayOf(278, 112)
        val aps = Array(2) { FloatArray(apLen[it]) }
        val apIdx = IntArray(2)

        while (running) {
            if (switchNow) {
                switchNow = false
                if (events.isNotEmpty() || gapLeft > .4f) { events = emptyList(); gapLeft = .4f } // let ringing notes fade naturally
            }
            for (i in 0 until n) {
                if (gapLeft > 0f) {
                    gapLeft -= dt
                    if (gapLeft <= 0f && fixed in PIECES.indices) {
                        lastPiece = fixed
                        val (ev, len) = Composer.compose(PIECES[lastPiece], rnd)
                        events = ev; evIdx = 0; pieceT = 0f; pieceLen = len
                    } else if (gapLeft <= 0f) {
                        if (order.isEmpty()) {
                            val next = PIECES.indices.shuffled(rnd).toMutableList()
                            if (next.first() == lastPiece) next.add(next.removeAt(0))
                            order.addAll(next)
                        }
                        lastPiece = order.removeFirst()
                        val (ev, len) = Composer.compose(PIECES[lastPiece], rnd)
                        events = ev; evIdx = 0; pieceT = 0f; pieceLen = len
                    }
                } else {
                    pieceT += dt
                    while (evIdx < events.size && events[evIdx].t <= pieceT) {
                        val e = events[evIdx++]
                        voices += Voice(e.midi, e.vel, e.box, sr)
                        if (voices.size > 28) voices.removeAt(0)
                    }
                    if (pieceT >= pieceLen) {
                        gapLeft = if (focus) 6f + rnd.nextFloat() * 6f else 18f + rnd.nextFloat() * 22f
                        events = emptyList()
                    }
                }
                var s = 0f
                var k = 0
                while (k < voices.size) {
                    val v = voices[k]
                    s += v.next()
                    if (v.done) voices.removeAt(k) else k++
                }
                lp += lpA * (s - lp)
                var x = lp
                var rev = 0f
                for (c in 0 until 4) {
                    val y = combs[c][combIdx[c]]
                    combLp[c] = y * .55f + combLp[c] * .45f
                    combs[c][combIdx[c]] = x + combLp[c] * .78f
                    combIdx[c] = (combIdx[c] + 1) % combLen[c]
                    rev += y
                }
                rev *= .25f
                for (c in 0 until 2) {
                    val y = aps[c][apIdx[c]]
                    val v = rev + y * .5f
                    aps[c][apIdx[c]] = v
                    rev = y - v * .5f
                    apIdx[c] = (apIdx[c] + 1) % apLen[c]
                }
                x = x * .75f + rev * .45f
                gain += (target - gain) * .00004f
                buf[i] = (x * gain).coerceIn(-1f, 1f)
            }
            at.write(buf, 0, n, AudioTrack.WRITE_BLOCKING)
            if (target == 0f && gain < .0005f) break
        }
    }
}

// ==================================================================== the app's music

/**
 * The app's music: a quiet rotation of calm piano pieces while the app is open, and (optionally)
 * focus music while a timer runs: the same rotation, the player's own file, or a Spotify /
 * YouTube link.
 */
object Music {
    private lateinit var app: Context
    private val engine = MusicEngine()
    private var file: MediaPlayer? = null
    private var fileUri: String? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val foreground = MutableStateFlow(false)
    private var wasTimer = false
    /** Set when the player's own music was already playing as the app opened: don't talk over it. */
    private var otherMusic = false

    /** Background music sits far below the sound effects. */
    private const val BG_LEVEL = .3f
    private const val TIMER_LEVEL = .7f

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        scope.launch {
            combine(TimerEngine.state, foreground, UserPrefs.bgMusic, UserPrefs.musicVolume,
                combine(UserPrefs.timerSource, UserPrefs.timerTrack) { a, b -> a to b }) { t, fg, bg, vol, _ ->
                val timer = (t.pomodoro.running && t.pomodoro.phase == PomoPhase.FOCUS) || t.countdown.running || t.stopwatch.running
                Triple(timer, fg && bg, vol)
            }.collect { (timer, bg, vol) -> runCatching { update(timer, bg, vol) } }
        }
    }

    fun setForeground(fg: Boolean) {
        if (fg && !foreground.value) {
            otherMusic = runCatching { app.getSystemService(AudioManager::class.java).isMusicActive }.getOrDefault(false) && !engine.playing
        }
        foreground.value = fg
    }

    private var last = Triple(false, false, .5f)
    private var previewJob: kotlinx.coroutines.Job? = null

    /** Lets the Timers screen audition a piece for a few seconds, then goes back to normal. */
    fun preview(index: Int) {
        if (!::app.isInitialized) return
        previewJob?.cancel()
        engine.choose(index)
        engine.play(BG_LEVEL * 1.8f * UserPrefs.musicVolume.value.coerceAtLeast(.3f))
        previewJob = scope.launch {
            kotlinx.coroutines.delay(10_000)
            previewJob = null
            val (timer, bg, vol) = last
            wasTimer = timer // a preview must not count as a timer starting
            runCatching { update(timer, bg, vol) }
        }
    }

    private fun update(timer: Boolean, bg: Boolean, vol: Float) {
        last = Triple(timer, bg, vol)
        if (previewJob != null) return
        val source = UserPrefs.timerSource.value
        val starting = timer && !wasTimer
        wasTimer = timer
        if (timer && source != MusicSource.OFF) {
            when (source) {
                MusicSource.BUILT_IN -> { stopFile(); engine.focus = true; engine.choose(UserPrefs.timerTrack.value); engine.play(TIMER_LEVEL * vol) }
                MusicSource.FILE -> { engine.fadeOut(); playFile(vol) }
                MusicSource.SPOTIFY, MusicSource.YOUTUBE -> {
                    engine.fadeOut(); stopFile()
                    if (starting) openLink(source)
                }
                MusicSource.OFF -> {}
            }
            return
        }
        stopFile()
        engine.focus = false
        engine.choose(-1) // the app's background music always cycles
        if (bg && !otherMusic && vol > 0f) engine.play(BG_LEVEL * vol) else engine.fadeOut()
    }

    private fun playFile(vol: Float) {
        val uri = UserPrefs.timerFile.value?.first ?: return
        if (file != null && fileUri == uri) { file?.setVolume(TIMER_LEVEL * vol, TIMER_LEVEL * vol); return }
        stopFile()
        file = runCatching {
            MediaPlayer().apply {
                setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                setDataSource(app, Uri.parse(uri))
                isLooping = true
                setVolume(TIMER_LEVEL * vol, TIMER_LEVEL * vol)
                prepare()
                start()
            }
        }.getOrNull()
        fileUri = uri
    }

    private fun stopFile() {
        file?.runCatching { stop(); release() }
        file = null
        fileUri = null
    }

    private fun openLink(source: MusicSource) {
        val link = if (source == MusicSource.SPOTIFY) UserPrefs.spotifyLink.value else UserPrefs.youtubeLink.value
        val uri = when {
            link.isNotBlank() -> Uri.parse(link)
            source == MusicSource.SPOTIFY -> Uri.parse("spotify:")
            else -> Uri.parse("https://www.youtube.com/results?search_query=focus+music")
        }
        try {
            app.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
            if (source == MusicSource.SPOTIFY) runCatching {
                app.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://open.spotify.com")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        } catch (_: Exception) {}
    }
}
