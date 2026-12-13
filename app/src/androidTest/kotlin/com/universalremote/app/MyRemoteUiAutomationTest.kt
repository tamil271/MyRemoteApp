package com.universalremote.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MyRemoteUiAutomationTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private fun navigateToHomeDashboard() {
        composeRule.waitUntil(timeoutMillis = 15_000) {
            composeRule.onAllNodesWithText("Get Started", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() ||
                composeRule.onAllNodesWithText("My Remotes", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        if (composeRule.onAllNodesWithText("Get Started", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onNodeWithText("Get Started", useUnmergedTree = true).performClick()
        }
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText("My Remotes", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun appLaunchesAndReachesHomeDashboard() {
        navigateToHomeDashboard()
        composeRule.onNodeWithText("My Remotes").assertIsDisplayed()
        composeRule.onNodeWithText("Add Device", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun navigationBetweenHomeDiscoverySettingsAndAdvancedWorks() {
        navigateToHomeDashboard()

        // Home -> Add Device (Discovery)
        composeRule.onNodeWithText("Add Device", useUnmergedTree = true).performClick()
        composeRule.waitUntil(timeoutMillis = 3_000) {
            composeRule.onAllNodesWithText("Wi-Fi Scan").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Wi-Fi Scan").assertIsDisplayed()
        composeRule.onNodeWithText("Bluetooth").assertIsDisplayed()
        composeRule.onNodeWithText("Manual / IR").assertIsDisplayed()

        composeRule.onNodeWithText("Manual / IR").performClick()
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000) {
            composeRule.onAllNodesWithText("My Remotes").fetchSemanticsNodes().isNotEmpty()
        }

        // Home -> Settings -> Advanced Settings -> Diagnostics -> Back -> Back
        composeRule.onNodeWithContentDescription("Settings").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000) {
            composeRule.onAllNodesWithText("Advanced Settings").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Advanced Settings").performClick()
        composeRule.onNodeWithText("Hardware & Connection Diagnostics").performClick()
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.onNodeWithText("My Remotes").assertIsDisplayed()
    }

    @Test
    fun settingsThemeChipsAreInteractive() {
        navigateToHomeDashboard()

        composeRule.onNodeWithContentDescription("Settings").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000) {
            composeRule.onAllNodesWithText("DARK").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("DARK").performClick()
        composeRule.onNodeWithText("SYSTEM").performClick()
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.onNodeWithText("My Remotes").assertIsDisplayed()
    }
}
