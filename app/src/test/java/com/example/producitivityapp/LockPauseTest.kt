package com.example.producitivityapp

import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.example.producitivityapp.guard.AppGuard
import com.example.producitivityapp.guard.LockPause
import com.example.producitivityapp.guard.YtGuardService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** A payment pause must end with the lock back on, not left off by accident. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LockPauseTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val me = android.content.ComponentName(ctx, YtGuardService::class.java).flattenToString()

    @Before fun setUp() {
        AppGuard.init(ctx)
        shadowOf(ctx).grantPermissions(android.Manifest.permission.WRITE_SECURE_SETTINGS)
        Settings.Secure.putString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, "other.app/.Svc:$me")
        LockPause.clear(ctx)
    }

    @Test fun pausingSwitchesTheLockOffAndTheAlarmSwitchesItBackOn() {
        assertTrue(AppGuard.serviceEnabled(ctx))
        assertTrue(LockPause.pause(ctx, 5, now = 1_000L))
        assertFalse(AppGuard.serviceEnabled(ctx))
        // Other accessibility services are left alone.
        assertEquals("other.app/.Svc", Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES))
        assertEquals(1_000L + 5 * 60_000L, LockPause.pausedUntil(ctx))
        LockPause.onAlarm(ctx, null)
        assertTrue(AppGuard.serviceEnabled(ctx))
        assertFalse(LockPause.paused(ctx))
    }

    @Test fun openingAscendAfterThePauseSwitchesItBackOn() {
        LockPause.pause(ctx, 2, now = 0L)
        LockPause.onAppOpened(ctx, now = 60_000L)          // still within the pause
        assertFalse(AppGuard.serviceEnabled(ctx))
        LockPause.onAppOpened(ctx, now = 3 * 60_000L)      // over
        assertTrue(AppGuard.serviceEnabled(ctx))
        assertFalse(LockPause.overdue(ctx))
    }

    @Test fun withoutThePermissionItKeepsNagging() {
        LockPause.pause(ctx, 2, now = 0L)
        shadowOf(ctx).denyPermissions(android.Manifest.permission.WRITE_SECURE_SETTINGS)
        LockPause.onAlarm(ctx, null)
        assertFalse(AppGuard.serviceEnabled(ctx))
        assertTrue(LockPause.paused(ctx))                    // still tracked, so the nags continue
        assertTrue(LockPause.overdue(ctx, now = 10 * 60_000L))
        assertTrue(shadowOf(ctx.getSystemService(android.app.AlarmManager::class.java)).nextScheduledAlarm != null)
    }
}
