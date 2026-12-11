package com.example.producitivityapp.prefs

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Where timer music comes from. */
enum class MusicSource(val label: String) {
    OFF("Off"),
    BUILT_IN("Built-in"),
    FILE("My file"),
    SPOTIFY("Spotify"),
    YOUTUBE("YouTube"),
}

/** App-wide settings that more than one screen or service needs. */
object UserPrefs {
    private lateinit var p: SharedPreferences

    private fun bool(key: String, def: Boolean) = MutableStateFlow(def).also { flows[key] = it to def }
    private val flows = HashMap<String, Pair<MutableStateFlow<Boolean>, Boolean>>()

    private val _weekStart = MutableStateFlow(1)
    /** ISO weekday the week starts on (1 = Monday … 7 = Sunday). */
    val weekStart: StateFlow<Int> = _weekStart

    private val _focusLock = bool("focusLock", false)
    val focusLock: StateFlow<Boolean> = _focusLock

    private val _cleanHours = bool("cleanHours", true)
    val cleanHours: StateFlow<Boolean> = _cleanHours

    /** 23:00–05:00: the screen dims, the System suggests sleep, social passes burn 2×. */
    private val _darkHours = bool("darkHours", true)
    val darkHours: StateFlow<Boolean> = _darkHours

    /** During a focus session YouTube stays usable for study (Shorts are still blocked). */
    private val _studyYouTube = bool("studyYouTube", true)
    val studyYouTube: StateFlow<Boolean> = _studyYouTube

    /** Block YouTube Shorts and Instagram Reels at all times, not just while focusing. */
    private val _blockShortsAlways = bool("blockShortsAlways", false)
    val blockShortsAlways: StateFlow<Boolean> = _blockShortsAlways

    /** Full cinematics for everything, or quick banners for routine rewards. */
    private val _fullCinematics = bool("fullCinematics", true)
    val fullCinematics: StateFlow<Boolean> = _fullCinematics

    /** Show times as 2:30 PM instead of 14:30. */
    private val _clock12h = bool("clock12h", false)
    val clock12h: StateFlow<Boolean> = _clock12h

    /** Block adult websites in browsers (needs the lock service). */
    private val _blockAdult = bool("blockAdult", false)
    val blockAdult: StateFlow<Boolean> = _blockAdult

    /** The end-of-day "how did today feel?" check-in. */
    private val _checkIn = bool("checkIn", true)
    val checkIn: StateFlow<Boolean> = _checkIn

    private val _bgMusic = bool("bgMusic", true)
    val bgMusic: StateFlow<Boolean> = _bgMusic

    private val _musicVolume = MutableStateFlow(.5f)
    /** Music volume, 0..1 (the music itself is mixed very quietly). */
    val musicVolume: StateFlow<Float> = _musicVolume


    private val _timerSource = MutableStateFlow(MusicSource.OFF)
    val timerSource: StateFlow<MusicSource> = _timerSource
    /** Built-in piece for timers; -1 shuffles them all. */
    private val _timerTrack = MutableStateFlow(-1)
    val timerTrack: StateFlow<Int> = _timerTrack


    /** Picked audio file (content URI) and display name. */
    private val _timerFile = MutableStateFlow<Pair<String, String>?>(null)
    val timerFile: StateFlow<Pair<String, String>?> = _timerFile

    /** Spotify / YouTube link to open when a timer starts. */
    private val _spotifyLink = MutableStateFlow("")
    val spotifyLink: StateFlow<String> = _spotifyLink
    private val _youtubeLink = MutableStateFlow("")
    val youtubeLink: StateFlow<String> = _youtubeLink

    fun init(context: Context) {
        if (::p.isInitialized) return
        p = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)
        _weekStart.value = p.getInt("weekStart", 1).coerceIn(1, 7)
        flows.forEach { (key, v) -> v.first.value = p.getBoolean(key, v.second) }
        _musicVolume.value = p.getFloat("musicVolume", .5f)
        _timerSource.value = runCatching { MusicSource.valueOf(p.getString("timerSource", "OFF")!!) }.getOrDefault(MusicSource.OFF)
        _timerTrack.value = p.getInt("timerPiece", -1)
        _timerFile.value = p.getString("timerFile", null)?.let { it to p.getString("timerFileName", "Audio file").orEmpty() }
        _spotifyLink.value = p.getString("spotifyLink", "").orEmpty()
        _youtubeLink.value = p.getString("youtubeLink", "").orEmpty()
        com.example.producitivityapp.ui.theme.ThemeState.chosen = com.example.producitivityapp.ui.theme.AppTheme.entries.find { it.name == p.getString("theme", "SYSTEM") }
            ?: com.example.producitivityapp.ui.theme.AppTheme.SYSTEM
        com.example.producitivityapp.ui.theme.ThemeState.backdrop = p.getBoolean("themeBackdrop", true)
    }

    fun setTheme(t: com.example.producitivityapp.ui.theme.AppTheme) {
        com.example.producitivityapp.ui.theme.ThemeState.chosen = t
        if (::p.isInitialized) p.edit().putString("theme", t.name).apply()
    }

    fun setThemeBackdrop(on: Boolean) {
        com.example.producitivityapp.ui.theme.ThemeState.backdrop = on
        if (::p.isInitialized) p.edit().putBoolean("themeBackdrop", on).apply()
    }

    private fun setBool(key: String, on: Boolean) {
        flows[key]?.first?.value = on
        p.edit().putBoolean(key, on).apply()
    }

    fun setWeekStart(day: Int) {
        _weekStart.value = day.coerceIn(1, 7)
        p.edit().putInt("weekStart", _weekStart.value).apply()
    }

    fun setFocusLock(on: Boolean) = setBool("focusLock", on)
    fun setDarkHours(on: Boolean) = setBool("darkHours", on)
    fun setStudyYouTube(on: Boolean) = setBool("studyYouTube", on)
    fun setBlockShortsAlways(on: Boolean) = setBool("blockShortsAlways", on)
    fun setFullCinematics(on: Boolean) = setBool("fullCinematics", on)
    fun setBgMusic(on: Boolean) = setBool("bgMusic", on)
    fun setClock12h(on: Boolean) = setBool("clock12h", on)
    fun setCheckIn(on: Boolean) = setBool("checkIn", on)
    fun setBlockAdult(on: Boolean) = setBool("blockAdult", on)

    /** A time of day (minutes after midnight) in the player's chosen clock: "14:30" or "2:30 PM". */
    fun clock(min: Int): String {
        val h = (min / 60) % 24
        val m = min % 60
        if (!_clock12h.value) return if (min >= 24 * 60) "24:00" else "%02d:%02d".format(h, m)
        val h12 = if (h % 12 == 0) 12 else h % 12
        return "%d:%02d %s".format(h12, m, if (h < 12) "AM" else "PM")
    }

    fun setCleanHours(on: Boolean) {
        _cleanHours.value = on
        // Start counting from now, so switching it on doesn't pay for hours before.
        p.edit().putBoolean("cleanHours", on).putLong("lastCleanCheck", 0).apply()
    }

    fun setMusicVolume(v: Float) {
        _musicVolume.value = v.coerceIn(0f, 1f)
        p.edit().putFloat("musicVolume", _musicVolume.value).apply()
    }

    fun setTimerTrack(i: Int) { _timerTrack.value = i; p.edit().putInt("timerPiece", i).apply() }
    fun setTimerSource(s: MusicSource) { _timerSource.value = s; p.edit().putString("timerSource", s.name).apply() }
    fun setTimerFile(uri: String, name: String) {
        _timerFile.value = uri to name
        p.edit().putString("timerFile", uri).putString("timerFileName", name).apply()
    }
    fun setSpotifyLink(s: String) { _spotifyLink.value = s.trim(); p.edit().putString("spotifyLink", s.trim()).apply() }
    fun setYoutubeLink(s: String) { _youtubeLink.value = s.trim(); p.edit().putString("youtubeLink", s.trim()).apply() }

    /** Hour-aligned time up to which clean hours have been paid (0 = start counting now). */
    var lastCleanCheck: Long
        get() = p.getLong("lastCleanCheck", 0)
        set(v) = p.edit().putLong("lastCleanCheck", v).apply()

    /** Epoch day of the week start whose report was last handled (0 = never). */
    var lastReportWeek: Long
        get() = p.getLong("lastReportWeek", 0)
        set(v) = p.edit().putLong("lastReportWeek", v).apply()

    /** Version of the guided tour the player has seen (0 = never). */
    var tourSeen: Int
        get() = p.getInt("tourSeen", 0)
        set(v) = p.edit().putInt("tourSeen", v).apply()

    /** The Shadow Army guide has been shown (first visit to the realm after awakening). */
    var armyGuideSeen: Boolean
        get() = p.getBoolean("armyGuideSeen", false)
        set(v) = p.edit().putBoolean("armyGuideSeen", v).apply()

    /** Epoch day the "time to sleep" message was last shown. */
    var sleepNudgeDay: Long
        get() = p.getLong("sleepNudgeDay", 0)
        set(v) = p.edit().putLong("sleepNudgeDay", v).apply()
}
