package com.example.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class AppUpdateInfo(
    val versionName: String,
    val versionCode: Int?,
    val releaseNotes: String,
    val releasePageUrl: String
)

sealed class UpdateCheckResult {
    data class UpdateAvailable(val info: AppUpdateInfo) : UpdateCheckResult()
    data object UpToDate : UpdateCheckResult()
    data object NotFoundOrPrivate : UpdateCheckResult()
    data object NetworkError : UpdateCheckResult()
}

class UpdateRepository {

    companion object {
        const val GITHUB_OWNER = "rafiq091"
        const val GITHUB_REPO = "RR-Location-Finder"
        private const val LEGACY_GITHUB_REPO = "RR-Location-Finder-By-Rafiq"
        const val LATEST_RELEASE_API =
            "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases/latest"
        private const val LEGACY_LATEST_RELEASE_API =
            "https://api.github.com/repos/$GITHUB_OWNER/$LEGACY_GITHUB_REPO/releases/latest"
        const val RELEASES_PAGE_URL =
            "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases/latest"
        private val TRUSTED_REPO_PREFIXES = listOf(
            "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/",
            "https://github.com/$GITHUB_OWNER/$LEGACY_GITHUB_REPO/"
        )

        private val BUILD_CODE_REGEX =
            Regex("""\[build:(\d+)]|\bbuild\s*[:#]?\s*(\d+)\b""", RegexOption.IGNORE_CASE)
        private val VERSION_NAME_REGEX =
            Regex("""\bv?(\d+(?:\.\d+){1,3})\b""", RegexOption.IGNORE_CASE)

        fun parseReleaseJson(
            jsonText: String,
            currentVersionCode: Int,
            currentVersionName: String
        ): UpdateCheckResult {
            val json = runCatching { JSONObject(jsonText) }.getOrNull()
                ?: return UpdateCheckResult.NetworkError

            val tagName = json.optString("tag_name", "").trim()
            val title = json.optString("name", "").trim()
            val rawBody = json.optString("body", "").trim()
            val rawHtmlUrl = json.optString("html_url", "").trim()

            val remoteVersionCode = extractBuildCode(rawBody) ?: extractBuildCode(title) ?: extractBuildCode(tagName)
            val remoteVersionName = extractVersionName(tagName)
                ?: extractVersionName(title)
                ?: extractVersionName(rawBody)
                ?: tagName.ifEmpty { currentVersionName }

            val isNewer = when {
                remoteVersionCode != null && remoteVersionCode > currentVersionCode -> true
                compareVersionNames(remoteVersionName, currentVersionName) > 0 -> true
                else -> false
            }

            if (!isNewer) return UpdateCheckResult.UpToDate

            val safeUrl = if (TRUSTED_REPO_PREFIXES.any { rawHtmlUrl.startsWith(it) }) {
                rawHtmlUrl
            } else {
                RELEASES_PAGE_URL
            }

            val cleanNotes = rawBody
                .replace(Regex("""\[build:\d+]""", RegexOption.IGNORE_CASE), "")
                .trim()
                .ifEmpty { "A new version of RR Location Finder is ready on GitHub Releases." }

            return UpdateCheckResult.UpdateAvailable(
                AppUpdateInfo(
                    versionName = remoteVersionName,
                    versionCode = remoteVersionCode,
                    releaseNotes = cleanNotes,
                    releasePageUrl = safeUrl
                )
            )
        }

        private fun extractBuildCode(text: String): Int? {
            if (text.isBlank()) return null
            val match = BUILD_CODE_REGEX.find(text) ?: return null
            val numStr = match.groupValues[1].ifEmpty { match.groupValues[2] }
            return numStr.toIntOrNull()
        }

        private fun extractVersionName(text: String): String? {
            if (text.isBlank()) return null
            return VERSION_NAME_REGEX.find(text)?.groupValues?.get(1)
        }

        fun compareVersionNames(remote: String, current: String): Int {
            val rParts = remote.trim().removePrefix("v").removePrefix("V")
                .split(".").map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
            val cParts = current.trim().removePrefix("v").removePrefix("V")
                .split(".").map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
            val maxLen = maxOf(rParts.size, cParts.size)
            for (i in 0 until maxLen) {
                val r = rParts.getOrElse(i) { 0 }
                val c = cParts.getOrElse(i) { 0 }
                if (r != c) return r.compareTo(c)
            }
            return 0
        }
    }

    suspend fun checkForUpdate(
        currentVersionCode: Int,
        currentVersionName: String
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        val primary = fetchRelease(LATEST_RELEASE_API, currentVersionCode, currentVersionName)
        if (primary is UpdateCheckResult.NotFoundOrPrivate) {
            fetchRelease(LEGACY_LATEST_RELEASE_API, currentVersionCode, currentVersionName)
        } else {
            primary
        }
    }

    private fun fetchRelease(
        apiUrl: String,
        currentVersionCode: Int,
        currentVersionName: String
    ): UpdateCheckResult {
        val conn = runCatching {
            (URL(apiUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = true
                connectTimeout = 5000
                readTimeout = 5000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "RRLocationFinder/$currentVersionName")
            }
        }.getOrNull() ?: return UpdateCheckResult.NetworkError

        return try {
            val code = conn.responseCode
            when {
                code in 200..299 -> {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    parseReleaseJson(body, currentVersionCode, currentVersionName)
                }
                code == HttpURLConnection.HTTP_NOT_FOUND || code == HttpURLConnection.HTTP_FORBIDDEN -> {
                    UpdateCheckResult.NotFoundOrPrivate
                }
                else -> UpdateCheckResult.NetworkError
            }
        } catch (_: Exception) {
            UpdateCheckResult.NetworkError
        } finally {
            conn.disconnect()
        }
    }
}
