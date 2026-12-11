package com.example.producitivityapp.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.producitivityapp.data.Army
import com.example.producitivityapp.data.Shadow
import com.example.producitivityapp.data.ShadowForm
import com.example.producitivityapp.data.ShadowGrade

/**
 * App themes, earned through the army. A class's theme unlocks once you have a shadow of that
 * class at Knight rank or higher; the Monarch's theme needs a Marshal. A theme recolours the whole
 * app and can stand its commander (your best shadow of that class) in the background of every page.
 */
enum class AppTheme(val label: String, val blurb: String, val glow: Long, val glowSoft: Long, val deep: Long, val form: ShadowForm?) {
    SYSTEM("The System", "The System's own electric blue.", 0xFF3FA9FF, 0xFF1E6FD9, 0xFF0A1226, null),
    KNIGHT("Shadow Knight", "Violet flame. Embers rise behind your Knight.", 0xFF9C72FF, 0xFF6A45D9, 0xFF110C26, ShadowForm.KNIGHT),
    GUARDIAN("Verdant Ward", "Green wards pulse around your Guardian.", 0xFF5BEA6E, 0xFF2E9E4A, 0xFF07170F, ShadowForm.GUARDIAN),
    ASSASSIN("Nightshade", "Magenta dusk. Smoke drifts where your Assassin waits.", 0xFFE05CFF, 0xFF9A35C4, 0xFF160A1F, ShadowForm.ASSASSIN),
    MAGE("Abyssal Arcana", "Deep blue. Runes turn behind your Mage.", 0xFF5B7BFF, 0xFF3247C4, 0xFF080C26, ShadowForm.MAGE),
    SCOUT("Tidewind", "Teal winds sweep past your Scout.", 0xFF3FE0D0, 0xFF1F9E94, 0xFF06171A, ShadowForm.SCOUT),
    MONARCH("Monarch", "Gold. Your Marshal stands crowned in light.", 0xFFFFC94D, 0xFFC28A1E, 0xFF15110A, null);

    /** What unlocks it, in words. */
    val requirement get() = when {
        this == SYSTEM -> "Always yours."
        this == MONARCH -> "Raise any shadow to Marshal."
        else -> "Have a ${form!!.label} of Knight rank or higher."
    }
}

/** The theme in use. Colours throughout the app read from it, so changing it recolours everything. */
object ThemeState {
    /** The theme the player picked (it may be locked again if its shadows are lost). */
    var chosen by mutableStateOf(AppTheme.SYSTEM)
    /** The theme shown: [chosen] if unlocked, else the System's. */
    var current by mutableStateOf(AppTheme.SYSTEM)
    /** Stand the theme's commander in the background of the main pages. */
    var backdrop by mutableStateOf(true)
    /** Developer panel: every theme unlocked for testing. */
    var unlockAll by mutableStateOf(false)
}

object Themes {
    fun unlocked(t: AppTheme, army: Army): Boolean = ThemeState.unlockAll || when {
        t == AppTheme.SYSTEM -> true
        t == AppTheme.MONARCH -> army.shadows.any { it.grade == ShadowGrade.MARSHAL }
        else -> army.shadows.any { it.form == t.form && it.grade >= ShadowGrade.KNIGHT }
    }

    /** The shadow a theme shows: your best of its class (any class for the Monarch: a Marshal). */
    fun commander(t: AppTheme, army: Army): Shadow? {
        val pool = when {
            t == AppTheme.MONARCH -> army.shadows.filter { it.grade == ShadowGrade.MARSHAL }
            t.form != null -> army.shadows.filter { it.form == t.form }
            else -> emptyList()
        }
        return pool.maxWithOrNull(compareBy<Shadow> { it.grade.ordinal }.thenBy { it.might })
    }

    /** The theme the app shows: the chosen one if it's (still) unlocked, otherwise the System's. */
    fun effective(chosen: AppTheme, army: Army) = if (unlocked(chosen, army)) chosen else AppTheme.SYSTEM
}
