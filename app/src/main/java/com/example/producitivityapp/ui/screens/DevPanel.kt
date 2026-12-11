package com.example.producitivityapp.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.producitivityapp.GameViewModel
import com.example.producitivityapp.data.CheckInPrompt
import com.example.producitivityapp.data.DevTools
import com.example.producitivityapp.data.JournalRepo
import com.example.producitivityapp.data.Note
import com.example.producitivityapp.data.NotesRepo
import com.example.producitivityapp.data.Rank
import com.example.producitivityapp.data.ShadowForm
import com.example.producitivityapp.data.ShadowGrade
import com.example.producitivityapp.data.ShadowLogic
import com.example.producitivityapp.data.ShadowSource
import com.example.producitivityapp.evals.EvalLogic
import com.example.producitivityapp.evals.EvalRepo
import com.example.producitivityapp.fx.Sfx
import com.example.producitivityapp.fx.SoundFx
import com.example.producitivityapp.guard.AdultFilter
import com.example.producitivityapp.schedule.ScheduleRepo
import com.example.producitivityapp.ui.components.SystemButton
import com.example.producitivityapp.ui.components.SystemPanel
import com.example.producitivityapp.ui.theme.Abyss
import com.example.producitivityapp.ui.theme.Danger
import com.example.producitivityapp.ui.theme.Glow
import com.example.producitivityapp.ui.theme.Gold
import com.example.producitivityapp.ui.theme.Ice
import com.example.producitivityapp.ui.theme.Muted
import com.example.producitivityapp.ui.theme.Success
import com.example.producitivityapp.ui.theme.Violet
import java.time.LocalDate

/**
 * The developer panel (debug builds only, opened by typing "dev" in Quick Gate). Nothing else in
 * the app looks different; changes made here go through the real game rules and save normally.
 * Each section folds open on tap.
 */
@Composable
fun DevPanel(vm: GameViewModel, onClose: () -> Unit) {
    BackHandler { onClose() }
    val s = vm.state
    val p = s.player ?: return
    val a = s.army
    var form by rememberSaveable { mutableStateOf(ShadowForm.KNIGHT) }
    var grade by rememberSaveable { mutableStateOf(ShadowGrade.SOLDIER) }
    var source by rememberSaveable { mutableStateOf(ShadowSource.DUNGEON) }
    val weekStart by com.example.producitivityapp.prefs.UserPrefs.weekStart.collectAsState()
    val book by EvalRepo.book.collectAsState()
    val courses by ScheduleRepo.courses.collectAsState()
    val journal by JournalRepo.entries.collectAsState()
    val notes by NotesRepo.notes.collectAsState()
    val today = LocalDate.now().toEpochDay()
    /** Changes outside the game save (exams, journal, notes) start the test session too. */
    fun test(change: () -> Unit) { vm.beginTest(); change() }

    Box(Modifier.fillMaxSize().background(Abyss.copy(alpha = .98f))) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("◂ BACK", style = MaterialTheme.typography.labelLarge, color = Glow,
                    modifier = Modifier.clickable { SoundFx.play(Sfx.PANEL_CLOSE); onClose() }.padding(8.dp))
                Spacer(Modifier.weight(1f))
                Text("DEVELOPER", style = MaterialTheme.typography.headlineMedium, color = Gold)
                Spacer(Modifier.weight(1f))
                Spacer(Modifier.width(72.dp))
            }
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "The first change you make here starts a test session: your real save is kept aside until you end it. Scenes and \"watch\" buttons change nothing.",
                    style = MaterialTheme.typography.labelSmall, color = Muted,
                )

                // ---- safety: the same panel as in Settings
                DataPanel(today)

                // ---- player
                Section("Player", Glow, summary = "LV.${p.level} · ${p.rank.name} · ${p.gold} G") {
                    Info("LV.${p.level} · ${p.rank.name}-rank · ${p.gold} G · ${p.statPoints} points · streak ${p.streak}d")
                    Buttons("+1 level" to { vm.devResult { DevTools.addLevels(it, 1) } }, "+5 levels" to { vm.devResult { DevTools.addLevels(it, 5) } })
                    Buttons("+100 gold" to { vm.dev { DevTools.addGold(it, 100) } }, "−100 gold" to { vm.dev { DevTools.addGold(it, -100) } })
                    Buttons("+3 stat points" to { vm.dev { DevTools.addStatPoints(it, 3) } }, "+10 hard clears" to { vm.dev { DevTools.addHardClears(it, 10) } })
                    Label("EXACT VALUES")
                    NumberSet("Level", p.level) { v -> vm.dev { DevTools.setLevel(it, v) } }
                    NumberSet("EXP in level (of ${p.xpToNext})", p.xp) { v -> vm.dev { DevTools.setXp(it, v) } }
                    NumberSet("Gold", p.gold) { v -> vm.dev { DevTools.setGold(it, v) } }
                    NumberSet("Stat points", p.statPoints) { v -> vm.dev { DevTools.setStatPoints(it, v) } }
                    NumberSet("Daily streak", p.streak) { v -> vm.dev { DevTools.setStreak(it, v) } }
                    com.example.producitivityapp.data.Stat.entries.forEach { st -> NumberSet(st.full, p.statValue(st)) { v -> vm.dev { DevTools.setStat(it, st, v) } } }
                }

                // ---- army
                Section("Shadow army", Violet, summary = if (a.unlocked) "${a.shadows.size} shadows · mana ${a.mana}/${a.maxMana}" else "locked") {
                    Info(
                        (if (a.unlocked) "Unlocked" else "Locked (${a.hardClears}/${ShadowLogic.UNLOCK_HARD_CLEARS} hard clears)") +
                            " · mana ${a.mana}/${a.maxMana} · ${a.shadows.size} shadows · ${ShadowLogic.active(a).size} summoned · ${a.offers.size} waiting · ${a.fallen.size} fallen · ${a.runes} runes",
                    )
                    Buttons(
                        (if (a.unlocked) "Lock army" else "Unlock army") to { vm.dev { DevTools.setUnlocked(it, !a.unlocked) } },
                        "Open realm" to { vm.showDev = false; vm.showRealm = true },
                    )
                    Buttons("Fill mana" to { vm.dev(DevTools::fillMana) }, "Empty mana" to { vm.dev(DevTools::emptyMana) })
                    Buttons("+100 max mana" to { vm.dev { DevTools.addMaxMana(it, 100) } }, "+3 binding runes" to { vm.dev { it.copy(army = it.army.copy(runes = ShadowLogic.MAX_RUNES)) } })
                    Buttons("Replay army guide" to { com.example.producitivityapp.prefs.UserPrefs.armyGuideSeen = false; vm.showDev = false; vm.showRealm = true },
                        "Clear fallen" to { vm.dev(DevTools::clearFallen) })
                    Label("EXACT VALUES")
                    NumberSet("Mana", a.mana) { v -> vm.dev { DevTools.setMana(it, v, it.army.maxMana) } }
                    NumberSet("Max mana", a.maxMana) { v -> vm.dev { DevTools.setMana(it, it.army.mana, v) } }
                    NumberSet("Hard clears", a.hardClears) { v -> vm.dev { DevTools.setHardClears(it, v) } }
                    Buttons("Free first shadow: give again" to { vm.dev { it.copy(army = it.army.copy(starterGiven = false)) } })

                    Label("EDIT A SHADOW (TAP ONE)")
                    var editing by remember { mutableStateOf<Long?>(null) }
                    a.shadows.sortedByDescending { it.might }.forEach { sh ->
                        val on = editing == sh.id
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp).border(1.dp, Violet.copy(alpha = if (on) .8f else .2f))
                            .clickable { editing = if (on) null else sh.id }.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            com.example.producitivityapp.fx.ShadowFigure(sh.form, sh.grade, sh.seed, Modifier.size(22.dp, 32.dp), animate = false, injured = sh.injured)
                            Spacer(Modifier.width(8.dp))
                            Text(sh.displayName, style = MaterialTheme.typography.labelLarge, color = Ice, maxLines = 1, modifier = Modifier.weight(1f))
                            Text("${sh.form.label} · ${sh.grade.label} · ${sh.power} · ♥${sh.loyalty}", style = MaterialTheme.typography.labelSmall, color = Muted)
                        }
                        if (on) Column(Modifier.fillMaxWidth().padding(start = 8.dp, bottom = 8.dp)) {
                            Chips(ShadowGrade.entries, sh.grade, { it.label }) { g -> vm.dev { DevTools.gradeShadow(it, sh.id, g) } }
                            Chips(ShadowForm.entries, sh.form, { it.label }) { f -> vm.dev { DevTools.editShadow(it, sh.id) { x -> x.copy(stat = f.stat) } } }
                            NumberSet("Power", sh.power) { v -> vm.dev { DevTools.editShadow(it, sh.id) { x -> x.copy(power = v.coerceAtLeast(0)) } } }
                            NumberSet("Loyalty", sh.loyalty) { v -> vm.dev { DevTools.editShadow(it, sh.id) { x -> x.copy(loyalty = v.coerceIn(1, 100)) } } }
                            Buttons((if (sh.injured) "Heal" else "Injure") to { vm.dev { DevTools.editShadow(it, sh.id) { x -> x.copy(injured = !x.injured) } } },
                                "Delete" to { editing = null; vm.dev { DevTools.deleteShadow(it, sh.id) } }, accent = Violet)
                        }
                    }
                    if (a.shadows.isEmpty()) Text("No shadows. Add one below.", style = MaterialTheme.typography.labelSmall, color = Muted)

                    Label("ADD A SHADOW")
                    Chips(ShadowForm.entries, form, { it.label }) { form = it }
                    Chips(ShadowGrade.entries, grade, { it.label }) { grade = it }
                    Buttons("Add ${grade.label} ${form.label}" to { vm.dev { DevTools.addShadow(DevTools.setUnlocked(it, true), form, grade) } })

                    Label("EXTRACTION")
                    Chips(ShadowSource.entries, source, { it.label }) { source = it }
                    Buttons("Spawn & play ARISE" to { vm.devSpawnOffer(source, form.stat) })
                    Chips(listOf<Float?>(null, 0f, .99f), vm.devRoll, { when (it) { null -> "Real odds"; 0f -> "Always succeed"; else -> "Always fail" } }) { vm.devRoll = it }

                    Buttons("Reset today's ${ShadowLogic.ARISE_PER_DAY} extractions" to { vm.dev { it.copy(army = it.army.copy(ariseCount = 0)) } })

                    Label("SHADOWS")
                    Buttons("Promote all" to { vm.devResult(DevTools::promoteAll) }, "Injure 2" to { vm.dev { DevTools.injure(it, 2) } })
                    Buttons("Loyalty −30" to { vm.dev { DevTools.drainLoyalty(it, 30) } }, "Kill weakest" to { vm.devResult(DevTools::killWeakest) })

                    Label("BATTLES (REAL: COSTS APPLY)")
                    Buttons("Penalty: win" to { vm.devResult { DevTools.battle(it, false, true) } }, "Penalty: lose" to { vm.devResult { DevTools.battle(it, false, false) } })
                    Buttons("Weekly boss: win" to { vm.devResult { DevTools.battle(it, true, true) } }, "Weekly boss: lose" to { vm.devResult { DevTools.battle(it, true, false) } })
                    Label("WATCH ONLY (NOTHING CHANGES)")
                    Buttons("Watch penalty fight" to { vm.devWatchBattle(false) }, "Watch weekly boss" to { vm.devWatchBattle(true) })
                    if (ShadowLogic.active(a).isEmpty()) Text("Battles need at least one summoned shadow.", style = MaterialTheme.typography.labelSmall, color = Muted)
                }

                // ---- sanctuary
                val views = com.example.producitivityapp.ui.screens.plantViews(s)
                val guards = com.example.producitivityapp.data.SanctuaryLogic.guards(s)
                Section("Sanctuary", Success, summary = "${s.habits.size} plants · first raid ${if (s.sanctuary.firstRaid) "done" else "not yet"}") {
                    Info("Plants grow with check-ins. Set a stage (rewrites that habit's history), make it miss days, or raid it now. The first raid fires the moment a plant has sprouted.")
                    Buttons("Open Sanctuary" to { vm.showDev = false; vm.showSanctuary = true }, "Replay first raid" to { vm.dev(DevTools::resetFirstRaid) })
                    Buttons("Clear raid losses" to { vm.dev(DevTools::clearRaidLosses) })
                    s.habits.forEach { h ->
                        val v = views.getValue(h.id)
                        Label("${h.name.uppercase()} · ${v.species.label} · ${v.stage.label} (${v.care})" + if (v.droop) " · thirsty" else "" + (guards[h.id]?.let { " · guard ${it.displayName}" } ?: ""))
                        Chips(com.example.producitivityapp.data.Stage.entries, v.stage, { it.label }) { st -> vm.dev { DevTools.setCare(it, h.id, st.at) } }
                        Buttons("Miss 1 day" to { vm.dev { DevTools.missDays(it, h.id, 1) } }, "Miss 2 days" to { vm.dev { DevTools.missDays(it, h.id, 2) } },
                            "Raid now" to { vm.devResult { DevTools.raidNow(it, h.id) } }, accent = Success)
                    }
                    if (s.habits.isEmpty()) Text("Add a habit first.", style = MaterialTheme.typography.labelSmall, color = Muted)
                }

                // ---- themes
                Section("Themes", Glow, summary = "${com.example.producitivityapp.ui.theme.ThemeState.current.label}" + if (com.example.producitivityapp.ui.theme.ThemeState.unlockAll) " · all unlocked" else "") {
                    val ts = com.example.producitivityapp.ui.theme.ThemeState
                    Buttons((if (ts.unlockAll) "Back to earned themes only" else "Unlock every theme") to { ts.unlockAll = !ts.unlockAll },
                        (if (ts.backdrop) "Hide commander" else "Show commander") to { com.example.producitivityapp.prefs.UserPrefs.setThemeBackdrop(!ts.backdrop) })
                    Chips(com.example.producitivityapp.ui.theme.AppTheme.entries, ts.chosen, { it.label }) { com.example.producitivityapp.prefs.UserPrefs.setTheme(it) }
                    com.example.producitivityapp.ui.theme.AppTheme.entries.forEach { t ->
                        val open = com.example.producitivityapp.ui.theme.Themes.unlocked(t, a)
                        Text("${t.label}: ${if (open) "unlocked" else t.requirement}" + (com.example.producitivityapp.ui.theme.Themes.commander(t, a)?.let { " · commander ${it.displayName}" } ?: ""),
                            style = MaterialTheme.typography.labelSmall, color = if (open) Ice else Muted)
                    }
                }

                // ---- the devil
                Section("Devil's loan", com.example.producitivityapp.fx.DevilEmber, summary = s.loan?.let { "owes ${it.owed} G" } ?: "no debt") {
                    Info(s.loan?.let { "Borrowed ${it.principal} · owes ${it.owed} · due in ${com.example.producitivityapp.data.Devil.daysLeft(s)}d · passes ${it.passes} · unspent ${it.borrowedLeft}" } ?: "No loan. Wait: ${com.example.producitivityapp.data.Devil.block(s) ?: "none"}")
                    Buttons("Borrow 50 G" to { vm.devResult { com.example.producitivityapp.data.Devil.borrow(it.copy(lastLoanDay = com.example.producitivityapp.data.Devil.NEVER), 50) } },
                        "Forget the week's wait" to { vm.dev { it.copy(lastLoanDay = com.example.producitivityapp.data.Devil.NEVER) } })
                    Buttons("One loan day passes" to { vm.devResult(com.example.producitivityapp.data.Devil::devDay) }, "Make it overdue" to { vm.devResult(com.example.producitivityapp.data.Devil::devLate) })
                }

                // ---- exams
                val target = courses.firstOrNull()
                Section("Exams & study", Gold, summary = "${book.evals.size} components · ${book.topics.size} topics · ${book.dungeons.size} study dungeons today") {
                    Info(target?.let { "Acts on ${it.displayName} (your first course)." } ?: "No courses yet: the sample creates a DEV 101 course.")
                    Buttons("Load sample scheme" to { vm.devSampleExams(target?.id) }, "Sync study dungeons" to { vm.syncStudy() })
                    if (target != null) {
                        Buttons(
                            "Random marks (past)" to { vm.beginTest(); vm.editEvals { DevTools.randomMarks(it, target.id, today) } },
                            "Dates −3 days" to { vm.beginTest(); vm.editEvals { DevTools.shiftDates(it, target.id, 3) } },
                        )
                        Buttons(
                            "Rate topics shaky" to { vm.beginTest(); vm.editEvals { b -> b.copy(topics = b.topics.map { if (it.courseId == target.id) it.copy(confidence = 1) else it }) } },
                            "Topics fully studied" to { vm.beginTest(); vm.editEvals { b -> b.copy(topics = b.topics.map { if (it.courseId == target.id) it.copy(done = it.needed, confidence = 3) else it }) } },
                        )
                    }
                    Buttons("Study time 4h" to { test { vm.editEvals { it.copy(dailyMinutes = 240) } } }, "Study time 1h" to { test { vm.editEvals { it.copy(dailyMinutes = 60) } } })
                    var confirm by remember { mutableStateOf(false) }
                    Buttons((if (confirm) "Tap again: clear all exam data" else "Clear all exam data") to {
                        if (confirm) { vm.beginTest(); EvalRepo.update { com.example.producitivityapp.evals.EvalBook() }; confirm = false } else confirm = true
                    }, accent = Danger)
                    val plan = remember(book, courses) { vm.studyPlan(book) }
                    Text("Plan: ${plan.sessions.size} sessions · ${plan.unplaced} didn't fit · ${plan.warnings.size} warnings · today ${plan.on(today).size}",
                        style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 4.dp))
                }

                // ---- check-in & journal
                Section("Check-in & journal", Violet, summary = "${journal.size} entries") {
                    Info("Show the popups now, whatever the time. What you save in them is real.")
                    Buttons(
                        "Evening check-in" to { vm.showDev = false; vm.devCheckIn = CheckInPrompt(today, late = false) },
                        "Next-morning one" to { vm.showDev = false; vm.devCheckIn = CheckInPrompt(today - 1, late = true) },
                    )
                    Buttons("Seed 14 days of moods" to { test { JournalRepo.devSeed(today) } }, "Forget skips" to { test { JournalRepo.devClearSkips() } })
                    var confirm by remember { mutableStateOf(false) }
                    Buttons((if (confirm) "Tap again: clear journal" else "Clear journal") to {
                        if (confirm) { vm.beginTest(); JournalRepo.devClearAll(); confirm = false } else confirm = true
                    }, accent = Danger)
                    Text("Due now (real rule): ${JournalRepo.due(today, java.time.LocalTime.now().hour)?.let { if (it.late) "yesterday's (morning)" else "tonight's" } ?: "nothing"}",
                        style = MaterialTheme.typography.labelSmall, color = Muted)
                }

                // ---- notes
                Section("Notes", Glow, summary = "${notes.size} notes") {
                    Buttons("Add 3 sample notes" to {
                        vm.beginTest()
                        listOf(
                            Note(NotesRepo.newId(), "Exam formulas", "Gauss: ∮E·dA = Q/ε₀\nKVL: ΣV = 0 around a loop", pinned = true),
                            Note(NotesRepo.newId() + 1, "Project ideas", "Habit heatmap widget\nShadow army wallpaper"),
                            Note(NotesRepo.newId() + 2, "", "Buy notebook, return library book"),
                        ).forEach(NotesRepo::upsert)
                    }, "Delete all notes" to { vm.beginTest(); notes.forEach { NotesRepo.delete(it.id) } })
                }

                // ---- app icon & blocker
                Section("App icon & site blocker", Danger, summary = "icon: ${(vm.devIconRank ?: p.rank).name}") {
                    Info("Preview the home-screen icon for a rank. It switches when you leave the app (press Home). Real = follow your rank.")
                    Chips(listOf<Rank?>(null) + Rank.entries, vm.devIconRank, { it?.name ?: "Real" }) { vm.devIconRank = it }
                    Label("ADULT-SITE BLOCKER: TEST AN ADDRESS OR SEARCH")
                    var probe by remember { mutableStateOf("") }
                    SystemTextField(probe, { probe = it }, "e.g. example.com or a search")
                    if (probe.isNotBlank()) {
                        val blocked = AdultFilter.isBlocked(probe)
                        Text(if (blocked) "BLOCKED" else "ALLOWED", style = MaterialTheme.typography.labelLarge, color = if (blocked) Danger else Success,
                            modifier = Modifier.padding(top = 4.dp))
                    }
                    val on by com.example.producitivityapp.prefs.UserPrefs.blockAdult.collectAsState()
                    Text("Blocker is ${if (on) "ON" else "OFF"} in Settings. It needs the lock service.", style = MaterialTheme.typography.labelSmall, color = Muted)
                }

                // ---- time
                Section("Time", Gold, summary = "end day · new week") {
                    Text(
                        "End the day judges today's dailies right now (penalty, boss fight, upkeep, fading) and resets them, without changing the date. " +
                            "New week runs last week's report, the weekly boss and the army review.",
                        style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(bottom = 6.dp),
                    )
                    Buttons("End the day now" to { vm.devEndDay() }, "Start a new week" to { vm.devNewWeek() })
                    Label("DAYS GO BY WITH NOTHING DONE (REAL RULES: PENALTIES, DECAY, RAIDS)")
                    Buttons("1 day" to { vm.devResult { DevTools.passDays(it, 1, weekStart) } }, "3 days" to { vm.devResult { DevTools.passDays(it, 3, weekStart) } },
                        "7 days" to { vm.devResult { DevTools.passDays(it, 7, weekStart) } })
                    Label("ACTIVITY LOG (GROWTH CHART, REPORTS)")
                    Buttons("Seed 30 days" to { vm.dev { DevTools.seedLog(it, 30) } }, "Clear log" to { vm.dev(DevTools::clearLog) })
                    val first = s.habits.firstOrNull()
                    if (first != null) {
                        Buttons("Give \"${first.name}\" a 20-day streak" to { vm.dev { DevTools.habitHistory(it, first.id, 20) } })
                        Text("Then check it in today: day 21 offers its shadow.", style = MaterialTheme.typography.labelSmall, color = Muted)
                    }
                }

                // ---- scenes
                Section("Play a scene", Success, summary = "every cinematic") {
                    DevTools.sampleScenes(s, weekStart).chunked(2).forEach { row ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            row.forEach { (name, msg) -> SystemButton(name, { vm.devPlay(msg) }, Modifier.weight(1f), accent = Success) }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

/** A labelled number with a SET button: types an exact value straight into the game. */
@Composable
private fun NumberSet(label: String, value: Int, onSet: (Int) -> Unit) {
    var text by remember(value) { mutableStateOf(value.toString()) }
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = Ice, modifier = Modifier.weight(1f))
        Box(Modifier.width(110.dp)) { SystemTextField(text, { text = it.filter { c -> c.isDigit() || c == '-' }.take(7) }, "", androidx.compose.ui.text.input.KeyboardType.Number) }
        Spacer(Modifier.width(6.dp))
        val v = text.toIntOrNull()
        Text("SET", style = MaterialTheme.typography.labelLarge, color = if (v != null && v != value) Gold else Muted,
            modifier = Modifier.border(1.dp, Gold.copy(alpha = if (v != null && v != value) .8f else .2f)).clickable(enabled = v != null) { SoundFx.play(Sfx.CLICK); v?.let(onSet) }
                .padding(horizontal = 12.dp, vertical = 10.dp))
    }
}

/** A section that folds open when its header is tapped. */
@Composable
private fun Section(title: String, accent: Color, startOpen: Boolean = false, summary: String = "", content: @Composable () -> Unit) {
    var open by rememberSaveable(title) { mutableStateOf(startOpen) }
    Column(Modifier.fillMaxWidth().border(1.dp, accent.copy(alpha = if (open) .6f else .3f)).background(accent.copy(alpha = .04f))) {
        Row(
            Modifier.fillMaxWidth().clickable { SoundFx.play(Sfx.CLICK, gain = .5f); open = !open }.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title.uppercase(), style = MaterialTheme.typography.labelLarge, color = accent)
            Spacer(Modifier.width(8.dp))
            Text(summary, style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.weight(1f), maxLines = 1)
            Text(if (open) "▴" else "▾", color = accent)
        }
        if (open) Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) { content() }
    }
}

@Composable
private fun Info(text: String) = Text(text, style = MaterialTheme.typography.labelSmall, color = Ice, modifier = Modifier.padding(bottom = 8.dp))

@Composable
private fun Label(text: String) = Text(text, style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))

@Composable
private fun Buttons(vararg items: Pair<String, () -> Unit>, accent: Color = Glow) {
    if (items.isEmpty()) return
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEach { (label, action) -> SystemButton(label, action, Modifier.weight(1f), accent = accent) }
    }
}

@Composable
private fun <T> Chips(options: List<T>, selected: T, label: (T) -> String, onPick: (T) -> Unit) {
    options.chunked(3).forEach { row ->
        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            row.forEach { o -> Choice(label(o).uppercase(), o == selected, Violet) { onPick(o) } }
            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}
