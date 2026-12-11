package com.example.producitivityapp

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.producitivityapp.fx.CinematicHost
import com.example.producitivityapp.fx.Sfx
import com.example.producitivityapp.fx.SoundFx
import com.example.producitivityapp.timer.TimerEngine
import com.example.producitivityapp.ui.components.Avatar
import com.example.producitivityapp.ui.components.AvatarPicker
import com.example.producitivityapp.ui.components.SystemBackground
import com.example.producitivityapp.ui.screens.AddQuestDialog
import com.example.producitivityapp.ui.screens.AddRewardDialog
import com.example.producitivityapp.ui.screens.AwakeningScreen
import com.example.producitivityapp.ui.screens.QuestsScreen
import com.example.producitivityapp.ui.screens.ScheduleScreen
import com.example.producitivityapp.ui.screens.SettingsScreen
import com.example.producitivityapp.ui.screens.ShopScreen
import com.example.producitivityapp.ui.screens.StatusScreen
import com.example.producitivityapp.ui.screens.TimersScreen
import com.example.producitivityapp.ui.theme.Abyss
import com.example.producitivityapp.ui.theme.Glow
import com.example.producitivityapp.ui.theme.Gold
import com.example.producitivityapp.ui.theme.Ice
import com.example.producitivityapp.ui.theme.Muted
import com.example.producitivityapp.ui.theme.ProducitivityAppTheme
import com.example.producitivityapp.ui.theme.Violet
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class MainActivity : ComponentActivity() {
    companion object {
        const val EXTRA_TAB = "tab"
        /** Opened to do one thing (from a widget): no motivational quote. */
        const val EXTRA_QUIET = "quiet"
    }

    private val vm: GameViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        intent?.getStringExtra(EXTRA_TAB)?.let { vm.requestedTab = it }
        if (intent?.getBooleanExtra(EXTRA_QUIET, false) == true) vm.skipQuote()
        setContent {
            ProducitivityAppTheme {
                SystemBackground { App(vm) }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(EXTRA_TAB)?.let { vm.requestedTab = it }
    }

    override fun onResume() {
        super.onResume()
        TimerEngine.appInForeground = true
        TimerEngine.checkExpired()
        com.example.producitivityapp.fx.Music.setForeground(true)
        // Judge yesterday's dailies if the app was left open (or backgrounded) across midnight.
        vm.checkDay()
        // Pay gold for the hours spent away from social apps since last time.
        vm.collectCleanHours()
        vm.darkHoursCheck()
        // A payment pause that's over: switch the app lock back on (if allowed).
        com.example.producitivityapp.guard.LockPause.onAppOpened(this)
        QuickNoteActivity.publishShortcut(this)
    }

    override fun onPause() {
        TimerEngine.appInForeground = false
        com.example.producitivityapp.fx.Music.setForeground(false)
        vm.autoBackup()
        super.onPause()
    }

    override fun onStop() {
        super.onStop()
        // The home-screen icon shows your rank (changed while the app is out of sight).
        vm.state.player?.let { RankIcon.apply(this, vm.devIconRank ?: it.rank) }
    }
}

@Composable
private fun App(vm: GameViewModel) {
    val state = vm.state
    val player = state.player
    val activity = LocalContext.current as? Activity
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showStatus by rememberSaveable { mutableStateOf(false) }
    var pickingAvatar by rememberSaveable { mutableStateOf(false) }
    var showNotes by rememberSaveable { mutableStateOf(false) }
    var showShop by rememberSaveable { mutableStateOf(false) }
    var quickNote by rememberSaveable { mutableStateOf(false) }
    // Guided tour: once per tour version, after any opening cinematics.
    var tourStep by rememberSaveable { mutableStateOf(if (com.example.producitivityapp.prefs.UserPrefs.tourSeen < com.example.producitivityapp.ui.screens.TOUR_VERSION) 0 else -1) }
    val touring = player != null && tourStep >= 0 && vm.messages.isEmpty()
    val tourTab = if (touring) com.example.producitivityapp.ui.screens.TOUR.getOrNull(tourStep)?.tab else null
    val tourNow = if (touring) com.example.producitivityapp.ui.screens.TOUR.getOrNull(tourStep) else null
    /** The thing the current step asks for has been done. */
    var tourDid by remember { mutableStateOf(false) }
    LaunchedEffect(tourTab, tourStep) {
        if (tourTab == null) return@LaunchedEffect
        showStatus = tourTab == "status"
        showSettings = tourTab == "settings"
        showShop = tourTab == "shop"
    }
    fun endTour() {
        tourStep = -1
        showStatus = false; showSettings = false; showShop = false
        com.example.producitivityapp.prefs.UserPrefs.tourSeen = com.example.producitivityapp.ui.screens.TOUR_VERSION
        tourDid = false
    }
    fun tourNext() { tourDid = false; if (tourStep >= com.example.producitivityapp.ui.screens.TOUR.lastIndex) endTour() else tourStep++ }
    fun onTour(action: String) { if (com.example.producitivityapp.ui.screens.TOUR.getOrNull(tourStep)?.action == action && player != null) tourDid = true }
    LaunchedEffect(tourDid, touring) { if (tourDid && touring) { SoundFx.play(Sfx.STAT_UP, gain = .5f); delay(750); tourNext() } }

    LaunchedEffect(vm.requestedTab) {
        when (vm.requestedTab) {
            "status" -> { showStatus = true; vm.requestedTab = null }
            "notes" -> { showNotes = true; vm.requestedTab = null }
            "shop" -> { showShop = true; vm.requestedTab = null }
        }
    }

    // The theme shown: the chosen one while the army still earns it.
    val shownTheme = com.example.producitivityapp.ui.theme.Themes.effective(com.example.producitivityapp.ui.theme.ThemeState.chosen, state.army)
    androidx.compose.runtime.SideEffect { com.example.producitivityapp.ui.theme.ThemeState.current = shownTheme }
    Box(Modifier.fillMaxSize()) {
        // Its commander stands behind the main pages.
        if (player != null && com.example.producitivityapp.ui.theme.ThemeState.backdrop) com.example.producitivityapp.fx.CommanderBackdrop(shownTheme, state.army)
        if (player == null) {
            AwakeningScreen(
                onAwaken = { n, a -> vm.awaken(n, a) },
                onDecline = { activity?.finishAndRemoveTask() },
            )
        } else {
            MainScaffold(vm, onOpenSettings = { showSettings = true }, onOpenStatus = { showStatus = true }, tourTab = tourTab, onOpenNotes = { showNotes = true }, onOpenShop = { showShop = true },
                onQuickNote = { quickNote = true }, tourStep = tourStep, tourAsk = tourNow?.action.takeIf { !tourDid }, onTour = ::onTour)
            AnimatedVisibility(showShop, enter = slideInHorizontally { it } + fadeIn(), exit = slideOutHorizontally { it } + fadeOut()) {
                ShopPage(vm, onClose = { showShop = false })
            }
            AnimatedVisibility(
                showNotes,
                enter = androidx.compose.animation.slideInVertically { it / 4 } + fadeIn(),
                exit = androidx.compose.animation.slideOutVertically { it / 4 } + fadeOut(),
            ) { com.example.producitivityapp.ui.screens.NotesPage(onClose = { showNotes = false }) }
            AnimatedVisibility(
                showStatus,
                enter = slideInHorizontally { -it } + fadeIn(),
                exit = slideOutHorizontally { -it } + fadeOut(),
            ) {
                Box(Modifier.fillMaxSize().background(Abyss.copy(alpha = .97f))) {
                    androidx.activity.compose.BackHandler { SoundFx.play(Sfx.PANEL_CLOSE); showStatus = false }
                    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "◂ BACK",
                                style = MaterialTheme.typography.labelLarge, color = Glow,
                                modifier = Modifier.clickable { SoundFx.play(Sfx.PANEL_CLOSE); showStatus = false }.padding(8.dp),
                            )
                            Spacer(Modifier.weight(1f))
                            Text(
                                "STATUS",
                                style = MaterialTheme.typography.headlineMedium.copy(shadow = Shadow(Glow, blurRadius = 20f)),
                                color = Glow,
                            )
                            Spacer(Modifier.weight(1f))
                            Spacer(Modifier.width(72.dp))
                        }
                        StatusScreen(
                            player,
                            log = state.log,
                            restDays = state.restDays,
                            today = state.lastResetDay,
                            onAllocate = { SoundFx.play(Sfx.STAT_UP); vm.allocate(it) },
                            onAvatarClick = { pickingAvatar = true },
                            onRename = vm::rename,
                            onShowReport = { showStatus = false; vm.showWeeklyReport(it) },
                            modifier = Modifier.weight(1f),
                            topShadow = com.example.producitivityapp.data.ShadowLogic.strongest(state.army)?.takeIf { state.army.unlocked },
                            army = state.army,
                        )
                    }
                }
            }
            if (pickingAvatar) AvatarPicker(player.avatar, onDismiss = { pickingAvatar = false }, onPick = vm::setAvatar)
            AnimatedVisibility(
                showSettings,
                enter = slideInHorizontally { it } + fadeIn(),
                exit = slideOutHorizontally { it } + fadeOut(),
            ) {
                Box(Modifier.fillMaxSize().background(Abyss.copy(alpha = .97f))) {
                    SettingsScreen(
                        quotesEnabled = vm.quotesEnabled,
                        onBack = { showSettings = false },
                        onQuotesEnabled = vm::toggleQuotes,
                        onShowQuote = vm::showQuoteNow,
                        nudgesEnabled = vm.nudgesEnabled,
                        onNudgesEnabled = vm::toggleNudges,
                        vacation = state.vacation,
                        today = state.lastResetDay,
                        onStartVacation = vm::startVacation,
                        onEndVacation = vm::endVacation,
                        onReplayTour = { showSettings = false; tourDid = false; tourStep = 0 },
                    )
                }
            }
            // The Shadow Realm rises from below (swipe up on the bottom bar, or type ARISE).
            AnimatedVisibility(
                vm.showRealm,
                enter = androidx.compose.animation.slideInVertically { it / 3 } + fadeIn(),
                exit = androidx.compose.animation.slideOutVertically { it / 2 } + fadeOut(),
            ) {
                com.example.producitivityapp.ui.screens.ShadowRealm(
                    army = state.army, player = player, habits = state.habits, today = state.lastResetDay,
                    onClose = { vm.showRealm = false },
                    onExtract = vm::openOffer,
                    onDismissOffer = vm::dismissOffer,
                    onHeal = vm::healShadow,
                    onRelease = vm::releaseShadow,
                    onRename = vm::renameShadow,
                    onRevive = vm::reviveShadow,
                )
            }
            AnimatedVisibility(
                vm.showSanctuary,
                enter = androidx.compose.animation.slideInVertically { it / 3 } + fadeIn(),
                exit = androidx.compose.animation.slideOutVertically { it / 2 } + fadeOut(),
            ) {
                com.example.producitivityapp.ui.screens.SanctuaryScreen(state, onClose = { vm.showSanctuary = false }, onGuard = vm::setGuard, onSpecies = vm::setSpecies)
            }
            if (quickNote) QuickNoteSheet(onClose = { quickNote = false }, onAllNotes = { quickNote = false; showNotes = true })
            // Developer panel (debug builds only; type "dev" in Quick Gate).
            if (vm.devAvailable && vm.showDev) com.example.producitivityapp.ui.screens.DevPanel(vm, onClose = { vm.showDev = false })
        }

        // Dark hours: the whole app dims late at night (touches pass straight through).
        DarkHoursDim()

        // The app lock was paused for a payment and is still off: say so loudly.
        if (player != null) LockOffBanner(Modifier.align(Alignment.TopCenter))

        // Playing on test changes: the real save is kept aside and automatic copies are on hold.
        val testing by com.example.producitivityapp.data.Backup.testSince.collectAsState()
        if (player != null && testing > 0 && !vm.showDev && vm.messages.isEmpty()) Text(
            "TEST SESSION · real save kept · tap to end", style = MaterialTheme.typography.labelSmall, color = Color.Black,
            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().background(Gold).clickable { vm.showDev = true }.padding(horizontal = 12.dp, vertical = 3.dp),
        )

        if (touring) com.example.producitivityapp.ui.screens.TourOverlay(
            tourStep, onNext = ::tourNext, onBack = { tourDid = false; tourStep-- }, onSkip = ::endTour, did = tourDid,
            // Clear of the bottom bar, which the guide asks the player to tap.
            lift = if (state.army.unlocked) 112.dp else 76.dp,
            practice = { st ->
                if (st.action == "claim") com.example.producitivityapp.ui.screens.FirstQuestRow(claimed = tourDid) { vm.claimFirstQuest(); onTour("claim") }
            },
        )

        // End of the day: how did it feel? (Skipped → asked about yesterday the next morning.)
        if (player != null && !touring && vm.messages.isEmpty()) DailyCheckIn(blocked = vm.showRealm || vm.showDev || quickNote)
        // Developer panel: a check-in forced open.
        vm.devCheckIn?.let { p ->
            com.example.producitivityapp.ui.screens.CheckInDialog(
                p,
                onSave = { mood, note -> com.example.producitivityapp.data.JournalRepo.save(p.day, mood, note, java.time.LocalDate.now().toEpochDay()); vm.devCheckIn = null },
                onSkip = { vm.devCheckIn = null },
            )
        }

        // Full-screen cinematics sit above everything.
        vm.messages.firstOrNull()?.let { msg ->
            key(vm.messageSerial) {
                if (msg is com.example.producitivityapp.data.SystemMessage.Extraction) {
                    // Captured once: a successful extraction removes the offer, but its scene must play on.
                    val offer = remember { state.army.offers.find { it.id == msg.offerId } }
                    val chance = remember { offer?.let { com.example.producitivityapp.data.ShadowLogic.chance(it, player?.streak ?: 0, state.army.runes) } ?: 0 }
                    val full = remember { com.example.producitivityapp.data.ShadowLogic.noManaToRaise(state.army) }
                    // Today's two are already raised: the remains wait in the realm without a scene.
                    val spent = remember { com.example.producitivityapp.data.ShadowLogic.ariseLeft(state.army, java.time.LocalDate.now().toEpochDay()) <= 0 }
                    if (offer == null || spent) LaunchedEffect(Unit) { vm.dismissMessage() }
                    else com.example.producitivityapp.fx.ExtractionScene(
                        offer, chance, full,
                        onAttempt = { bonus -> vm.extract(offer.id, bonus) },
                        onRest = { vm.dismissOffer(offer.id) },
                        onDone = vm::dismissMessage,
                    )
                } else {
                    com.example.producitivityapp.fx.BattleCommand.report = vm::commandedBattle
                    CinematicHost(msg, onDone = vm::dismissMessage)
                }
            }
        }
    }
}

@Composable
private fun LockOffBanner(modifier: Modifier) {
    val ctx = LocalContext.current
    val overdue by androidx.compose.runtime.produceState(false) {
        while (true) { value = com.example.producitivityapp.guard.LockPause.overdue(ctx); delay(5_000) }
    }
    if (!overdue) return
    Row(
        modifier.fillMaxWidth().statusBarsPadding().background(com.example.producitivityapp.ui.theme.Danger.copy(alpha = .92f))
            .clickable {
                if (!com.example.producitivityapp.guard.LockPause.resume(ctx)) {
                    runCatching { ctx.startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                }
            }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("⚠ App lock is still OFF since your payment.", style = MaterialTheme.typography.labelLarge, color = Color.White, modifier = Modifier.weight(1f))
        Text("SWITCH ON ▸", style = MaterialTheme.typography.labelLarge, color = Color.White)
    }
}

@Composable
private fun DailyCheckIn(blocked: Boolean) {
    val on by com.example.producitivityapp.prefs.UserPrefs.checkIn.collectAsState()
    val entries by com.example.producitivityapp.data.JournalRepo.entries.collectAsState()
    val minute by androidx.compose.runtime.produceState(System.currentTimeMillis() / 60_000) {
        while (true) { value = System.currentTimeMillis() / 60_000; delay(30_000) }
    }
    var answered by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val prompt = remember(minute, entries, answered, on) {
        if (!on) null else com.example.producitivityapp.data.JournalRepo.due(java.time.LocalDate.now().toEpochDay(), java.time.LocalTime.now().hour)
    }
    if (prompt == null || blocked) return
    com.example.producitivityapp.ui.screens.CheckInDialog(
        prompt,
        onSave = { mood, note -> com.example.producitivityapp.data.JournalRepo.save(prompt.day, mood, note, java.time.LocalDate.now().toEpochDay()); answered++ },
        onSkip = { com.example.producitivityapp.data.JournalRepo.skip(prompt); answered++ },
    )
}

@Composable
private fun DarkHoursDim() {
    val on by com.example.producitivityapp.prefs.UserPrefs.darkHours.collectAsState()
    val hour by androidx.compose.runtime.produceState(java.time.LocalTime.now().hour) {
        while (true) { value = java.time.LocalTime.now().hour; delay(60_000) }
    }
    if (on && com.example.producitivityapp.data.DarkHours.isDark(hour)) {
        Box(Modifier.fillMaxSize().background(Color(0xFF0A0400).copy(alpha = .38f)))
    }
}
