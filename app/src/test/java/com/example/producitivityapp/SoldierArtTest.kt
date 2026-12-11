package com.example.producitivityapp

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import com.example.producitivityapp.data.ShadowForm
import com.example.producitivityapp.data.ShadowGrade
import com.example.producitivityapp.fx.ShadowFigure
import com.example.producitivityapp.fx.ShadowSprites
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The soldier pictures load and draw. Also leaves a contact sheet in build/reports/soldiers.png. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w720dp-h1100dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SoldierArtTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun everyRankHasItsPictureAtThreeSizes() {
        val res = rule.activity.resources
        ShadowGrade.entries.forEach { g ->
            val art = ShadowSprites.of(res, g)
            assertEquals("$g", listOf(768, 384, 192), art.body.map { it.height })
            assertEquals("$g", if (g == ShadowGrade.SOLDIER) 0 else 3, art.glow.size)
        }
        assertEquals(192, ShadowSprites.pick(ShadowSprites.of(res, ShadowGrade.MARSHAL).body, 100f)!!.height)
        assertEquals(768, ShadowSprites.pick(ShadowSprites.of(res, ShadowGrade.MARSHAL).body, 900f)!!.height)
    }

    @Test fun drawsEveryClassAndRank() {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            Column(Modifier.fillMaxSize().background(Color(0xFF080512))) {
                ShadowGrade.entries.forEach { g ->
                    Row { ShadowForm.entries.forEach { f -> ShadowFigure(f, g, f.ordinal * 31 + g.ordinal * 7, Modifier.size(118.dp, 176.dp)) } }
                }
                Row {
                    ShadowFigure(ShadowForm.KNIGHT, ShadowGrade.KNIGHT, 3, Modifier.size(118.dp, 176.dp), dim = true)
                    ShadowFigure(ShadowForm.KNIGHT, ShadowGrade.KNIGHT, 3, Modifier.size(118.dp, 176.dp), injured = true)
                    ShadowFigure(ShadowForm.MAGE, ShadowGrade.COMMANDER, 4, Modifier.size(118.dp, 176.dp), rise = .5f)
                    ShadowFigure(ShadowForm.GUARDIAN, ShadowGrade.ELITE, 5, Modifier.size(68.dp, 96.dp))
                    ShadowFigure(ShadowForm.SCOUT, ShadowGrade.MARSHAL, 6, Modifier.size(52.dp, 116.dp))
                }
            }
        }
        rule.mainClock.advanceTimeBy(600)
        val view = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(Canvas(bmp)) }
        File("build/reports").mkdirs()
        File("build/reports/soldiers.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        // Something other than the backdrop was drawn in each row.
        (0 until 5).forEach { row ->
            val colours = (0 until 590 step 3).flatMap { x -> (20..160 step 4).map { y -> bmp.getPixel(x, row * 176 + y) } }.toSet()
            assertTrue("row $row: ${colours.size}", colours.size > 200)
        }
    }
}
