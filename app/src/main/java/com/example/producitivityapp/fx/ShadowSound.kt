package com.example.producitivityapp.fx

import com.example.producitivityapp.data.Army
import com.example.producitivityapp.data.ShadowForm
import com.example.producitivityapp.data.ShadowLogic
import kotlinx.coroutines.delay

/**
 * The army changes how the app sounds. Big moments get a signature layer from the army's best
 * Commander (or, without one, its strongest shadow): a blade for Knights, a deep shield hit for
 * Guardians, a fast slash for Assassins, an arcane shimmer for Mages, wind and a bowstring for
 * Scouts. Marching feet join in as the army grows, one layer deeper at 4, 12 and 25 summoned shadows.
 */
object ShadowSound {
    @Volatile private var form: ShadowForm? = null
    @Volatile private var size = 0

    fun update(a: Army) {
        form = if (a.unlocked) ShadowLogic.signatureForm(a) else null
        size = if (a.unlocked) ShadowLogic.active(a).size else 0
    }

    val summoned get() = size

    fun accent(f: ShadowForm) = when (f) {
        ShadowForm.KNIGHT -> Sfx.ACCENT_KNIGHT
        ShadowForm.GUARDIAN -> Sfx.ACCENT_GUARDIAN
        ShadowForm.ASSASSIN -> Sfx.ACCENT_ASSASSIN
        ShadowForm.MAGE -> Sfx.ACCENT_MAGE
        ShadowForm.SCOUT -> Sfx.ACCENT_SCOUT
    }

    /** Plays the army's layer under a big moment (call from a cinematic's coroutine). */
    suspend fun layer(delayMs: Long = 450, gain: Float = 1f) {
        val f = form ?: return
        delay(delayMs)
        SoundFx.play(accent(f), gain = gain)
        marching(gain)
    }

    /** Just the marching feet, scaled to the army's size. */
    suspend fun marching(gain: Float = 1f) {
        if (size >= 4) { delay(220); SoundFx.play(Sfx.SHADOW_MARCH, gain = ((.25f + size / 40f) * gain).coerceAtMost(.8f)) }
        if (size >= 12) { delay(160); SoundFx.play(Sfx.SHADOW_MARCH, rate = .85f, gain = .5f * gain) }
        if (size >= 25) { delay(120); SoundFx.play(Sfx.SHADOW_MARCH, rate = .7f, gain = .45f * gain) }
    }
}
