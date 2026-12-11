package com.example.producitivityapp

import com.example.producitivityapp.guard.YtGuardService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The lock service must stay away from payment apps, or UPI apps refuse to open. */
class LockScopeTest {
    private val paymentApps = listOf(
        "com.google.android.apps.nbu.paisa.user", "com.phonepe.app", "net.one97.paytm", "in.org.npci.upiapp",
        "in.amazon.mShop.android.shopping", "com.sbi.upi", "com.csam.icici.bank.imobile", "com.snapwork.hdfc",
    )

    @Test fun paymentAppsAreNeverWatched() {
        listOf(true, false).forEach { adult ->
            val watched = YtGuardService.watchedPackages(adult)
            paymentApps.forEach { assertFalse(it, it in watched) }
        }
    }

    @Test fun browsersAreWatchedOnlyWithTheBlockerOn() {
        assertFalse("com.android.chrome" in YtGuardService.watchedPackages(false))
        assertTrue("com.android.chrome" in YtGuardService.watchedPackages(true))
        assertTrue("com.google.android.youtube" in YtGuardService.watchedPackages(false))
    }

    @Test fun theManifestListCoversEverythingTheCodeWatches() {
        val xml = File("src/main/res/xml/yt_guard_service.xml").readText()
        val listed = Regex("android:packageNames=\"([^\"]+)\"").find(xml)!!.groupValues[1].split(',').map { it.trim() }.toSet()
        assertEquals(YtGuardService.watchedPackages(true), listed)
    }
}
