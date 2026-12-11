package com.example.producitivityapp

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.producitivityapp.data.Quest
import com.example.producitivityapp.data.ShadowLogic
import com.example.producitivityapp.fx.Sfx
import com.example.producitivityapp.fx.SoundFx
import com.example.producitivityapp.prefs.UserPrefs
import com.example.producitivityapp.timer.TimerEngine
import com.example.producitivityapp.ui.components.Avatar
import com.example.producitivityapp.ui.components.XpBar
import com.example.producitivityapp.ui.screens.AddQuestDialog
import com.example.producitivityapp.ui.screens.AddRewardDialog
import com.example.producitivityapp.ui.screens.FocusChoiceDialog
import com.example.producitivityapp.ui.screens.HabitsScreen
import com.example.producitivityapp.ui.screens.MoreEntry
import com.example.producitivityapp.ui.screens.MoreScreen
import com.example.producitivityapp.ui.screens.QuestsScreen
import com.example.producitivityapp.ui.screens.ScheduleScreen
import com.example.producitivityapp.ui.screens.ShopScreen
import com.example.producitivityapp.ui.screens.TimersScreen
import com.example.producitivityapp.ui.screens.TodayScreen
import com.example.producitivityapp.ui.screens.tourTarget
import com.example.producitivityapp.ui.theme.Abyss
import com.example.producitivityapp.ui.theme.Danger
import com.example.producitivityapp.ui.theme.Glow
import com.example.producitivityapp.ui.theme.Gold
import com.example.producitivityapp.ui.theme.Ice
import com.example.producitivityapp.ui.theme.Muted
import com.example.producitivityapp.ui.theme.Success
import com.example.producitivityapp.ui.theme.Violet
import kotlinx.coroutines.delay

/** The five places in the app. Today is home, in the middle; everything used less often is under More. */
internal enum class Tab(val label: String, val glyph: String, val keys: Set<String>) {
    QUESTS("Quests", "⚔\uFE0E", setOf("dungeons", "habits")),
    FOCUS("Focus", "◷", setOf("timers")),
    TODAY("Today", "◈", setOf("today", "add")),
    PLAN("Plan", "▦", setOf("schedule")),
    HUNTER("Hunter", "♜", setOf("more", "hunter"));

    companion object { fun forKey(key: String?) = entries.find { key in it.keys } }
}

@Composable
internal fun MainScaffold(
    vm: GameViewModel, onOpenSettings: () -> Unit, onOpenStatus: () -> Unit, tourTab: String?, onOpenNotes: () -> Unit, onOpenShop: () -> Unit,
    onQuickNote: () -> Unit = {},
    /** The guided tour: which step it is on, what it asks for, and a report of what the player did. */
    tourStep: Int = -1, tourAsk: String? = null, onTour: (String) -> Unit = {},
) {
    val state = vm.state
    val player = state.player ?: return
    val timers by TimerEngine.state.collectAsState()
    val weekStart by UserPrefs.weekStart.collectAsState()

    var tab by rememberSaveable { mutableStateOf(Tab.TODAY) }
    var habitsOpen by rememberSaveable { mutableStateOf(false) }
    var addingQuest by rememberSaveable { mutableStateOf(false) }
    var focusAdd by remember { mutableStateOf(false) }
    var choosingFocus by remember { mutableStateOf<Quest?>(null) }

    fun go(key: String) {
        when (key) {
            "shop" -> onOpenShop()
            "status" -> onOpenStatus()
            "notes" -> onOpenNotes()
            else -> Tab.forKey(key)?.let {
                if (it == Tab.QUESTS) habitsOpen = key == "habits"
                if (key == "add") focusAdd = true
                tab = it
            }
        }
    }
    LaunchedEffect(tourTab, tourStep) { if (Tab.forKey(tourTab) != null) go(tourTab!!) }
    LaunchedEffect(tab) { onTour("tab:${tab.name}") }
    LaunchedEffect(vm.requestedTab) {
        vm.requestedTab?.let { if (Tab.forKey(it) != null) { go(it); vm.requestedTab = null } }
    }
    // Fire in-app alerts the instant a clock hits zero, whichever tab is open.
    LaunchedEffect(Unit) { while (true) { delay(250); TimerEngine.checkExpired() } }
    // Back always leads home before it leaves the app.
    androidx.activity.compose.BackHandler(tab != Tab.TODAY) { tab = Tab.TODAY }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Header(vm, onOpenStatus, onQuickNote, onOpenSettings)
        // During a focus session your strongest shadow stands watch in the corner.
        val focusing = (timers.pomodoro.running && timers.pomodoro.phase == com.example.producitivityapp.timer.PomoPhase.FOCUS) ||
            (timers.raid != null && (timers.countdown.running || timers.stopwatch.running))
        val watcher = if (focusing) ShadowLogic.strongest(state.army)?.takeIf { state.army.unlocked } else null
        // Swipe left / right anywhere on the page to move to the next / previous tab. Things that
        // swipe themselves (dungeon cards) keep their own swipe.
        var swipeX by remember { mutableFloatStateOf(0f) }
        Box(Modifier.weight(1f).pointerInput(Unit) {
            detectHorizontalDragGestures(
                onDragStart = { swipeX = 0f },
                onDragCancel = { swipeX = 0f },
                onDragEnd = {
                    val step = when {
                        swipeX < -90.dp.toPx() -> 1
                        swipeX > 90.dp.toPx() -> -1
                        else -> 0
                    }
                    swipeX = 0f
                    Tab.entries.getOrNull(tab.ordinal + step)?.takeIf { step != 0 }?.let { SoundFx.play(Sfx.WHOOSH); tab = it }
                },
            ) { _, amount -> swipeX += amount }
        }) {
            AnimatedContent(
                tab,
                Modifier.fillMaxSize(),
                transitionSpec = {
                    val dir = if (targetState.ordinal > initialState.ordinal) 1 else -1
                    (slideInHorizontally { it / 5 * dir } + fadeIn()) togetherWith (slideOutHorizontally { -it / 5 * dir } + fadeOut())
                },
                label = "tab",
            ) { t ->
                when (t) {
                    Tab.TODAY -> TodayScreen(
                        state = state, today = state.lastResetDay, weekStart = weekStart,
                        onTap = vm::tapToday,
                        onFocus = { i -> choosingFocus = state.quests.find { it.id == i.id } },
                        onQuickAdd = { vm.quickAdd(it); onTour("add") },
                        onOpen = ::go,
                        onDayChanged = vm::checkDay,
                        modifier = Modifier.fillMaxSize(),
                        focusAdd = focusAdd, onFocusAddHandled = { focusAdd = false }, highlightAdd = tourAsk == "add",
                        plants = com.example.producitivityapp.ui.screens.plantViews(state), onOpenSanctuary = { vm.showSanctuary = true },
                    )
                    Tab.QUESTS -> Column(Modifier.fillMaxSize()) {
                        Switcher(listOf("Quests", "Habits"), if (habitsOpen) 1 else 0, pulse = if (tourAsk == "habits") 1 else -1) { habitsOpen = it == 1; if (it == 1) onTour("habits") }
                        if (habitsOpen) HabitsScreen(
                            habits = state.habits,
                            today = state.lastResetDay,
                            weekStart = weekStart,
                            onToggle = vm::toggleHabit,
                            onRaise = vm::raiseIntensity,
                            onSave = { h, isNew -> if (isNew) vm.addHabit(h) else vm.editHabit(h) },
                            onDelete = vm::deleteHabit,
                            onVacation = state.onVacation(state.lastResetDay),
                            modifier = Modifier.weight(1f),
                            shadows = state.army.shadows.filter { it.habitId != 0L }.associateBy { it.habitId },
                            plants = com.example.producitivityapp.ui.screens.plantViews(state),
                            onOpenSanctuary = { vm.showSanctuary = true },
                        ) else QuestsScreen(
                            quests = state.quests,
                            suggestions = vm.suggestions,
                            onRaid = vm::raid,
                            onFocusRaid = vm::enterRaid,
                            onDelete = vm::deleteQuest,
                            onEdit = vm::editQuest,
                            onRevert = vm::revertRaid,
                            onAdd = { addingQuest = true },
                            onAcceptSuggestion = vm::acceptSuggestion,
                            onAcceptEdited = vm::acceptSuggestionEdited,
                            onRerollSuggestions = vm::rerollSuggestions,
                            onDayChanged = vm::checkDay,
                            today = state.lastResetDay,
                            onSnooze = { id, snooze -> if (snooze) vm.snoozeQuest(id) else vm.wakeQuest(id) },
                            onQuickAdd = vm::quickAdd,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Tab.FOCUS -> TimersScreen(
                        onClearDungeon = vm::clearLinkedDungeon,
                        requestedMode = vm.requestedTimerMode,
                        onRequestHandled = { vm.requestedTimerMode = null },
                        modifier = Modifier.fillMaxSize(),
                    )
                    Tab.PLAN -> ScheduleScreen(
                        onMakeDungeon = { title, stat ->
                            SoundFx.play(Sfx.GATE_OPEN)
                            vm.addQuest(title, stat, com.example.producitivityapp.data.Difficulty.D, false)
                            go("today")
                        },
                        modifier = Modifier.fillMaxSize(),
                        studyPlan = { vm.studyPlan(it) },
                        onEditEvals = vm::editEvals,
                    )
                    Tab.HUNTER -> {
                        val ctx = LocalContext.current
                        val mgr = remember { android.appwidget.AppWidgetManager.getInstance(ctx) }
                        val provider = android.content.ComponentName(ctx, com.example.producitivityapp.widget.TodayWidget::class.java)
                        val canPin = mgr != null && mgr.isRequestPinAppWidgetSupported && mgr.getAppWidgetIds(provider).isEmpty()
                        com.example.producitivityapp.ui.screens.HunterScreen(
                            state, onArmy = { com.example.producitivityapp.fx.Haptics.impact(); vm.showRealm = true }, onSanctuary = { vm.showSanctuary = true },
                            onShop = onOpenShop, onStatus = onOpenStatus, onNotes = onOpenNotes,
                            widget = if (canPin) ({ runCatching { mgr.requestPinAppWidget(provider, null, null) } }) else null,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            androidx.compose.animation.AnimatedVisibility(
                watcher != null, Modifier.align(Alignment.BottomEnd),
                enter = fadeIn(androidx.compose.animation.core.tween(1500)), exit = fadeOut(),
            ) {
                watcher?.let { w ->
                    com.example.producitivityapp.fx.ShadowFigure(w.form, w.grade, w.seed, Modifier.size(84.dp, 120.dp).alpha(.32f))
                }
            }
        }
        // Swipe up on the bottom bar to open the Shadow Realm: a secret until the army awakens, then a bar of its own.
        var dragUp by remember { mutableFloatStateOf(0f) }
        Box(
            Modifier.pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { dragUp = 0f },
                    onDragEnd = { dragUp = 0f },
                    onDragCancel = { dragUp = 0f },
                ) { change, amount ->
                    dragUp += amount
                    if (dragUp < -(if (vm.state.army.unlocked) 36.dp else 70.dp).toPx() && !vm.showRealm) {
                        change.consume()
                        com.example.producitivityapp.fx.Haptics.impact()
                        vm.showRealm = true
                    }
                }
            },
        ) {
            Column {
                BottomBar(
                    selected = tab,
                    onSelect = { if (it != tab) { SoundFx.play(Sfx.WHOOSH); tab = it } else onTour("tab:${it.name}") },
                    timersRunning = timers.anyActive,
                    attention = com.example.producitivityapp.ui.screens.hunterAttention(state),
                    pulse = Tab.entries.find { tourAsk == "tab:${it.name}" },
                )
            }
        }
    }

    if (addingQuest) AddQuestDialog(
        onDismiss = { addingQuest = false },
        onCreate = { title, stat, diff, daily -> SoundFx.play(Sfx.GATE_OPEN); vm.addQuest(title, stat, diff, daily) },
    )
    choosingFocus?.let { q ->
        FocusChoiceDialog(q, onDismiss = { choosingFocus = null }) { mode, minutes -> choosingFocus = null; vm.enterRaid(q, mode, minutes) }
    }
}

/** Who you are, in one line: photo, level with its EXP bar, gold. Tap for Status. */
@Composable
private fun Header(vm: GameViewModel, onOpenStatus: () -> Unit, onQuickNote: () -> Unit, onOpenSettings: () -> Unit) {
    val state = vm.state
    val player = state.player ?: return
    Row(
        Modifier.fillMaxWidth().clickable { SoundFx.play(Sfx.WHOOSH); onOpenStatus() }.padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            Avatar(player.avatar, 36.dp)
            if (player.statPoints > 0) Box(Modifier.align(Alignment.TopEnd).size(10.dp).background(Gold, CircleShape))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("LV.${player.level}", style = MaterialTheme.typography.labelLarge.copy(shadow = Shadow(Glow, blurRadius = 14f)), color = Glow)
                Text("  ${player.rank.name}-rank", style = MaterialTheme.typography.labelSmall, color = Muted)
                if (state.onVacation(state.lastResetDay)) Text("  ☾ VACATION", style = MaterialTheme.typography.labelSmall, color = Success)
            }
            Spacer(Modifier.height(4.dp))
            XpBar(player.xp / player.xpToNext.coerceAtLeast(1).toFloat(), height = 5.dp)
        }
        Spacer(Modifier.width(14.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text("${player.gold} G", style = MaterialTheme.typography.labelLarge, color = if (player.gold < 0) Danger else Gold)
            Text("🔥 ${player.streak}", style = MaterialTheme.typography.labelSmall, color = Muted)
        }
        // A note from anywhere, in one tap.
        Box(
            Modifier.padding(start = 8.dp).size(44.dp).clickable { SoundFx.play(Sfx.CLICK); onQuickNote() }.semantics { contentDescription = "Quick note" },
            contentAlignment = Alignment.Center,
        ) { Text("✎", fontSize = 20.sp, color = Glow) }
        // Settings, from every page.
        Box(
            Modifier.size(44.dp).clickable { SoundFx.play(Sfx.CLICK); onOpenSettings() }.semantics { contentDescription = "Settings" },
            contentAlignment = Alignment.Center,
        ) { Text("⚙\uFE0E", fontSize = 20.sp, color = Muted) }
    }
}

/** Two halves of one page. */
@Composable
private fun Switcher(options: List<String>, selected: Int, pulse: Int = -1, onPick: (Int) -> Unit) {
    com.example.producitivityapp.ui.components.Segmented(
        options, selected, onPick, Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp),
        itemModifier = { i -> Modifier.tourTarget(pulse == i) },
    )
}

/** The Shop, as its own page. */
@Composable
internal fun ShopPage(vm: GameViewModel, onClose: () -> Unit) {
    val state = vm.state
    val player = state.player ?: return
    var addingReward by rememberSaveable { mutableStateOf(false) }
    androidx.activity.compose.BackHandler { SoundFx.play(Sfx.PANEL_CLOSE); onClose() }
    Column(Modifier.fillMaxSize().background(Abyss.copy(alpha = .98f)).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("◂ BACK", style = MaterialTheme.typography.labelLarge, color = Glow, modifier = Modifier.clickable { SoundFx.play(Sfx.PANEL_CLOSE); onClose() }.padding(8.dp))
            Spacer(Modifier.weight(1f))
            Text("SHOP", style = MaterialTheme.typography.headlineMedium.copy(shadow = Shadow(Gold, blurRadius = 20f)), color = Gold)
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.width(72.dp))
        }
        ShopScreen(
            gold = player.gold,
            rewards = state.rewards,
            onBuy = vm::buyReward,
            onDelete = vm::deleteReward,
            onAdd = { addingReward = true },
            onEdit = vm::editReward,
            crystalCost = if (state.army.unlocked) ShadowLogic.crystalCost(state.army) else null,
            onBuyCrystal = vm::buyManaCrystal,
            army = state.army.takeIf { it.unlocked },
            onBuyMarket = vm::buyMarket,
            state = state, onBorrow = vm::borrow, onRepay = vm::repay,
            modifier = Modifier.weight(1f),
        )
    }
    if (addingReward) AddRewardDialog(
        onDismiss = { addingReward = false },
        onCreate = { title, cost, minutes, passApp, penStat, penPts ->
            SoundFx.play(Sfx.COIN); vm.addReward(title, cost, minutes, passApp, penStat, penPts)
        },
    )
}

@Composable
private fun BottomBar(selected: Tab, onSelect: (Tab) -> Unit, timersRunning: Boolean, attention: Boolean, pulse: Tab? = null) {
    Row(
        Modifier.fillMaxWidth().background(Abyss.copy(alpha = 0.95f)).border(1.dp, Glow.copy(alpha = 0.2f)).navigationBarsPadding(),
    ) {
        Tab.entries.forEach { t ->
            val on = t == selected
            val dot = (t == Tab.FOCUS && timersRunning) || (t == Tab.HUNTER && attention)
            Column(
                Modifier.weight(1f).then(if (t == Tab.TODAY) Modifier.background(Glow.copy(alpha = if (on) .16f else .07f)) else Modifier)
                    .tourTarget(pulse == t).clickable { onSelect(t) }.padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box {
                    Text(t.glyph, fontSize = if (t == Tab.TODAY) 24.sp else 20.sp, lineHeight = 26.sp, color = if (on) Glow else Muted, style = MaterialTheme.typography.titleMedium.copy(shadow = if (on) Shadow(Glow, blurRadius = 16f) else null))
                    if (dot) Box(Modifier.align(Alignment.TopEnd).size(7.dp).background(if (t == Tab.FOCUS) Violet else Gold, CircleShape))
                }
                Text(t.label, style = MaterialTheme.typography.labelSmall, color = if (on) Glow else Muted, maxLines = 1, softWrap = false)
            }
        }
    }
}