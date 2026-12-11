package com.example.producitivityapp

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.producitivityapp.data.Difficulty
import com.example.producitivityapp.data.GameLogic
import com.example.producitivityapp.data.GameState
import com.example.producitivityapp.data.Quest
import com.example.producitivityapp.data.Quotes
import com.example.producitivityapp.data.RaidMode
import com.example.producitivityapp.data.Stat
import com.example.producitivityapp.data.Storage
import com.example.producitivityapp.data.Suggestion
import com.example.producitivityapp.data.Suggestions
import com.example.producitivityapp.data.SystemMessage
import com.example.producitivityapp.data.CleanHours
import com.example.producitivityapp.data.GuardedApp
import com.example.producitivityapp.data.Habit
import com.example.producitivityapp.data.HabitLogic
import com.example.producitivityapp.data.WeekReport
import com.example.producitivityapp.prefs.UserPrefs
import com.example.producitivityapp.guard.AppGuard
import com.example.producitivityapp.nudge.QuestNudges
import com.example.producitivityapp.timer.PomoPhase
import com.example.producitivityapp.timer.TimerEngine
import com.example.producitivityapp.timer.TimerEvent
import kotlinx.coroutines.launch
import java.time.LocalDate

class GameViewModel(app: Application) : AndroidViewModel(app) {
    private val storage = Storage(app)
    private val settings = app.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var state by mutableStateOf(storage.load())
        private set

    /** Queue of System cinematics; the UI plays the first one, then calls [dismissMessage]. */
    val messages = mutableStateListOf<SystemMessage>()

    /** Bumps on every dismissal so identical consecutive messages still replay their animation. */
    var messageSerial by mutableIntStateOf(0)
        private set

    /** Tab the UI should jump to (e.g. after entering a raid, or from a notification). */
    var requestedTab by mutableStateOf<String?>(null)

    /** Clock the Timers tab should show after entering a raid. */
    var requestedTimerMode by mutableStateOf<RaidMode?>(null)

    var quotesEnabled by mutableStateOf(settings.getBoolean("quotes", true))
        private set

    // Suggested quests: stable for the day, rerollable, accepted ones drop out.
    private var reroll by mutableIntStateOf(0)
    private val acceptedToday = mutableStateListOf<String>()

    val suggestions: List<Suggestion>
        get() = Suggestions.pick(today(), reroll, 3, acceptedToday.toSet() + state.quests.map { it.title })

    init {
        val returning = state.player != null
        // Older saves: the built-in snack / lazy morning get their stat cost (once).
        if (returning && !settings.getBoolean("penaltiesMigrated", false)) {
            settings.edit().putBoolean("penaltiesMigrated", true).apply()
            update(GameLogic.addDefaultPenalties(state))
        }
        checkDay()
        // A notification button changed the save (habit done / muted): pick it up.
        viewModelScope.launch {
            var first = true
            Storage.externalChanges.collect { if (!first) state = storage.load(); first = false }
        }
        // Every launch after the first: a message from the System, before anything else.
        if (returning && quotesEnabled) messages.add(0, SystemMessage.DailyQuote(Quotes.random()))
        if (returning) maybeWeeklyReport()
        if (returning) maybeArmyWeek()
        com.example.producitivityapp.fx.ShadowSound.update(state.army)

        viewModelScope.launch {
            TimerEngine.state.collect { s ->
                if (s.pendingFocus > 0 && state.player != null) {
                    val (sessions, next) = TimerEngine.consumeFocusRewards()
                    val stat = s.raid?.takeIf { it.mode == RaidMode.POMODORO.name }?.stat
                        ?.let { runCatching { Stat.valueOf(it) }.getOrNull() } ?: Stat.INT
                    apply(GameLogic.focusReward(state, sessions, stat, next))
                }
            }
        }
        viewModelScope.launch {
            TimerEngine.events.collect { e ->
                if (!TimerEngine.appInForeground) return@collect
                messages += when (e) {
                    TimerEvent.CountdownDone -> {
                        val raid = TimerEngine.state.value.raid?.takeIf { it.mode == RaidMode.TIMER.name }
                        SystemMessage.TimerAlert(
                            "Time's up",
                            raid?.let { "Raid time over for \"${it.title}\". Clear the dungeon on the Timers tab." } ?: "Your timer has finished.",
                        )
                    }
                    is TimerEvent.BreakOver -> SystemMessage.TimerAlert("Break over", "Return to the dungeon. Focus for ${e.focusMinutes} min.")
                }
            }
        }
    }

    private fun today() = LocalDate.now().toEpochDay()

    private fun update(newState: GameState, newMessages: List<SystemMessage> = emptyList()) {
        var stamped = GameLogic.stampRank(newState)
        // The first sprout draws the first raid (and with it, perhaps, the army).
        val (raided, raidMsgs) = com.example.producitivityapp.data.SanctuaryLogic.firstRaid(stamped, today())
        stamped = raided
        // Level-ups raise max mana, and the army awakens the moment its requirements are met.
        var armyMsgs = raidMsgs
        stamped.player?.let { p ->
            val (army, m) = com.example.producitivityapp.data.ShadowLogic.sync(stamped.army, p)
            stamped = stamped.copy(army = army)
            armyMsgs = armyMsgs + m
        }
        state = stamped
        com.example.producitivityapp.fx.ShadowSound.update(stamped.army)
        // The awakening plays before any extraction it makes possible.
        val all = newMessages + armyMsgs
        val awakened = all.filterIsInstance<SystemMessage.ArmyAwakened>()
        messages += all.filterNot { it is SystemMessage.ArmyAwakened }.let { rest ->
            if (awakened.isEmpty()) rest
            else {
                val i = rest.indexOfFirst { it is SystemMessage.Extraction }.let { if (it < 0) rest.size else it }
                rest.take(i) + SystemMessage.ArmyAwakened + rest.drop(i)
            }
        }
        storage.save(stamped)
    }

    // ---------------------------------------------------------------- shadow army

    /** The Shadow Realm overlay is open. */
    var showRealm by mutableStateOf(false)

    /** One ARISE attempt on a pending shadow. */
    fun extract(offerId: Long, bonus: Int = 0): com.example.producitivityapp.data.ExtractResult {
        val p = state.player ?: return com.example.producitivityapp.data.ExtractResult.Lost
        val roll = devRoll ?: kotlin.random.Random.nextFloat()
        val (army, result, msgs) = com.example.producitivityapp.data.ShadowLogic.attempt(state.army, p, offerId, roll, today(), bonus)
        update(state.copy(army = army), msgs)
        return result
    }

    fun dismissOffer(offerId: Long) = update(state.copy(army = com.example.producitivityapp.data.ShadowLogic.dismissOffer(state.army, offerId)))

    /** Opens the ARISE scene for a shadow still waiting in the realm. */
    fun openOffer(offerId: Long) {
        if (messages.any { it is SystemMessage.Extraction && it.offerId == offerId }) return
        messages.add(0, SystemMessage.Extraction(offerId))
        messageSerial++
    }

    fun setGuard(habitId: Long, shadowId: Long) = update(com.example.producitivityapp.data.SanctuaryLogic.setGuard(state, habitId, shadowId))
    fun setSpecies(habitId: Long, species: com.example.producitivityapp.data.Species?) = update(com.example.producitivityapp.data.SanctuaryLogic.setSpecies(state, habitId, species))
    var showSanctuary by mutableStateOf(false)

    fun healShadow(id: Long) = update(state.copy(army = com.example.producitivityapp.data.ShadowLogic.heal(state.army, id)))
    fun releaseShadow(id: Long) = update(state.copy(army = com.example.producitivityapp.data.ShadowLogic.release(state.army, id)))
    fun renameShadow(id: Long, title: String) = update(state.copy(army = com.example.producitivityapp.data.ShadowLogic.rename(state.army, id, title)))
    /** A battle the player fought themselves: apply what their guards spared. */
    fun commandedBattle(m: SystemMessage.ShadowBattle, perfect: Int, strikes: Int) {
        val s = com.example.producitivityapp.data.ShadowLogic.spared(m, perfect, strikes)
        if (s.healed.isNotEmpty() || s.saved != null) update(state.copy(army = com.example.producitivityapp.data.ShadowLogic.applySpared(state.army, s)))
    }

    fun reviveShadow(index: Int) {
        val before = state.army
        val after = com.example.producitivityapp.data.ShadowLogic.revive(before, index, state.habits)
        if (after == before) return
        val back = after.shadows.last()
        apply(GameLogic.Result(state.copy(army = after), listOf(SystemMessage.ShadowRevived(back.snap, before.mana - after.mana))))
    }
    fun buyManaCrystal() = apply(GameLogic.buyManaCrystal(state))
    fun borrow(amount: Int) = apply(com.example.producitivityapp.data.Devil.borrow(state, amount))
    fun repay(amount: Int) = apply(com.example.producitivityapp.data.Devil.repay(state, amount))
    fun buyMarket(item: com.example.producitivityapp.data.MarketItem) = apply(GameLogic.buyMarket(state, item))

    // ---------------------------------------------------------------- developer panel (debug builds only)

    /** Only builds installed from Android Studio (debuggable) have the developer panel. */
    val devAvailable = (app.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0

    var showDev by mutableStateOf(false)

    /** Forces extraction rolls: 0 = always succeed, .99 = always fail, null = normal odds. */
    var devRoll by mutableStateOf<Float?>(null)

    fun openDev() { if (devAvailable) showDev = true }

    /** Called before the first test change: the real save is kept aside (see Backup). */
    fun beginTest() {
        if (com.example.producitivityapp.data.Backup.testing(getApplication())) return
        storage.save(state)
        com.example.producitivityapp.data.Backup.beginTest(getApplication())
    }

    /** Applies a dev change through the normal save path (army sync, rank stamp, messages). */
    fun dev(change: (GameState) -> GameState) { beginTest(); update(change(state)) }
    fun devResult(change: (GameState) -> GameLogic.Result) { beginTest(); apply(change(state)) }

    fun devSpawnOffer(source: com.example.producitivityapp.data.ShadowSource, stat: Stat) {
        beginTest()
        val (s, id) = com.example.producitivityapp.data.DevTools.spawnOffer(state, source, stat)
        update(s)
        messages += SystemMessage.Extraction(id)
    }

    fun devEndDay() { beginTest(); apply(com.example.producitivityapp.data.DevTools.endDay(state, UserPrefs.weekStart.value)) }

    /** Runs a new week now: last week's report, the weekly boss and the army review. */
    fun devNewWeek() {
        val p = state.player ?: return
        beginTest()
        val ws = HabitLogic.weekStartOf(today(), UserPrefs.weekStart.value)
        messages += SystemMessage.WeeklyReport(buildReport(ws - 7))
        val (army, msgs) = com.example.producitivityapp.data.ShadowLogic.weekly(state.army, p, kotlin.random.Random(System.nanoTime()), today())
        update(state.copy(army = army), msgs)
    }

    fun devPlay(m: SystemMessage) { messages += m }

    /** A check-in forced open from the developer panel (shown even if the setting is off). */
    var devCheckIn by mutableStateOf<com.example.producitivityapp.data.CheckInPrompt?>(null)

    /** App icon preview from the developer panel (null = follow the real rank). */
    var devIconRank by mutableStateOf<com.example.producitivityapp.data.Rank?>(null)

    /** A battle replay with no consequences: the army is untouched. */
    fun devWatchBattle(weekly: Boolean) {
        val p = state.player ?: return
        com.example.producitivityapp.data.ShadowLogic.battle(state.army, p, 1, weekly, kotlin.random.Random(System.nanoTime()), today()).second?.let { messages += it }
    }

    /** Sets up a sample scheme on [courseId] (or a new "DEV 101" course if null). */
    fun devSampleExams(courseId: Long?) {
        beginTest()
        val id = courseId ?: com.example.producitivityapp.schedule.ScheduleRepo.newCourseId().also { nid ->
            com.example.producitivityapp.schedule.ScheduleRepo.upsertCourse(
                com.example.producitivityapp.schedule.Course(nid, "DEV 101", "Sample course", 0xFFA77BFF, startDay = today()),
            )
        }
        editEvals { com.example.producitivityapp.data.DevTools.sampleEvals(it, id, today()) }
    }

    /** When the app goes to the background: refresh the automatic copy in Downloads/Ascend. */
    fun autoBackup() {
        if (state.player == null) return
        val ctx = getApplication<Application>()
        Thread { runCatching { com.example.producitivityapp.data.Backup.autoSave(ctx) } }.start()
    }

    /** A new week: the weekly boss and the army review (once). */
    private fun maybeArmyWeek() {
        val p = state.player ?: return
        if (!state.army.unlocked) return
        val ws = HabitLogic.weekStartOf(today(), UserPrefs.weekStart.value)
        val last = settings.getLong("armyWeek", 0)
        if (last == 0L) { settings.edit().putLong("armyWeek", ws).apply(); return }
        if (ws <= last) return
        settings.edit().putLong("armyWeek", ws).apply()
        val (army, msgs) = com.example.producitivityapp.data.ShadowLogic.weekly(state.army, p, kotlin.random.Random(ws), today())
        update(state.copy(army = army), msgs)
    }

    private fun apply(result: GameLogic.Result) = update(result.state, result.messages)

    /** Scenes for what was finished from the widget or a notification while the app was closed. */
    private fun drainInbox() {
        val missed = com.example.producitivityapp.data.QuickActions.drain(getApplication())
        if (missed.isEmpty()) return
        val (awakened, rest) = missed.partition { it is SystemMessage.ArmyAwakened }
        messages += awakened + rest
    }

    fun checkDay() {
        drainInbox()
        if (state.player != null && state.lastResetDay >= today()) { syncStudy(); return }
        apply(GameLogic.rollover(state, today(), UserPrefs.weekStart.value))
        syncStudy()
    }

    // ---------------------------------------------------------------- evaluations: study dungeons

    /** Minutes the planner may use on [day]: the daily study time, a little less on heavy class days. */
    fun studyCapacity(day: Long, book: com.example.producitivityapp.evals.EvalBook = com.example.producitivityapp.evals.EvalRepo.book.value): Int {
        val classes = com.example.producitivityapp.schedule.ScheduleLogic.occurrencesOn(com.example.producitivityapp.schedule.ScheduleRepo.all.value, day)
            .filter { it.event.courseId != null }.sumOf { it.event.duration }
        return (book.dailyMinutes - classes / 4).coerceAtLeast(45)
    }

    fun studyPlan(book: com.example.producitivityapp.evals.EvalBook = com.example.producitivityapp.evals.EvalRepo.book.value): com.example.producitivityapp.evals.StudyPlan {
        val names = com.example.producitivityapp.schedule.ScheduleRepo.courses.value.associate { it.id to it.displayName }
        return com.example.producitivityapp.evals.EvalLogic.plan(book, today(), { names[it] ?: "Course" }, { studyCapacity(it, book) })
    }

    /** Today's planned study sessions become dungeons (once each). */
    fun syncStudy() {
        if (state.player == null) return
        val book = com.example.producitivityapp.evals.EvalRepo.book.value
        if (book.evals.isEmpty() && book.dungeons.isEmpty()) return
        val (s, b) = com.example.producitivityapp.evals.EvalLogic.syncDungeons(state, book, studyPlan(book), today())
        if (b != book) com.example.producitivityapp.evals.EvalRepo.update { b }
        if (s != state) update(s)
    }

    /** Edits the evaluation book, then refreshes today's study dungeons. */
    fun editEvals(change: (com.example.producitivityapp.evals.EvalBook) -> com.example.producitivityapp.evals.EvalBook) {
        com.example.producitivityapp.evals.EvalRepo.update(change)
        syncStudy()
    }

    private fun studyDone(questId: Long, undo: Boolean) {
        val key = com.example.producitivityapp.evals.EvalRepo.book.value.dungeons[questId] ?: return
        com.example.producitivityapp.evals.EvalRepo.update { com.example.producitivityapp.evals.EvalLogic.onSessionDone(it, key, today(), undo) }
    }

    fun awaken(name: String, avatar: String = "preset:0") = update(GameLogic.setAvatar(GameLogic.awaken(name, today()), avatar))

    /** Raid (clear) a dungeon right now. */
    fun raid(id: Long, focused: Boolean = false) {
        val wasOpen = state.quests.find { it.id == id }?.done == false
        apply(GameLogic.completeQuest(state, id, focused))
        if (wasOpen) studyDone(id, undo = false)
        if (TimerEngine.state.value.raid?.questId == id) TimerEngine.unlinkQuest()
    }

    /** A one-tap clear from the Today page: a short banner instead of the full scene. */
    fun finish(id: Long) {
        val wasOpen = state.quests.find { it.id == id }?.done == false
        val r = GameLogic.completeQuest(state, id)
        update(r.state, r.messages.map { if (it is SystemMessage.QuestCleared) it.copy(quick = true) else it })
        if (wasOpen) studyDone(id, undo = false)
        if (TimerEngine.state.value.raid?.questId == id) TimerEngine.unlinkQuest()
    }

    /** Tap on the Today page: finish something, or take it back. */
    fun tapToday(item: com.example.producitivityapp.data.TodayItem) {
        when {
            item.isHabit -> state.habits.find { it.id == item.id }?.let { h -> toggleHabit(h.id, today(), lite = item.done && today() in h.lite) }
            item.done -> revertRaid(item.id)
            else -> finish(item.id)
        }
    }

    /** Enter a dungeon with a clock: plays the gate cinematic, then starts the chosen clock. */
    fun enterRaid(q: Quest, mode: RaidMode, minutes: Int) {
        messages += SystemMessage.RaidEntry(q.id, q.title, q.difficulty, mode, minutes)
    }

    fun clearLinkedDungeon() {
        TimerEngine.state.value.raid?.questId?.let { raid(it, focused = true) }
    }

    fun allocate(stat: Stat) = update(GameLogic.allocate(state, stat))

    fun addQuest(title: String, stat: Stat, difficulty: Difficulty, daily: Boolean) =
        update(GameLogic.addQuest(state, title, stat, difficulty, daily))

    fun acceptSuggestion(s: Suggestion) {
        acceptedToday += s.title
        update(GameLogic.addQuest(state, s.title, s.stat, s.difficulty, daily = false))
    }

    /** Accepts a suggestion after the player customised it. */
    fun acceptSuggestionEdited(s: Suggestion, title: String, stat: Stat, difficulty: Difficulty, daily: Boolean) {
        acceptedToday += s.title
        update(GameLogic.addQuest(state, title, stat, difficulty, daily))
    }

    // ---------------------------------------------------------------- habits

    fun addHabit(h: Habit) = update(GameLogic.addHabit(state, h.copy(createdDay = today())))
    fun editHabit(h: Habit) = update(GameLogic.editHabit(state, h))
    fun deleteHabit(id: Long) {
        val bound = state.army.shadows.filter { it.habitId == id }.map { it.snap }
        update(GameLogic.deleteHabit(state, id), if (bound.isEmpty()) emptyList() else listOf(SystemMessage.ShadowsFaded(bound, laidToRest = true)))
    }
    fun toggleHabit(id: Long, day: Long, lite: Boolean = false) =
        apply(GameLogic.toggleHabit(state, id, day, UserPrefs.weekStart.value, lite))
    fun raiseIntensity(id: Long) = apply(GameLogic.raiseIntensity(state, id))

    // ---------------------------------------------------------------- dungeons: snooze + quick add

    /** Swipe left: the gate disappears until tomorrow. */
    fun snoozeQuest(id: Long) = update(GameLogic.snoozeQuest(state, id, today() + 1))
    fun wakeQuest(id: Long) = update(GameLogic.snoozeQuest(state, id, 0))

    /** Late at night (dark hours on): one gentle "go to sleep" message per night. */
    fun darkHoursCheck() {
        if (state.player == null || !UserPrefs.darkHours.value) return
        val now = java.time.LocalTime.now()
        if (!com.example.producitivityapp.data.DarkHours.isDark(now.hour)) return
        // A night belongs to the day it started on.
        val night = if (now.hour < com.example.producitivityapp.data.DarkHours.END) today() - 1 else today()
        if (UserPrefs.sleepNudgeDay == night) return
        UserPrefs.sleepNudgeDay = night
        messages += SystemMessage.TimerAlert(
            "Dark hours",
            "It's late, hunter. Rest is training too: sleep restores VIT. Until 05:00, social-app passes burn twice as fast.",
        )
    }

    /** "gym tomorrow 6pm B rank STR": a dungeon, plus a calendar event if a time was given. */
    fun quickAdd(p: com.example.producitivityapp.data.QuickAdd.Parsed) {
        if (p.title.isBlank()) return
        // The secret word opens the Shadow Realm instead of making a dungeon.
        if (p.title.trim().trimEnd('!', '.').equals("arise", ignoreCase = true)) { showRealm = true; return }
        // Debug builds: "dev" opens the developer panel.
        if (devAvailable && p.title.trim().equals("dev", ignoreCase = true)) { openDev(); return }
        // "note: buy milk" goes to the notes instead.
        com.example.producitivityapp.data.QuickAdd.noteText(p.raw)?.let { body ->
            com.example.producitivityapp.data.NotesRepo.upsert(com.example.producitivityapp.data.Note(com.example.producitivityapp.data.NotesRepo.newId(), "", body))
            android.widget.Toast.makeText(getApplication(), "Note saved", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        val questId = state.nextId
        update(GameLogic.addQuest(state, p.title, p.stat, p.difficulty, p.daily, snoozedUntil = p.day ?: 0))
        p.minute?.let { m ->
            val kind = when (p.stat) {
                Stat.STR, Stat.AGI -> "WORKOUT"
                Stat.INT -> "STUDY"
                Stat.VIT -> "HEALTH"
                Stat.SEN -> "PERSONAL"
            }
            com.example.producitivityapp.schedule.ScheduleRepo.upsert(
                com.example.producitivityapp.schedule.ScheduleEvent(
                    id = com.example.producitivityapp.schedule.ScheduleRepo.newId(), title = p.title, type = kind,
                    date = p.day ?: today(), startMin = m, endMin = (m + 60).coerceAtMost(24 * 60),
                    repeat = if (p.daily) com.example.producitivityapp.schedule.Repeat.DAILY else com.example.producitivityapp.schedule.Repeat.ONCE,
                    // An alarm rings on top of the usual quiet reminder, unless they'd come at the same moment.
                    reminders = if (p.alarm) (if (p.alarmBefore == 10) emptyList() else listOf(com.example.producitivityapp.schedule.Reminder(10))) +
                        com.example.producitivityapp.schedule.Reminder(p.alarmBefore, alarm = true)
                    else listOf(com.example.producitivityapp.schedule.Reminder(10)),
                    questId = questId,
                )
            )
        }
    }

    // ---------------------------------------------------------------- vacation

    fun startVacation(from: Long, to: Long, pauseClasses: Boolean) =
        apply(GameLogic.startVacation(state, from, to, pauseClasses))

    fun endVacation() = update(GameLogic.endVacation(state, today()))

    // ---------------------------------------------------------------- clean hours

    /** Pays gold for whole waking hours since the last check in which no social app was opened. */
    fun collectCleanHours() {
        if (state.player == null || !UserPrefs.cleanHours.value) return
        // No farming gold while away: vacation hours aren't paid (and aren't owed later).
        if (state.onVacation(today())) { UserPrefs.lastCleanCheck = CleanHours.hourStart(System.currentTimeMillis(), java.time.ZoneId.systemDefault()); return }
        val zone = java.time.ZoneId.systemDefault()
        val nowHour = CleanHours.hourStart(System.currentTimeMillis(), zone)
        val last = UserPrefs.lastCleanCheck
        if (last == 0L || last > nowHour) { UserPrefs.lastCleanCheck = nowHour; return }
        if (nowHour <= last) return
        val intervals = AppGuard.foregroundIntervals(last, nowHour) ?: return // no way to know yet
        UserPrefs.lastCleanCheck = nowHour
        val hours = CleanHours.count(intervals, last, nowHour, zone)
        if (hours > 0) apply(GameLogic.cleanHoursReward(state, hours))
    }

    // ---------------------------------------------------------------- weekly report

    private fun buildReport(weekStartDay: Long): WeekReport {
        val zone = java.time.ZoneId.systemDefault()
        fun millis(day: Long) = LocalDate.ofEpochDay(day).atStartOfDay(zone).toInstant().toEpochMilli()
        fun minutes(from: Long) = GuardedApp.entries.mapNotNull { a ->
            AppGuard.usageMinutes(a, millis(from), millis(from + 7))?.takeIf { it > 0 }?.let { a to it }
        }.toMap()
        return GameLogic.weekReport(state, weekStartDay, minutes(weekStartDay), minutes(weekStartDay - 7))
    }

    /** At the start of a new week, report on the week that just ended (once). */
    private fun maybeWeeklyReport() {
        val ws = HabitLogic.weekStartOf(today(), UserPrefs.weekStart.value)
        val last = UserPrefs.lastReportWeek
        if (last == 0L) { UserPrefs.lastReportWeek = ws; return }
        if (ws <= last) return
        UserPrefs.lastReportWeek = ws
        val report = buildReport(ws - 7)
        if (report.xp > 0 || report.quests > 0 || report.habitsDue > 0) messages += SystemMessage.WeeklyReport(report)
    }

    /** Settings → "Show last week's report". */
    fun showWeeklyReport(thisWeek: Boolean = false) {
        val ws = HabitLogic.weekStartOf(today(), UserPrefs.weekStart.value)
        messages += SystemMessage.WeeklyReport(buildReport(if (thisWeek) ws else ws - 7))
    }

    fun rerollSuggestions() {
        reroll++
    }

    fun editQuest(id: Long, title: String, stat: Stat, difficulty: Difficulty, daily: Boolean) =
        update(GameLogic.editQuest(state, id, title, stat, difficulty, daily))

    fun revertRaid(id: Long) {
        val wasDone = state.quests.find { it.id == id }?.done == true
        apply(GameLogic.uncompleteQuest(state, id))
        if (wasDone) studyDone(id, undo = true)
    }

    fun deleteQuest(id: Long) {
        update(GameLogic.deleteQuest(state, id))
        if (TimerEngine.state.value.raid?.questId == id) TimerEngine.unlinkQuest()
    }

    fun addReward(
        title: String, cost: Int, passMinutes: Int = 0, passApp: GuardedApp = GuardedApp.YOUTUBE,
        penaltyStat: Stat? = null, penaltyPoints: Int = 0,
    ) = update(GameLogic.addReward(state, title, cost, passMinutes, passApp, penaltyStat, penaltyPoints))

    fun deleteReward(id: Long) = update(GameLogic.deleteReward(state, id))
    fun editReward(r: com.example.producitivityapp.data.Reward) = update(GameLogic.editReward(state, r))

    fun buyReward(id: Long) {
        val reward = state.rewards.find { it.id == id } ?: return
        val result = GameLogic.buyReward(state, id)
        if (result.state === state) return // couldn't afford it
        apply(result)
        if (reward.isPass) AppGuard.grant(reward.passApp, reward.passMinutes)
    }

    var nudgesEnabled by mutableStateOf(QuestNudges.enabled(app))
        private set

    fun toggleNudges(on: Boolean) {
        nudgesEnabled = on
        QuestNudges.setEnabled(getApplication(), on)
    }

    fun setAvatar(avatar: String) = update(GameLogic.setAvatar(state, avatar))

    fun rename(name: String) = update(GameLogic.rename(state, name))

    fun toggleQuotes(on: Boolean) {
        quotesEnabled = on
        settings.edit().putBoolean("quotes", on).apply()
    }

    /** Opened from a widget to do one thing: straight to it. */
    fun skipQuote() { if (messages.firstOrNull() is SystemMessage.DailyQuote) { messages.removeAt(0); messageSerial++ } }

    /** The guide's first quest. It pays once; replaying the guide only shows it. */
    fun claimFirstQuest() {
        if (state.player == null || settings.getBoolean("firstQuest", false)) return
        settings.edit().putBoolean("firstQuest", true).apply()
        val s = GameLogic.addQuest(state, "Awaken as a hunter", Stat.SEN, Difficulty.E, daily = false)
        apply(GameLogic.completeQuest(s, s.quests.last().id))
    }

    fun showQuoteNow() {
        messages += SystemMessage.DailyQuote(Quotes.random())
    }

    fun dismissMessage() {
        val m = messages.firstOrNull() ?: return
        messages.removeAt(0)
        messageSerial++
        if (m is SystemMessage.RaidEntry) startRaid(m)
    }

    private fun startRaid(m: SystemMessage.RaidEntry) {
        val q = state.quests.find { it.id == m.questId } ?: return
        TimerEngine.linkQuest(q.id, q.title, q.stat.name, m.mode.name)
        val t = TimerEngine.state.value
        when (m.mode) {
            RaidMode.POMODORO -> if (!t.pomodoro.running) {
                if (t.pomodoro.phase != PomoPhase.FOCUS) TimerEngine.pomoReset()
                TimerEngine.pomoStart()
            }
            RaidMode.TIMER -> if (!t.countdown.running) {
                TimerEngine.cdReset()
                TimerEngine.cdSetDuration(m.minutes * 60_000L)
                TimerEngine.cdStart()
            }
            RaidMode.STOPWATCH -> if (!t.stopwatch.running) {
                if (!t.stopwatch.active) TimerEngine.swReset()
                TimerEngine.swStart()
            }
        }
        requestedTimerMode = m.mode
        requestedTab = "timers"
    }
}
