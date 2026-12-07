package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.example.ui.SigLinkTacApp
import com.example.ui.theme.SigLinkTacTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ExampleRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `app_name matches Location Finder RR, 1 Sig Bn`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Location Finder RR, 1 Sig Bn", appName)
    }

    @Test
    fun `link planner calculates distance from Side A and Side B lat lon and switches tabs`() {
        composeTestRule.setContent {
            SigLinkTacTheme {
                SigLinkTacApp()
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("terminal_a_lat_input")
            .performTextReplacement("23.810331")
        composeTestRule.onNodeWithTag("terminal_a_lon_input")
            .performTextReplacement("90.412518")

        composeTestRule.onNodeWithTag("link_planner_list").performScrollToIndex(1)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("terminal_b_lat_input")
            .performTextReplacement("22.356851")
        composeTestRule.onNodeWithTag("terminal_b_lon_input")
            .performTextReplacement("91.783182")
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("link_planner_list").performScrollToIndex(3)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("link_result_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("link_distance_km").assertIsDisplayed()

        composeTestRule.onNodeWithTag("nav_tab_converter").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("converter_mgrs_zone_input").assertIsDisplayed()

        composeTestRule.onNodeWithTag("nav_tab_compass").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("compass_azimuth_text").assertIsDisplayed()
    }
}
