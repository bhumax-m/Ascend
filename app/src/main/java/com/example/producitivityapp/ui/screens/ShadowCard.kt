package com.example.producitivityapp.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow as TextShadow
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.producitivityapp.data.Army
import com.example.producitivityapp.data.FallenShadow
import com.example.producitivityapp.data.Habit
import com.example.producitivityapp.data.Shadow
import com.example.producitivityapp.data.ShadowForm
import com.example.producitivityapp.data.ShadowGrade
import com.example.producitivityapp.data.ShadowLogic
import com.example.producitivityapp.fx.FullScreenCanvas
import com.example.producitivityapp.fx.Haptics
import com.example.producitivityapp.fx.ShadowFigure
import com.example.producitivityapp.fx.ShadowNamedScene
import com.example.producitivityapp.fx.cracked
import com.example.producitivityapp.fx.ShadowSound
import com.example.producitivityapp.fx.Sfx
import com.example.producitivityapp.fx.SoundFx
import com.example.producitivityapp.fx.Void
import com.example.producitivityapp.fx.easeOut
import com.example.producitivityapp.fx.gradeTint
import com.example.producitivityapp.fx.magicCircle
import com.example.producitivityapp.fx.seg
import com.example.producitivityapp.fx.shockwave
import com.example.producitivityapp.fx.smokeColumns
import com.example.producitivityapp.ui.components.SystemButton
import com.example.producitivityapp.ui.theme.Danger
import com.example.producitivityapp.ui.theme.Gold
import com.example.producitivityapp.ui.theme.Ice
import com.example.producitivityapp.ui.theme.Muted
import com.example.producitivityapp.ui.theme.Success
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.exp
import kotlin.math.roundToInt

/** A shadow's card rating, 30–99, like a sports card's overall: grows fast early, slowly near the top. */
fun shadowRating(s: Shadow): Int = (30 + 69 * (1 - exp(-s.might / 650.0))).roundToInt().coerceIn(30, 99)

fun ShadowForm.short() = when (this) {
    ShadowForm.KNIGHT -> "KNT"; ShadowForm.GUARDIAN -> "GRD"; ShadowForm.ASSASSIN -> "ASN"; ShadowForm.MAGE -> "MAG"; ShadowForm.SCOUT -> "SCT"
}

private val cardDate = DateTimeFormatter.ofPattern("d MMM yyyy")
private val Mono = FontFamily.Monospace
private val Grave = Color(0xFF8A8F9C)
/** Width over height of every card, big or small. */
private const val CARD_RATIO = .62f

/** One card in the deck: a living shadow, or a fallen one with its place on the wall. */
class DeckCard(val shadow: Shadow, val fallen: FallenShadow? = null, val index: Int = -1) {
    val key get() = if (fallen == null) "s${shadow.id}" else "f$index"
}

/**
 * The shadow cards, opened with a spin-and-flip on the tapped one. Swipe sideways for the next card;
 * its edge peeks in from the side. Fallen shadows are greyed and cracked, with their death date and a
 * revive button.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ShadowDeckDialog(
    cards: List<DeckCard>,
    start: Int,
    army: Army,
    habits: List<Habit>,
    onDismiss: () -> Unit,
    onHeal: (Long) -> Unit = {},
    onRelease: (Long) -> Unit = {},
    onRename: (Long, String) -> Unit = { _, _ -> },
    onRevive: (Int) -> Unit = {},
) {
    if (cards.isEmpty()) return
    val open = remember { Animatable(0f) }
    val after = remember { Animatable(0f) }
    val pager = rememberPagerState(initialPage = start.coerceIn(0, cards.lastIndex)) { cards.size }
    val first = remember { cards[start.coerceIn(0, cards.lastIndex)] }
    var naming by remember { mutableStateOf<Pair<com.example.producitivityapp.data.ShadowSnap, String>?>(null) }
    val awake = remember(army) { ShadowLogic.active(army).map { it.id }.toSet() }

    LaunchedEffect(Unit) {
        SoundFx.play(Sfx.CARD_FLIP)
        Haptics.tick()
        launch { delay(380); SoundFx.play(Sfx.CARD_FLIP, rate = 1.15f, gain = .7f) }
        open.animateTo(1f, tween(950, easing = FastOutSlowInEasing))
        if (first.fallen == null) SoundFx.play(Sfx.CARD_REVEAL) else SoundFx.play(Sfx.SHADOW_FALL, gain = .4f)
        launch { delay(120); if (first.fallen == null) SoundFx.play(ShadowSound.accent(first.shadow.form), gain = .6f) }
        Haptics.impact()
        after.animateTo(1f, tween(1400, easing = LinearEasing))
    }
    // A new card settles in the middle.
    var settled by remember { mutableIntStateOf(pager.settledPage) }
    LaunchedEffect(pager.settledPage) {
        if (pager.settledPage == settled) return@LaunchedEffect
        settled = pager.settledPage
        SoundFx.play(Sfx.CARD_FLIP, rate = 1.1f, gain = .55f); Haptics.tick()
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val e = open.value
        val a = after.value
        val focus = cards.getOrNull(pager.currentPage) ?: cards.last()
        val tint = if (focus.fallen != null) Grave else gradeTint(focus.shadow.grade)
        BoxWithConstraints(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = .86f * easeOut(seg(e, 0f, .4f))))
                .clickable(remember { MutableInteractionSource() }, null) { onDismiss() },
        ) {
            // As big as the screen allows, leaving room for the buttons below and a peek at each side.
            val cardW = minOf(maxWidth * .80f, 380.dp, (maxHeight - 190.dp) * CARD_RATIO).coerceAtLeast(220.dp)
            val side = (maxWidth - cardW) / 2
            // The burst when the face lands.
            FullScreenCanvas {
                if (a > 0f) {
                    shockwave(seg(a, 0f, .5f), tint, size.minDimension * .7f)
                    magicCircle(size.minDimension * .46f, a * 40f, tint, .25f * (1 - seg(a, .3f, .7f)))
                }
            }
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                HorizontalPager(
                    pager, Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(horizontal = side), pageSpacing = 12.dp,
                    key = { cards.getOrNull(it)?.key ?: it }, verticalAlignment = Alignment.CenterVertically,
                ) { page ->
                    val c = cards.getOrNull(page) ?: return@HorizontalPager
                    val current = page == pager.currentPage
                    val opening = c.key == first.key
                    val cTint = if (c.fallen != null) Grave else gradeTint(c.shadow.grade)
                    Column(
                        Modifier.fillMaxWidth().then(if (current) Modifier else Modifier.clearAndSetSemantics {})
                            .verticalScroll(rememberScrollState()).padding(top = 12.dp, bottom = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        val turn = if (opening) (1 - e) * 540f else 0f
                        val showBack = (turn % 360f).let { it > 90f && it < 270f }
                        Box(
                            Modifier.width(cardW).aspectRatio(CARD_RATIO)
                                .graphicsLayer {
                                    cameraDistance = 16 * density
                                    if (opening && e < 1f) {
                                        rotationY = turn
                                        val sc = .35f + .65f * e
                                        scaleX = sc; scaleY = sc
                                        translationY = (1 - e) * 420.dp.toPx()
                                        alpha = seg(e, 0f, .15f)
                                    } else {
                                        // Cards at the sides shrink back and turn away a little, but keep their inner edge in view.
                                        val off = ((page - pager.currentPage) - pager.currentPageOffsetFraction).coerceIn(-1f, 1f)
                                        val far = kotlin.math.abs(off)
                                        transformOrigin = TransformOrigin(if (off > 0) 0f else if (off < 0) 1f else .5f, .5f)
                                        scaleX = 1 - .08f * far; scaleY = 1 - .12f * far
                                        rotationY = -16f * off
                                        alpha = (1 - .45f * far) * (if (opening) 1f else seg(e, .75f, .25f))
                                    }
                                }
                                .clickable(remember { MutableInteractionSource() }, null) {},
                        ) {
                            if (showBack) CardBack(cTint)
                            else CardFace(c.shadow, c.fallen, c.shadow.id in awake, cTint, habits, shine = if (opening) a else 1f, live = current)
                        }
                        Box(Modifier.width(cardW).padding(top = 12.dp).graphicsLayer {
                            val off = kotlin.math.abs((page - pager.currentPage) - pager.currentPageOffsetFraction)
                            alpha = seg(e, .85f, .15f) * (1 - off * 1.6f).coerceIn(0f, 1f)
                        }) {
                            CardActions(c, army, onHeal, onRelease, onRevive) { name ->
                                onRename(c.shadow.id, name)
                                if (name.isNotBlank()) naming = c.shadow.snap to name.trim()
                            }
                        }
                    }
                }
                // ---- where you are in the deck
                Row(Modifier.fillMaxWidth().padding(bottom = 6.dp).alpha(seg(e, .85f, .15f)), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    if (cards.size > 1) Text("‹  ${pager.currentPage + 1} / ${cards.size}  ›", fontFamily = Mono, fontSize = 13.sp, color = tint, modifier = Modifier.padding(end = 18.dp))
                    Text("CLOSE", style = MaterialTheme.typography.labelLarge, color = Muted, modifier = Modifier.clickable { onDismiss() }.padding(12.dp))
                }
            }
            naming?.let { (snap, name) -> ShadowNamedScene(snap, name) { naming = null } }
        }
    }
}

/** What you can do with a card. */
@Composable
private fun CardActions(c: DeckCard, army: Army, onHeal: (Long) -> Unit, onRelease: (Long) -> Unit, onRevive: (Int) -> Unit, onName: (String) -> Unit) {
    val s = c.shadow
    var confirmRelease by remember(c.key) { mutableStateOf(false) }
    var renaming by remember(c.key) { mutableStateOf(false) }
    var name by remember(c.key) { mutableStateOf(s.title) }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (c.fallen != null) {
            if (c.fallen.revivable) {
                val can = army.mana >= ShadowLogic.REVIVE_COST && ShadowLogic.hasRoom(army)
                SystemButton("Revive as a Soldier · ${ShadowLogic.REVIVE_COST} mana", {
                    SoundFx.play(Sfx.CLICK); onRevive(c.index)
                }, Modifier.fillMaxWidth(), enabled = can, accent = Void, playSound = false)
                if (!can) Text(
                    if (ShadowLogic.atFullSize(army)) "Your army is at full size." else if (!ShadowLogic.hasRoom(army)) "Not enough max mana." else "Needs ${ShadowLogic.REVIVE_COST} mana (you have ${army.mana}).",
                    style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 4.dp),
                )
            } else Text("Laid to rest. It stays at peace.", style = MaterialTheme.typography.labelSmall, color = Muted)
            return@Column
        }
        if (s.injured) SystemButton(
            "Heal · ${ShadowLogic.healCost(s)} mana", { SoundFx.play(Sfx.STAT_UP); onHeal(s.id) }, Modifier.fillMaxWidth(),
            enabled = army.mana >= ShadowLogic.healCost(s), accent = Success, playSound = false,
        )
        if (s.grade >= ShadowGrade.COMMANDER) {
            if (renaming) {
                SystemTextField(name, { name = it.take(24) }, "Name your ${s.grade.label}")
                SystemButton("Bestow name", { renaming = false; onName(name) },
                    Modifier.fillMaxWidth().padding(top = 6.dp), accent = Gold, playSound = false)
            } else SystemButton(if (s.title.isBlank()) "Give it a name" else "Rename", { renaming = true },
                Modifier.fillMaxWidth().padding(top = 6.dp), accent = Gold)
        }
        SystemButton(
            if (confirmRelease) "Tap again: release it forever" else "Release (returns ${s.grade.cost / 2} mana)",
            { if (confirmRelease) { SoundFx.play(Sfx.SHADOW_FALL, gain = .7f); onRelease(s.id) } else confirmRelease = true },
            Modifier.fillMaxWidth().padding(top = 6.dp), accent = Danger,
        )
    }
}

/** The back of every card: the realm's sigil. */
@Composable
private fun BoxScope.CardBack(tint: Color) {
    Box(
        Modifier.matchParentSize().graphicsLayer { rotationY = 180f }
            .background(Brush.verticalGradient(listOf(Color(0xFF140B2E), Color(0xFF05030C))))
            .border(3.dp, tint.copy(alpha = .8f)),
    ) {
        FullScreenCanvas {
            magicCircle(size.minDimension * .36f, 20f, tint, .8f)
            magicCircle(size.minDimension * .22f, -35f, Void, .6f)
            drawCircle(Brush.radialGradient(listOf(tint.copy(alpha = .35f), Color.Transparent)), size.minDimension * .5f)
        }
        Text("ARISE", fontFamily = Mono, fontWeight = FontWeight.Black, fontSize = 22.sp, letterSpacing = 8.sp,
            color = Ice.copy(alpha = .8f), modifier = Modifier.align(Alignment.Center))
    }
}

/**
 * The face: the shadow stands across most of the card, with its numbers laid over its feet.
 * [live] = the card in the middle (the peeking ones hold still).
 */
@Composable
private fun BoxScope.CardFace(s: Shadow, fallen: FallenShadow?, awake: Boolean, tint: Color, habits: List<Habit>, shine: Float, live: Boolean) {
    val dead = fallen != null
    val holo = s.grade >= ShadowGrade.COMMANDER && !dead
    val inf = rememberInfiniteTransition(label = "card")
    // One full turn of a repeating pattern, so the end meets the start without a jump.
    val phase = if (holo && live) inf.animateFloat(0f, 1f, infiniteRepeatable(tween(4600, easing = LinearEasing), RepeatMode.Restart), label = "holo") else null
    val clock = if (live && !dead) inf.animateFloat(0f, 600_000f, infiniteRepeatable(tween(600_000, easing = LinearEasing)), label = "smoke") else null
    Box(
        Modifier.matchParentSize()
            .background(Brush.verticalGradient(
                if (dead) listOf(Color(0xFF1F2026), Color(0xFF101116), Color(0xFF07070A))
                else listOf(Color(0xFF1C1140), Color(0xFF0B0620), Color(0xFF040209)),
            ))
            .border(3.dp, Brush.linearGradient(listOf(tint, tint.copy(alpha = .35f), tint)), androidx.compose.ui.graphics.RectangleShape)
            .then(if (dead) Modifier.cracked(s.seed, ember = Danger.takeIf { fallen.revivable }) else Modifier)
            .padding(3.dp)
            .border(1.dp, tint.copy(alpha = .35f))
            .drawWithContent {
                drawContent()
                val d = Offset(.857f, .515f)
                if (holo) {
                    val period = size.width * 1.45f
                    val o = d * (period * (phase?.value ?: .25f))
                    val none = Color.Transparent
                    drawRect(Brush.linearGradient(
                        0f to none, .26f to none, .38f to tint.copy(alpha = .13f), .47f to Color(0xFF8FE9FF).copy(alpha = .12f), .52f to Color.White.copy(alpha = .20f),
                        .58f to Color(0xFFFFB6F2).copy(alpha = .12f), .68f to tint.copy(alpha = .10f), .80f to none, 1f to none,
                        start = o, end = o + d * period, tileMode = TileMode.Repeated,
                    ), blendMode = BlendMode.Plus)
                } else if (shine > 0f && shine < 1f) {
                    // One sweep of light as the card lands, from fully off one corner to fully off the other.
                    val band = size.width * .34f
                    val length = size.width * d.x + size.height * d.y
                    val at = -band + (length + band * 2) * shine
                    drawRect(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = .13f), Color.Transparent), start = d * (at - band), end = d * (at + band)))
                }
            },
    ) {
        // ---- the art, behind everything
        FullScreenCanvas {
            drawCircle(Brush.radialGradient(listOf(tint.copy(alpha = if (dead) .14f else .38f), Color.Transparent), Offset(center.x, size.height * .38f), size.width * .62f),
                size.width * .62f, Offset(center.x, size.height * .38f))
            if (!dead) smokeColumns(.6f, clock?.value ?: 1200f, seed = s.seed, count = 8, alpha = .6f)
        }
        ShadowFigure(
            s.form, s.grade, s.seed, Modifier.align(Alignment.TopCenter).fillMaxWidth().fillMaxHeight(.75f).padding(top = 6.dp),
            dim = dead || (!awake && !s.injured), injured = s.injured, eyes = if (dead) 0f else 1f, animate = live && !dead,
        )
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(.48f)
            .background(Brush.verticalGradient(0f to Color.Transparent, .38f to Color(0xB3040209), .6f to Color(0xF0040209), 1f to Color(0xFF040209))))

        // ---- top corners: rating, position, stat
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.Top) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("${shadowRating(s)}", fontFamily = Mono, fontWeight = FontWeight.Black, fontSize = 34.sp, lineHeight = 34.sp,
                    color = Ice, style = MaterialTheme.typography.headlineMedium.copy(shadow = TextShadow(tint, blurRadius = 18f)))
                Text(s.form.short(), fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = tint, letterSpacing = 2.sp)
                Row(Modifier.padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    repeat(s.grade.ordinal + 1) { Box(Modifier.size(5.dp).background(tint)) }
                }
            }
            Spacer(Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.End) {
                Text(s.stat.name, fontFamily = Mono, fontWeight = FontWeight.Black, fontSize = 16.sp, color = tint)
                Text(s.grade.label.uppercase(), fontFamily = Mono, fontSize = 10.sp, color = Muted, letterSpacing = 1.sp)
                Text(
                    when { dead -> "FALLEN"; s.injured -> "INJURED"; awake -> "SUMMONED"; else -> "DORMANT" },
                    fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 10.sp, letterSpacing = 1.sp,
                    color = when { dead -> Danger.copy(alpha = .8f); s.injured -> Danger; awake -> Success; else -> Muted },
                    modifier = Modifier.padding(top = 3.dp),
                )
            }
        }

        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)) {
            // ---- name plate
            Column(
                Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(Color.Transparent, tint.copy(alpha = .24f), Color.Transparent))).padding(vertical = 3.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(s.displayName.uppercase(), fontFamily = Mono, fontWeight = FontWeight.Black, fontSize = 15.sp, lineHeight = 18.sp, letterSpacing = 2.sp, color = Ice,
                    textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("${s.form.label.uppercase()} · ${s.form.weapon}", fontFamily = Mono, fontSize = 10.sp, lineHeight = 13.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            // ---- the numbers, in two rows of three
            Row(Modifier.fillMaxWidth().padding(top = 5.dp)) {
                CardStat("MGT", "${s.might}", tint, Modifier.weight(1f)); CardStat("PWR", "${s.power}", tint, Modifier.weight(1f))
                CardStat("LOY", "${s.loyalty}", if (s.loyalty < 40) Danger else tint, Modifier.weight(1f))
            }
            Row(Modifier.fillMaxWidth()) {
                CardStat("DDS", "${s.kills}", tint, Modifier.weight(1f)); CardStat("MANA", "${s.grade.cost}", tint, Modifier.weight(1f))
                CardStat("BUFF", "+${(s.grade.buff * 100).roundToInt()}%", tint, Modifier.weight(1f))
            }
            // ---- its story
            Column(Modifier.fillMaxWidth().padding(top = 5.dp)) {
                CardLine("ARISEN", "${LocalDate.ofEpochDay(s.born).format(cardDate)} · ${s.source.label}")
                habits.find { it.id == s.habitId }?.let { CardLine("BOUND", it.name) }
                if (fallen != null) CardLine("FELL", LocalDate.ofEpochDay(fallen.day).format(cardDate), Danger.copy(alpha = .85f))
                Text(
                    "“${fallen?.reason ?: s.origin}”", fontFamily = Mono, fontSize = 10.sp, lineHeight = 13.sp,
                    color = if (fallen != null) Danger.copy(alpha = .7f) else Muted, textAlign = TextAlign.Center,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().padding(top = 3.dp),
                )
            }
        }
    }
}

@Composable
private fun CardStat(k: String, v: String, tint: Color, modifier: Modifier = Modifier) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center, modifier = modifier.padding(vertical = 1.dp)) {
        Text(v, fontFamily = Mono, fontWeight = FontWeight.Black, fontSize = 14.sp, lineHeight = 17.sp, color = Ice, modifier = Modifier.padding(end = 5.dp))
        Text(k, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 10.sp, color = tint.copy(alpha = .85f))
    }
}

@Composable
private fun CardLine(k: String, v: String, color: Color = Ice) {
    Row(Modifier.fillMaxWidth()) {
        Text(k, fontFamily = Mono, fontSize = 10.sp, lineHeight = 13.sp, color = Muted, modifier = Modifier.width(56.dp))
        Text(v, fontFamily = Mono, fontSize = 10.sp, lineHeight = 13.sp, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A small card for the Fallen Wall grid: tap to open the full card. */
@Composable
fun FallenMiniCard(f: FallenShadow, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val s = f.shadow
    Column(
        modifier.aspectRatio(CARD_RATIO)
            .background(Brush.verticalGradient(listOf(Color(0xFF17181D), Color(0xFF06060A))))
            .border(1.5.dp, Grave.copy(alpha = if (f.revivable) .7f else .35f))
            // Broken exactly like its full card.
            .cracked(s.seed, ember = Danger.takeIf { f.revivable })
            .clickable { SoundFx.play(Sfx.SELECT, gain = .5f); onClick() }
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth()) {
            Text("${shadowRating(s)}", fontFamily = Mono, fontWeight = FontWeight.Black, fontSize = 13.sp, color = Grave)
            Spacer(Modifier.weight(1f))
            Text(s.form.short(), fontFamily = Mono, fontSize = 9.sp, color = Grave)
        }
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.BottomCenter) {
            ShadowFigure(s.form, s.grade, s.seed, Modifier.fillMaxSize(.9f), dim = true, eyes = 0f, animate = false)
        }
        Text(s.displayName, fontFamily = Mono, fontSize = 9.sp, color = Ice.copy(alpha = .7f), maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        Text("† " + LocalDate.ofEpochDay(f.day).format(DateTimeFormatter.ofPattern("d MMM")), fontFamily = Mono, fontSize = 9.sp,
            color = Danger.copy(alpha = if (f.revivable) .75f else .4f))
    }
}
