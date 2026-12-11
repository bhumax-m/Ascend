package com.example.producitivityapp

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import com.example.producitivityapp.data.Rank

/**
 * The home-screen icon follows the hunter's rank. Each rank is a launcher alias in the manifest;
 * exactly one is enabled. Switched only when the app goes to the background, because some
 * launchers briefly redraw (or close the app) when its icon changes.
 */
object RankIcon {
    private fun alias(ctx: Context, r: Rank) = ComponentName(ctx.packageName, "${ctx.packageName}.Rank${r.name}")

    /** The rank whose icon is showing now. */
    fun current(ctx: Context): Rank {
        val pm = ctx.packageManager
        return Rank.entries.firstOrNull { r ->
            when (pm.getComponentEnabledSetting(alias(ctx, r))) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> r == Rank.E
                else -> false
            }
        } ?: Rank.E
    }

    /** Shows [rank]'s icon. Does nothing if it already shows. Never throws. */
    fun apply(ctx: Context, rank: Rank) {
        runCatching {
            if (current(ctx) == rank) return
            val pm = ctx.packageManager
            // Enable the new one first so the app always has a launcher entry.
            pm.setComponentEnabledSetting(alias(ctx, rank), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
            Rank.entries.filter { it != rank }.forEach {
                pm.setComponentEnabledSetting(alias(ctx, it), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
            }
        }
    }
}
