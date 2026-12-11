package com.example.producitivityapp.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.producitivityapp.fx.Sfx
import com.example.producitivityapp.fx.SoundFx
import com.example.producitivityapp.ui.theme.Danger
import com.example.producitivityapp.ui.theme.Glow
import com.example.producitivityapp.ui.theme.Gold
import com.example.producitivityapp.ui.theme.Ice
import com.example.producitivityapp.ui.theme.Muted
import com.example.producitivityapp.ui.theme.Success
import com.example.producitivityapp.ui.theme.Violet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Built-in emblems. Index matches "preset:<n>". */
enum class Sigil(val label: String, val color: Color) {
    BLADE("Blade", Glow),
    SHIELD("Shield", Success),
    FLAME("Flame", Color(0xFFFF8A3D)),
    CRESCENT("Crescent", Violet),
    BOLT("Bolt", Gold),
    CROWN("Crown", Gold),
    EYE("Eye", Glow),
    WINGS("Wings", Ice),
    STAR("Star", Violet),
    CLAW("Claw", Danger),
    LEAF("Leaf", Success),
    GEM("Gem", Color(0xFF52D6FF)),
}

/** The hunter pictures that come with the app (tools/gen_portraits.py). Stored as "hunter:<name>". */
enum class HunterPortrait(val label: String, val res: Int) {
    HUNTER_MAN("Hunter", com.example.producitivityapp.R.drawable.hunter_hunter_man),
    HUNTER_WOMAN("Hunter", com.example.producitivityapp.R.drawable.hunter_hunter_woman),
    STUDENT_MAN("Student", com.example.producitivityapp.R.drawable.hunter_student_man),
    STUDENT_WOMAN("Student", com.example.producitivityapp.R.drawable.hunter_student_woman),
    CASUAL_MAN("Casual", com.example.producitivityapp.R.drawable.hunter_casual_man),
    CASUAL_WOMAN("Casual", com.example.producitivityapp.R.drawable.hunter_casual_woman);

    val key get() = "hunter:$name"
}

fun portraitFor(avatar: String): HunterPortrait? = avatar.removePrefix("hunter:").takeIf { avatar.startsWith("hunter:") }?.let { n -> HunterPortrait.entries.find { it.name == n } }

/** Stores the user's custom profile picture as a square 512px image in app storage. */
object AvatarStore {
    private const val FILE = "avatar.jpg"
    var image by mutableStateOf<ImageBitmap?>(null)
        private set
    private var loaded = false

    fun load(context: Context): ImageBitmap? {
        if (!loaded) {
            loaded = true
            val f = File(context.filesDir, FILE)
            if (f.exists()) image = BitmapFactory.decodeFile(f.path)?.asImageBitmap()
        }
        return image
    }

    /** Decodes, centre-crops and saves the picked image. Returns true on success. */
    suspend fun save(context: Context, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val src = ImageDecoder.createSource(context.contentResolver, uri)
            val bmp = ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                val scale = 1024f / maxOf(info.size.width, info.size.height)
                if (scale < 1f) decoder.setTargetSize((info.size.width * scale).toInt(), (info.size.height * scale).toInt())
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
            val side = minOf(bmp.width, bmp.height)
            val square = Bitmap.createBitmap(bmp, (bmp.width - side) / 2, (bmp.height - side) / 2, side, side)
            val out = Bitmap.createScaledBitmap(square, 512, 512, true)
            File(context.filesDir, FILE).outputStream().use { out.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            image = out.asImageBitmap()
            loaded = true
        }.isSuccess
    }
}

val HexShape = GenericShape { size, _ ->
    val cx = size.width / 2
    val cy = size.height / 2
    val r = minOf(size.width, size.height) / 2
    for (i in 0 until 6) {
        val a = (PI / 180 * (60 * i - 90)).toFloat()
        val x = cx + r * cos(a)
        val y = cy + r * sin(a)
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

fun sigilFor(avatar: String): Sigil? =
    avatar.removePrefix("preset:").toIntOrNull()?.let { Sigil.entries.getOrNull(it) }

/** The player's profile icon in a glowing hexagon frame. */
@Composable
fun Avatar(avatar: String, size: Dp, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val custom = if (avatar == "custom") AvatarStore.load(context) else null
    val portrait = portraitFor(avatar)
    val sigil = sigilFor(avatar) ?: Sigil.BLADE
    val frame = if (custom != null || portrait != null) Glow else sigil.color
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        if (portrait != null) {
            Canvas(Modifier.fillMaxSize()) { drawHex(Glow, stroke = false) }
            Image(androidx.compose.ui.res.painterResource(portrait.res), "Profile picture", Modifier.fillMaxSize().clip(HexShape), contentScale = ContentScale.Crop)
            Canvas(Modifier.fillMaxSize()) { drawHex(frame, stroke = true) }
        } else if (custom != null) {
            Image(custom, "Profile picture", Modifier.fillMaxSize().clip(HexShape), contentScale = ContentScale.Crop)
            Canvas(Modifier.fillMaxSize()) { drawHex(frame, stroke = true) }
        } else {
            SigilIcon(sigil, Modifier.fillMaxSize())
        }
    }
}

@Composable
fun SigilIcon(sigil: Sigil, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        drawHex(sigil.color, stroke = false)
        drawHex(sigil.color, stroke = true)
        val inset = size.minDimension * .18f
        val s = size.minDimension - inset * 2
        val o = Offset((size.width - s) / 2, (size.height - s) / 2)
        drawSigil(sigil, o, s, sigil.color)
    }
}

private fun DrawScope.drawHex(c: Color, stroke: Boolean) {
    val r = size.minDimension / 2 * if (stroke) .96f else 1f
    val p = Path()
    for (i in 0 until 6) {
        val a = (PI / 180 * (60 * i - 90)).toFloat()
        val pt = Offset(center.x + r * cos(a), center.y + r * sin(a))
        if (i == 0) p.moveTo(pt.x, pt.y) else p.lineTo(pt.x, pt.y)
    }
    p.close()
    if (stroke) drawPath(p, c, style = Stroke(size.minDimension * .045f))
    else drawPath(p, Brush.radialGradient(listOf(c.copy(alpha = .45f), Color(0xFF0B1730)), center, r))
}

private fun DrawScope.drawSigil(sigil: Sigil, o: Offset, s: Float, accent: Color) {
    fun pt(x: Float, y: Float) = Offset(o.x + x * s, o.y + y * s)
    fun poly(vararg xy: Float) = Path().apply {
        for (i in xy.indices step 2) {
            val p = pt(xy[i], xy[i + 1])
            if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
        }
        close()
    }
    fun Path.m(x: Float, y: Float) = pt(x, y).let { moveTo(it.x, it.y) }
    fun Path.l(x: Float, y: Float) = pt(x, y).let { lineTo(it.x, it.y) }
    fun Path.q(x1: Float, y1: Float, x2: Float, y2: Float) {
        val a = pt(x1, y1); val b = pt(x2, y2); quadraticTo(a.x, a.y, b.x, b.y)
    }
    fun Path.c(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) {
        val a = pt(x1, y1); val b = pt(x2, y2); val d = pt(x3, y3); cubicTo(a.x, a.y, b.x, b.y, d.x, d.y)
    }

    val ink = Color.White
    val glow = accent.copy(alpha = .5f)
    val line = Stroke(s * .07f, cap = StrokeCap.Round)
    fun fill(p: Path) {
        drawPath(p, glow, style = Stroke(s * .08f))
        drawPath(p, ink)
    }

    when (sigil) {
        Sigil.BLADE -> {
            fill(poly(.5f, .02f, .58f, .14f, .58f, .62f, .42f, .62f, .42f, .14f))
            fill(poly(.24f, .62f, .76f, .62f, .76f, .69f, .24f, .69f))
            fill(poly(.46f, .69f, .54f, .69f, .54f, .88f, .46f, .88f))
            drawCircle(ink, s * .05f, pt(.5f, .93f))
        }
        Sigil.SHIELD -> {
            val p = Path().apply { m(.5f, .04f); l(.88f, .18f); c(.88f, .55f, .75f, .8f, .5f, .96f); c(.25f, .8f, .12f, .55f, .12f, .18f); close() }
            fill(p)
            val chev = Path().apply { m(.3f, .42f); l(.5f, .58f); l(.7f, .42f) }
            drawPath(chev, accent, style = line)
        }
        Sigil.FLAME -> {
            val p = Path().apply {
                m(.5f, .02f); c(.66f, .26f, .9f, .42f, .82f, .68f); c(.76f, .86f, .64f, .96f, .5f, .96f)
                c(.34f, .96f, .2f, .86f, .18f, .68f); c(.16f, .5f, .32f, .4f, .36f, .24f)
                c(.42f, .38f, .46f, .46f, .54f, .5f); c(.48f, .34f, .44f, .18f, .5f, .02f); close()
            }
            fill(p)
            val inner = Path().apply { m(.5f, .5f); c(.62f, .62f, .66f, .78f, .5f, .88f); c(.36f, .8f, .38f, .64f, .5f, .5f); close() }
            drawPath(inner, accent)
        }
        Sigil.CRESCENT -> {
            val a = Path().apply { addOval(Rect(pt(.08f, .08f), pt(.92f, .92f))) }
            val b = Path().apply { addOval(Rect(pt(.3f, .0f), pt(1.06f, .76f))) }
            fill(Path().apply { op(a, b, PathOperation.Difference) })
            drawCircle(ink, s * .05f, pt(.78f, .7f))
        }
        Sigil.BOLT -> fill(poly(.6f, .0f, .2f, .56f, .46f, .56f, .36f, 1f, .82f, .4f, .54f, .4f, .66f, .0f))
        Sigil.CROWN -> {
            fill(poly(.08f, .74f, .08f, .3f, .3f, .5f, .5f, .14f, .7f, .5f, .92f, .3f, .92f, .74f))
            fill(poly(.08f, .8f, .92f, .8f, .92f, .9f, .08f, .9f))
            listOf(.08f to .26f, .5f to .1f, .92f to .26f).forEach { (x, y) -> drawCircle(ink, s * .05f, pt(x, y)) }
        }
        Sigil.EYE -> {
            val lens = Path().apply { m(.02f, .5f); q(.5f, .02f, .98f, .5f); q(.5f, .98f, .02f, .5f); close() }
            fill(lens)
            drawCircle(accent, s * .2f, pt(.5f, .5f))
            drawCircle(Color(0xFF05070F), s * .09f, pt(.5f, .5f))
            drawCircle(ink, s * .035f, pt(.56f, .44f))
        }
        Sigil.WINGS -> {
            val left = Path().apply { m(.48f, .62f); c(.36f, .22f, .12f, .14f, .0f, .22f); c(.12f, .34f, .12f, .48f, .06f, .6f); c(.2f, .58f, .16f, .74f, .3f, .76f); c(.38f, .74f, .44f, .7f, .48f, .62f); close() }
            val right = Path().apply { m(.52f, .62f); c(.64f, .22f, .88f, .14f, 1f, .22f); c(.88f, .34f, .88f, .48f, .94f, .6f); c(.8f, .58f, .84f, .74f, .7f, .76f); c(.62f, .74f, .56f, .7f, .52f, .62f); close() }
            fill(left); fill(right)
            drawCircle(ink, s * .06f, pt(.5f, .7f))
        }
        Sigil.STAR -> {
            val p = Path()
            for (i in 0 until 10) {
                val r = if (i % 2 == 0) .5f else .2f
                val a = (PI / 5 * i - PI / 2).toFloat()
                val x = .5f + r * cos(a); val y = .54f + r * sin(a)
                if (i == 0) p.m(x, y) else p.l(x, y)
            }
            p.close()
            fill(p)
        }
        Sigil.CLAW -> {
            listOf(.22f, .5f, .78f).forEachIndexed { i, x ->
                val p = Path().apply { m(x - .1f, .08f + i % 2 * .04f); q(x + .12f, .5f, x - .06f, .94f - i % 2 * .04f) }
                drawPath(p, glow, style = Stroke(s * .14f, cap = StrokeCap.Round))
                drawPath(p, ink, style = Stroke(s * .08f, cap = StrokeCap.Round))
            }
        }
        Sigil.LEAF -> {
            val p = Path().apply { m(.5f, .98f); c(.04f, .7f, .1f, .2f, .5f, .02f); c(.9f, .2f, .96f, .7f, .5f, .98f); close() }
            fill(p)
            val vein = Path().apply { m(.5f, .9f); l(.5f, .18f) }
            drawPath(vein, accent, style = Stroke(s * .05f, cap = StrokeCap.Round))
            listOf(.4f, .58f, .74f).forEach { y ->
                drawLine(accent, pt(.5f, y), pt(.32f, y - .14f), s * .035f, StrokeCap.Round)
                drawLine(accent, pt(.5f, y), pt(.68f, y - .14f), s * .035f, StrokeCap.Round)
            }
        }
        Sigil.GEM -> {
            fill(poly(.26f, .18f, .74f, .18f, .96f, .4f, .5f, .96f, .04f, .4f))
            val facets = Stroke(s * .035f)
            drawLine(accent, pt(.04f, .4f), pt(.96f, .4f), facets.width)
            drawLine(accent, pt(.26f, .18f), pt(.36f, .4f), facets.width)
            drawLine(accent, pt(.74f, .18f), pt(.64f, .4f), facets.width)
            drawLine(accent, pt(.36f, .4f), pt(.5f, .96f), facets.width)
            drawLine(accent, pt(.64f, .4f), pt(.5f, .96f), facets.width)
        }
    }
}

/** The hunter pictures in rows of three; tap one to choose it. */
@Composable
fun PortraitGrid(choice: String, onPick: (String) -> Unit) {
    HunterPortrait.entries.chunked(3).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            row.forEach { p ->
                val sel = choice == p.key
                Box(
                    Modifier.padding(4.dp).size(76.dp)
                        .border(if (sel) 2.dp else 1.dp, if (sel) Glow else Glow.copy(alpha = .2f))
                        .background(if (sel) Glow.copy(alpha = .12f) else Color.Transparent)
                        .clickable { SoundFx.play(Sfx.SELECT, gain = .7f); onPick(p.key) }
                        .padding(5.dp),
                ) { Avatar(p.key, 66.dp) }
            }
        }
    }
}

/** Choose a preset emblem, or upload a picture from the device. */
@Composable
fun AvatarPicker(current: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var choice by remember { mutableStateOf(current) }
    var error by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            if (AvatarStore.save(context, uri)) {
                SoundFx.play(Sfx.SELECT)
                choice = "custom"
                error = null
            } else {
                SoundFx.play(Sfx.DENY)
                error = "That image couldn't be loaded."
            }
        }
    }

    SystemDialog(
        title = "Profile Icon",
        onDismiss = onDismiss,
        confirmText = "Equip",
        dismissText = "Cancel",
        onConfirm = { onPick(choice); onDismiss() },
    ) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Avatar(choice, 96.dp) }
        Spacer(Modifier.height(6.dp))
        Text(
            if (choice == "custom") "Custom image" else portraitFor(choice)?.label?.uppercase() ?: (sigilFor(choice) ?: Sigil.BLADE).label.uppercase(),
            style = MaterialTheme.typography.labelLarge, color = Ice,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
        Spacer(Modifier.height(12.dp))
        SystemButton(
            if (AvatarStore.image != null) "Upload a different photo" else "Use a photo from your gallery",
            { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            Modifier.fillMaxWidth(),
            accent = Violet,
        )
        Text("Or a hunter:", style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
        PortraitGrid(choice) { choice = it }
        Text("Or choose an emblem:", style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
        Sigil.entries.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                row.forEach { sg ->
                    val key = "preset:${sg.ordinal}"
                    val sel = choice == key
                    Box(
                        Modifier
                            .padding(4.dp)
                            .size(58.dp)
                            .border(if (sel) 2.dp else 0.dp, if (sel) sg.color else Color.Transparent)
                            .background(if (sel) sg.color.copy(alpha = .12f) else Color.Transparent)
                            .clickable { SoundFx.play(Sfx.SELECT, gain = .7f); choice = key }
                            .padding(5.dp),
                    ) { SigilIcon(sg, Modifier.fillMaxSize()) }
                }
            }
        }
        error?.let { Text(it, color = Danger, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 6.dp)) }
        if (AvatarStore.image != null && choice != "custom") {
            Text(
                "Use my uploaded image",
                color = Muted, style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(top = 8.dp).clickable { SoundFx.play(Sfx.SELECT); choice = "custom" },
            )
        }
    }
}
