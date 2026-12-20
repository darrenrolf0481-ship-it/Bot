package com.example.agent

import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.MainActivity
import com.google.firebase.FirebaseApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp")
class AgentSettingsTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun localBuildStartsWithControlOffAndCanRevokeAccess() {
        assumeTrue(FirebaseApp.getApps(compose.activity).isEmpty())
        compose.onNodeWithTag("settings_button").performClick()
        // Always-On starts OFF by default.
        compose.onNodeWithTag("office_always_on_switch").performScrollTo().assertIsOff()
        // All 3 lanes (Admin, Mama Office, Seven Office) start OFF. Enable Mama Office (index 1).
        compose.onAllNodesWithText("Mint & Enable")[1].performScrollTo().performClick()
        val activeStatus = compose.onNodeWithText("MAMA_OFFICE active", substring = true)
        compose.waitUntil(20_000) { runCatching { activeStatus.fetchSemanticsNode() }.isSuccess }
        activeStatus.performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Copy Key-In").performScrollTo().assertIsDisplayed()
        compose.onAllNodesWithText("Revoke & Close").onFirst().performScrollTo().performClick()
        activeStatus.assertDoesNotExist()
    }

    @Test
    fun alwaysOnBackgroundSurvivesActivityDestroyAndRecentsSwipeAndStopsCleanly() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        try {
            // 1. When Always-On is ON, OfficeProcessHost preserves the workspace owner across Activity destroy.
            OfficeProcessHost.setAlwaysOnEnabled(true)
            val ownerBefore = OfficeProcessHost.viewModelStoreOwnerFor("local", local = true)
            OfficeProcessHost.onMainActivityDestroyed(ctx)
            val ownerAfter = OfficeProcessHost.viewModelStoreOwnerFor("local", local = true)
            assertSame("Workspace owner must survive Activity destroy while Always-On is ON", ownerBefore, ownerAfter)

            // 2. KeepAliveService started in Always-On mode does NOT revoke lanes on Recents swipe (onTaskRemoved).
            var revokedCount = 0
            OfficeLaneKeepAliveService.registerRevokeCallback { revokedCount++ }
            val startIntent = Intent(ctx, OfficeLaneKeepAliveService::class.java).apply {
                putExtra("extra_lanes_summary", "Mama Office, Seven Office")
                putExtra("extra_always_on", true)
            }
            val serviceController = Robolectric.buildService(OfficeLaneKeepAliveService::class.java, startIntent)
            val service = serviceController.create().startCommand(0, 1).get()
            assertTrue(OfficeLaneKeepAliveService.isAlwaysOnActive())
            service.onTaskRemoved(Intent())
            assertEquals("onTaskRemoved must NOT revoke lanes while Always-On is ON", 0, revokedCount)

            // 3. Switching Always-On OFF restores cleanup on Activity destroy & Recents swipe.
            OfficeProcessHost.setAlwaysOnEnabled(false)
            OfficeLaneKeepAliveService.syncState(ctx, listOf(OfficeLane.MAMA), alwaysOn = false)
            assertFalse(OfficeLaneKeepAliveService.isAlwaysOnActive())
            service.onTaskRemoved(Intent())
            assertEquals("onTaskRemoved must revoke lanes when Always-On is OFF", 1, revokedCount)

            OfficeProcessHost.onMainActivityDestroyed(ctx)
            val freshOwner = OfficeProcessHost.viewModelStoreOwnerFor("local", local = true)
            assertNotSame("Workspace owner must clear on destroy when Always-On is OFF", ownerBefore, freshOwner)

            // 4. Sign-out (clearAll) ALWAYS clears workspace even when Always-On was ON.
            OfficeProcessHost.setAlwaysOnEnabled(true)
            val beforeSignOut = OfficeProcessHost.viewModelStoreOwnerFor("user1", local = false)
            OfficeProcessHost.clearAll(ctx)
            val afterSignOut = OfficeProcessHost.viewModelStoreOwnerFor("user1", local = false)
            assertNotSame("Sign-out clearAll must always tear down workspace", beforeSignOut, afterSignOut)
        } finally {
            OfficeLaneKeepAliveService.registerRevokeCallback(null)
            OfficeLaneKeepAliveService.registerStopAlwaysOnCallback(null)
            OfficeProcessHost.setAlwaysOnEnabled(false)
            OfficeProcessHost.clearAll(ctx)
        }
    }

    @Test
    fun alwaysOnSwitchTogglesOnAndOffInSettingsUi() {
        assumeTrue(FirebaseApp.getApps(compose.activity).isEmpty())
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        try {
            // Grant POST_NOTIFICATIONS in Robolectric so the switch toggles directly without blocking on system dialog.
            val shadowApp = org.robolectric.Shadows.shadowOf(ctx as android.app.Application)
            shadowApp.grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)

            compose.onNodeWithTag("settings_button").performClick()
            val toggle = compose.onNodeWithTag("office_always_on_switch")
            toggle.performScrollTo().assertIsOff()
            toggle.performClick()
            toggle.assertIsOn()
            compose.onNodeWithTag("office_always_on_status").performScrollTo().assertIsDisplayed()
            assertTrue(OfficeProcessHost.isAlwaysOnEnabled())

            // Toggle back OFF so state is clean.
            toggle.performClick()
            toggle.assertIsOff()
            assertFalse(OfficeProcessHost.isAlwaysOnEnabled())
        } finally {
            OfficeProcessHost.setAlwaysOnEnabled(false)
            OfficeProcessHost.clearAll(ctx)
        }
    }
}
