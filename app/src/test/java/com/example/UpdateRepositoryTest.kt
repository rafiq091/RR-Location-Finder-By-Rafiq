package com.example

import com.example.data.UpdateCheckResult
import com.example.data.UpdateRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class UpdateRepositoryTest {

    @Test
    fun `detects newer build code on rolling latest release`() {
        val json = """
            {
              "tag_name": "latest",
              "name": "RR Location Finder v1.1",
              "body": "Version 1.1 (Build 2) — Bug fixes and improvements.",
              "html_url": "https://github.com/rafiq091/RR-Location-Finder/releases/tag/latest"
            }
        """.trimIndent()

        val result = UpdateRepository.parseReleaseJson(json, currentVersionCode = 1, currentVersionName = "1.0")
        assertTrue(result is UpdateCheckResult.UpdateAvailable)
        val info = (result as UpdateCheckResult.UpdateAvailable).info
        assertEquals("1.1", info.versionName)
        assertEquals(2, info.versionCode)
        assertEquals(
            "https://github.com/rafiq091/RR-Location-Finder/releases/tag/latest",
            info.releasePageUrl
        )
    }

    @Test
    fun `detects newer semver tag even without build number`() {
        val json = """
            {
              "tag_name": "v1.10",
              "name": "Release 1.10",
              "body": "Added offline enhancements",
              "html_url": "https://github.com/rafiq091/RR-Location-Finder/releases/tag/v1.10"
            }
        """.trimIndent()

        val result = UpdateRepository.parseReleaseJson(json, currentVersionCode = 1, currentVersionName = "1.2")
        assertTrue(result is UpdateCheckResult.UpdateAvailable)
        assertEquals("1.10", (result as UpdateCheckResult.UpdateAvailable).info.versionName)
    }

    @Test
    fun `returns UpToDate when version code and version name match`() {
        val json = """
            {
              "tag_name": "latest",
              "name": "RR Location Finder v1.0",
              "body": "Version 1.0 (Build 1) — Initial release.",
              "html_url": "https://github.com/rafiq091/RR-Location-Finder/releases/tag/latest"
            }
        """.trimIndent()

        val result = UpdateRepository.parseReleaseJson(json, currentVersionCode = 1, currentVersionName = "1.0")
        assertEquals(UpdateCheckResult.UpToDate, result)
    }

    @Test
    fun `accepts legacy repository release url before rename completes`() {
        val json = """
            {
              "tag_name": "latest",
              "name": "RR Location Finder v1.2",
              "body": "Version 1.2 (Build 3)",
              "html_url": "https://github.com/rafiq091/RR-Location-Finder-By-Rafiq/releases/tag/latest"
            }
        """.trimIndent()

        val result = UpdateRepository.parseReleaseJson(json, currentVersionCode = 1, currentVersionName = "1.0")
        assertTrue(result is UpdateCheckResult.UpdateAvailable)
        assertEquals(
            "https://github.com/rafiq091/RR-Location-Finder-By-Rafiq/releases/tag/latest",
            (result as UpdateCheckResult.UpdateAvailable).info.releasePageUrl
        )
    }

    @Test
    fun `replaces untrusted release url with official repository releases page`() {
        val json = """
            {
              "tag_name": "v2.0",
              "name": "RR Location Finder v2.0",
              "body": "Version 2.0 (Build 5)",
              "html_url": "https://evil.example.com/fake-apk"
            }
        """.trimIndent()

        val result = UpdateRepository.parseReleaseJson(json, currentVersionCode = 1, currentVersionName = "1.0")
        assertTrue(result is UpdateCheckResult.UpdateAvailable)
        assertEquals(
            UpdateRepository.RELEASES_PAGE_URL,
            (result as UpdateCheckResult.UpdateAvailable).info.releasePageUrl
        )
    }
}
