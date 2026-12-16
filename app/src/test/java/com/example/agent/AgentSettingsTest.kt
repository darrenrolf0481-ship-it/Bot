package com.example.agent

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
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
        compose.onNodeWithText("Enable local agents").performScrollTo().performClick()
        val listening = compose.onNodeWithText("Listening on 127.0.0.1", substring = true)
        compose.waitUntil(20_000) { runCatching { listening.fetchSemanticsNode() }.isSuccess }
        listening.performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Disable local agents").performScrollTo().performClick()
        listening.assertDoesNotExist()
        compose.onNodeWithText("Enable local agents").assertExists()
    }
}
