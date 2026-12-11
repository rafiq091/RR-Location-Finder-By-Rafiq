package com.example.data

import com.example.geodesy.GeodesyEngine
import com.example.geodesy.LatLon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

data class LinkElevationReport(
    val sideAMeters: Double?,
    val sideBMeters: Double?,
    val pathProfileMeters: List<Double> = emptyList(),
    val peakMeters: Double? = null,
    val peakFraction: Double? = null,
    val sourceLabel: String = "",
    val errorMessage: String? = null
)

class ElevationRepository {

    suspend fun fetchLinkElevation(
        sideA: LatLon?,
        sideB: LatLon?,
        gpsAltitudeFallbackMeters: Double?
    ): LinkElevationReport = withContext(Dispatchers.IO) {
        if (sideA == null && sideB == null) {
            return@withContext if (gpsAltitudeFallbackMeters != null) {
                LinkElevationReport(
                    sideAMeters = gpsAltitudeFallbackMeters,
                    sideBMeters = null,
                    sourceLabel = "Device GPS Receiver"
                )
            } else {
                LinkElevationReport(
                    sideAMeters = null,
                    sideBMeters = null,
                    errorMessage = "Enter Side A / Side B coordinates or sync GPS first."
                )
            }
        }

        val queryPoints = when {
            sideA != null && sideB != null -> GeodesyEngine.sampleGeodesicPath(sideA, sideB, segments = 10)
            sideA != null -> listOf(sideA)
            else -> listOf(sideB!!)
        }

        val openMeteoResult = runCatching { fetchFromOpenMeteo(queryPoints) }.getOrNull()
        val elevations: List<Double>?
        val source: String
        if (openMeteoResult != null && openMeteoResult.size == queryPoints.size) {
            elevations = openMeteoResult
            source = "Copernicus DEM Terrain"
        } else {
            val openElevResult = runCatching { fetchFromOpenElevation(queryPoints) }.getOrNull()
            if (openElevResult != null && openElevResult.size == queryPoints.size) {
                elevations = openElevResult
                source = "Open-Elevation DEM"
            } else {
                elevations = null
                source = ""
            }
        }

        if (elevations == null) {
            return@withContext if (gpsAltitudeFallbackMeters != null && sideA != null) {
                LinkElevationReport(
                    sideAMeters = gpsAltitudeFallbackMeters,
                    sideBMeters = null,
                    sourceLabel = "Device GPS Receiver (Offline)",
                    errorMessage = "Internet needed to fetch Side B terrain elevation."
                )
            } else {
                LinkElevationReport(
                    sideAMeters = null,
                    sideBMeters = null,
                    errorMessage = "Unable to fetch terrain elevation. Check internet connection."
                )
            }
        }

        when {
            sideA != null && sideB != null -> {
                val aElev = elevations.first()
                val bElev = elevations.last()
                var maxIdx = 0
                var maxVal = elevations[0]
                elevations.forEachIndexed { idx, v ->
                    if (v > maxVal) {
                        maxVal = v
                        maxIdx = idx
                    }
                }
                val fraction = maxIdx.toDouble() / (elevations.size - 1).coerceAtLeast(1)
                LinkElevationReport(
                    sideAMeters = aElev,
                    sideBMeters = bElev,
                    pathProfileMeters = elevations,
                    peakMeters = maxVal,
                    peakFraction = fraction,
                    sourceLabel = source
                )
            }
            sideA != null -> LinkElevationReport(
                sideAMeters = elevations.first(),
                sideBMeters = null,
                sourceLabel = source
            )
            else -> LinkElevationReport(
                sideAMeters = null,
                sideBMeters = elevations.first(),
                sourceLabel = source
            )
        }
    }

    private fun fetchFromOpenMeteo(points: List<LatLon>): List<Double>? {
        val lats = points.joinToString(",") { String.format(Locale.US, "%.6f", it.lat) }
        val lons = points.joinToString(",") { String.format(Locale.US, "%.6f", it.lon) }
        val url = URL("https://api.open-meteo.com/v1/elevation?latitude=$lats&longitude=$lons")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8000
            readTimeout = 8000
            setRequestProperty("User-Agent", "RRLocationFinder/1.0")
        }
        return try {
            if (conn.responseCode !in 200..299) return null
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            val arr = json.optJSONArray("elevation") ?: return null
            List(arr.length()) { idx -> arr.getDouble(idx) }
        } finally {
            conn.disconnect()
        }
    }

    private fun fetchFromOpenElevation(points: List<LatLon>): List<Double>? {
        val locs = points.joinToString("|") {
            String.format(Locale.US, "%.6f,%.6f", it.lat, it.lon)
        }
        val url = URL("https://api.open-elevation.com/api/v1/lookup?locations=$locs")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8000
            readTimeout = 8000
            setRequestProperty("User-Agent", "RRLocationFinder/1.0")
        }
        return try {
            if (conn.responseCode !in 200..299) return null
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            val arr = json.optJSONArray("results") ?: return null
            List(arr.length()) { idx -> arr.getJSONObject(idx).getDouble("elevation") }
        } finally {
            conn.disconnect()
        }
    }
}
