package com.example.qldcourtalert

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.example.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CourtAlertScreenRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `validates required full name and court location before enabling schedule or saving`() {
        composeRule.waitForIdle()

        // Tapping Save Settings with blank fields should trigger validation errors
        composeRule.onNodeWithTag("save_settings_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("full_name_input").performScrollTo()
        composeRule.onNodeWithText("Full name is required.").assertIsDisplayed()

        composeRule.onNodeWithTag("court_location_input").performScrollTo()
        composeRule.onNodeWithText("Court location is required.").assertIsDisplayed()

        // Single-word name should prompt for first and last name
        composeRule.onNodeWithTag("full_name_input").performScrollTo().performTextInput("Jane")
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Please enter both first and last name (e.g., Jane Smith).")
            .assertIsDisplayed()

        // Trying to enable daily schedule while invalid keeps switch off
        composeRule.onNodeWithTag("schedule_daily_switch").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("schedule_daily_switch").assertIsOff()

        // Enter valid full name and select Brisbane quick location chip
        composeRule.onNodeWithTag("full_name_input").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("full_name_input").performTextInput("Jane Smith")
        composeRule.onNodeWithTag("quick_location_brisbane").performScrollTo().performClick()
        composeRule.waitForIdle()

        // Now schedule toggle should turn on cleanly
        composeRule.onNodeWithTag("schedule_daily_switch").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("schedule_daily_switch").assertIsOn()
    }

    @Test
    fun `toggling sms and email alert methods reveals respective input fields`() {
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("notify_sms_checkbox").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("phone_number_input").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("notify_email_checkbox").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("google_sender_guide_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("recipient_email_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("smtp_email_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("smtp_password_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("send_test_email_button").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `adding toggling and deleting multiple saved daily searches updates list and badge`() {
        composeRule.waitForIdle()

        // Add first search
        composeRule.onNodeWithTag("full_name_input").performScrollTo().performTextInput("Jane Smith")
        composeRule.onNodeWithTag("quick_location_brisbane").performScrollTo().performClick()
        composeRule.onNodeWithTag("schedule_daily_switch").performScrollTo()
        composeRule.onNodeWithTag("add_search_button").performClick()
        composeRule.waitForIdle()

        // Add second search
        composeRule.onNodeWithTag("full_name_input").performScrollTo().performTextInput("John Citizen")
        composeRule.onNodeWithTag("quick_location_southport").performScrollTo().performClick()
        composeRule.onNodeWithTag("schedule_daily_switch").performScrollTo()
        composeRule.onNodeWithTag("add_search_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("active_searches_badge")
            .performScrollTo()
            .assertTextEquals("2 ACTIVE")
        composeRule.onNodeWithTag("saved_search_item_0").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("saved_search_item_1").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("search_now_button")
            .performScrollTo()
            .assertTextContains("Run All (2)")

        // Pause the first saved search
        composeRule.onNodeWithTag("toggle_saved_search_0").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("active_searches_badge")
            .performScrollTo()
            .assertTextEquals("1 ACTIVE")

        // Delete the second saved search
        composeRule.onNodeWithTag("delete_saved_search_1").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("saved_search_item_1").assertDoesNotExist()
    }
}
