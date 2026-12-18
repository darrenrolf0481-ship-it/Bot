package com.example.agent

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.MainActivity
import com.google.firebase.FirebaseApp
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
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
        // All 3 lanes (Admin, Mama Office, Seven Office) start OFF. Enable Mama Office (index 1).
        compose.onAllNodesWithText("Mint & Enable")[1].performScrollTo().performClick()
        val activeStatus = compose.onNodeWithText("MAMA_OFFICE active", substring = true)
        compose.waitUntil(20_000) { runCatching { activeStatus.fetchSemanticsNode() }.isSuccess }
        activeStatus.performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Copy Key-In").performScrollTo().assertIsDisplayed()
        compose.onAllNodesWithText("Revoke & Close").onFirst().performScrollTo().performClick()
        activeStatus.assertDoesNotExist()
    }
}
