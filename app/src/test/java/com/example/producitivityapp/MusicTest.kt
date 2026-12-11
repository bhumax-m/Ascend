package com.example.producitivityapp

import com.example.producitivityapp.fx.Composer
import com.example.producitivityapp.fx.PIECES
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class MusicTest {
    @Test fun everyPieceComposesSensibly() {
        PIECES.forEach { p ->
            repeat(20) { seed ->
                val (notes, len) = Composer.compose(p, Random(seed))
                assertTrue(p.name, notes.size in 60..600)
                assertTrue(p.name, len in 50f..240f)
                assertTrue(p.name, notes.zipWithNext().all { (a, b) -> a.t <= b.t })
                assertTrue(p.name, notes.all { it.midi in 28..96 && it.vel in .05f..0.9f && it.t < len })
            }
        }
    }
}
