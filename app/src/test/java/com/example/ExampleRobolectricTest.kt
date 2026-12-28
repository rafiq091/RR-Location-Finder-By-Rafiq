package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.example.ui.SigLinkTacApp
import com.example.ui.theme.SigLinkTacTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class ExampleRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `app_name matches RR Location Finder`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("RR Location Finder", appName)
        assertTrue(context.getString(R.string.privacy_policy_body).contains("Firebase Analytics"))
        com.example.data.AnalyticsTracker.logAppOpen(context)
        com.example.data.AnalyticsTracker.logScreenView(context, "Link")
        com.example.data.AnalyticsTracker.logFeatureUsed(context, "test_feature")
    }

    @Test
    fun `link planner calculates distance without midpoint, shows clean header, and opens satellite map`() {
        composeTestRule.setContent {
            SigLinkTacTheme {
                SigLinkTacApp(enableAutoUpdateCheck = false)
            }
        }
        composeTestRule.mainClock.advanceTimeBy(2500L)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("RR Location Finder").assertIsDisplayed()
        composeTestRule.onNodeWithTag("copyright_footer").assertIsDisplayed()
        composeTestRule.onNodeWithText("© 2026 Developed by Rafiq").assertIsDisplayed()

        // Verify header Info button opens About dialog, Check for Update button, Privacy Policy, and closes cleanly
        composeTestRule.onNodeWithTag("btn_about_info").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("about_app_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithText("Developed by Rafiq").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("btn_check_update").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("btn_open_privacy_policy").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("privacy_policy_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithTag("btn_close_privacy_policy").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("btn_close_about_dialog").performClick()
        composeTestRule.waitForIdle()

        assertTrue(
            composeTestRule.onAllNodesWithText("OFFLINE", substring = true)
                .fetchSemanticsNodes().isEmpty()
        )
        assertTrue(
            composeTestRule.onAllNodesWithText("45Q/46Q", substring = true)
                .fetchSemanticsNodes().isEmpty()
        )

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
        assertTrue(
            composeTestRule.onAllNodesWithText("RELAY MIDPOINT", substring = true)
                .fetchSemanticsNodes().isEmpty()
        )

        composeTestRule.onNodeWithTag("link_planner_list").performScrollToIndex(2)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("btn_view_in_map").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("satellite_map_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithTag("btn_map_mode_default").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("btn_map_mode_satellite").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("btn_open_google_maps").assertIsDisplayed()
        composeTestRule.onNodeWithTag("btn_close_satellite_map").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("nav_tab_converter").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("converter_menu_screen").assertIsDisplayed()
        composeTestRule.onNodeWithTag("converter_gr_logo").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("btn_mode_latlon_to_gr").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("btn_mode_gr_to_latlon").performScrollTo().assertIsDisplayed()

        // Test Mode 1: LATITUDE & LONGITUDE TO GR
        composeTestRule.onNodeWithTag("btn_mode_latlon_to_gr").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("converter_lat_input")
            .performScrollTo()
            .performTextReplacement("25.763743333333")
        composeTestRule.onNodeWithTag("converter_lon_input")
            .performScrollTo()
            .performTextReplacement("89.217341666666")
        composeTestRule.onNodeWithTag("btn_show_gr_map_sheet").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("converter_result_gr_text").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("GR: 218495").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Map Sheet: 78 G/1").performScrollTo().assertIsDisplayed()

        // Back to menu & Test Mode 2: GR TO LATITUDE & LONGITUDE
        composeTestRule.onNodeWithTag("converter_back_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("btn_mode_gr_to_latlon").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("converter_map_sheet_input")
            .performScrollTo()
            .performTextReplacement("78 G/1")
        composeTestRule.onNodeWithTag("converter_gr_input")
            .performScrollTo()
            .performTextReplacement("218495")
        composeTestRule.onNodeWithTag("btn_show_lat_lon").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("25.76", substring = true).performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("89.21", substring = true).performScrollTo().assertIsDisplayed()

        composeTestRule.onNodeWithTag("nav_tab_compass").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("compass_azimuth_text").assertIsDisplayed()
        composeTestRule.onNodeWithTag("bubble_level_canvas").assertIsDisplayed()
        composeTestRule.onNodeWithTag("compass_mode_auto").assertIsDisplayed()
        composeTestRule.onNodeWithTag("compass_mode_gyro").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("btn_gyro_set_north").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("compass_source_badge").assertIsDisplayed()
        composeTestRule.onNodeWithTag("compass_mode_gps").assertIsDisplayed()
        composeTestRule.onNodeWithTag("compass_mode_mag").assertIsDisplayed()
    }

    @Test
    fun `converter own location populates lat lon even when side A is synced with GPS`() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        org.robolectric.Shadows.shadowOf(app).grantPermissions(
            android.Manifest.permission.ACCESS_FINE_LOCATION,
            android.Manifest.permission.ACCESS_COARSE_LOCATION
        )
        val lm = app.getSystemService(Context.LOCATION_SERVICE) as android.location.LocationManager
        val shadowLm = org.robolectric.Shadows.shadowOf(lm)
        shadowLm.setProviderEnabled(android.location.LocationManager.GPS_PROVIDER, true)
        val mockLocation = android.location.Location(android.location.LocationManager.GPS_PROVIDER).apply {
            latitude = 25.763743
            longitude = 89.217342
            accuracy = 5.0f
            time = System.currentTimeMillis()
        }
        shadowLm.setLastKnownLocation(android.location.LocationManager.GPS_PROVIDER, mockLocation)

        val vm = com.example.ui.TacticalViewModel(app)
        // First sync Side A with GPS (sets isSideASyncedWithGps = true)
        vm.requestGpsFix("A")
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

        // Now press Own Location inside GR Converter
        vm.requestGpsFix("CONVERTER")
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

        val state = vm.uiState.value
        assertEquals("25.763743", state.converterLatInput)
        assertEquals("89.217342", state.converterLonInput)
        org.junit.Assert.assertNotNull(state.converterResult)
        assertEquals("218495", state.converterResult?.topoGr6)
    }
}
