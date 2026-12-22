package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

enum class MapTileLayer(val prefix: String, val maxZoom: Int) {
    SATELLITE("sat", 19),
    PLACES("lbl", 18),
    ROADS("rd", 18),
    DEFAULT_MAP("osm", 19);

    fun urlFor(z: Int, x: Int, y: Int): String = when (this) {
        SATELLITE -> "https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/$z/$y/$x"
        PLACES -> "https://server.arcgisonline.com/ArcGIS/rest/services/Reference/World_Boundaries_and_Places/MapServer/tile/$z/$y/$x"
        ROADS -> "https://server.arcgisonline.com/ArcGIS/rest/services/Reference/World_Transportation/MapServer/tile/$z/$y/$x"
        DEFAULT_MAP -> "https://tile.openstreetmap.org/$z/$x/$y.png"
    }
}

internal object MapTileCache {
    // 32 MB in-memory bitmap cache (measured in KB)
    private val memoryCache = object : LruCache<String, ImageBitmap>(32 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap): Int {
            return ((value.width * value.height * 4) / 1024).coerceAtLeast(1)
        }
    }

    private val inFlight = ConcurrentHashMap.newKeySet<String>()
    private val failedUntilMs = ConcurrentHashMap<String, Long>()
    private val missingTiles = ConcurrentHashMap.newKeySet<String>()

    fun key(layer: MapTileLayer, z: Int, x: Int, y: Int): String = "${layer.prefix}_${z}_${x}_${y}"

    fun getMemory(key: String): ImageBitmap? = memoryCache.get(key)

    fun isMissing(key: String): Boolean = missingTiles.contains(key)

    suspend fun loadTile(
        context: Context,
        layer: MapTileLayer,
        z: Int,
        x: Int,
        y: Int
    ): ImageBitmap? {
        val k = key(layer, z, x, y)
        memoryCache.get(k)?.let { return it }
        if (missingTiles.contains(k)) return null
        val cooldown = failedUntilMs[k]
        if (cooldown != null && System.currentTimeMillis() < cooldown) return null
        if (!inFlight.add(k)) return null

        return try {
            withContext(Dispatchers.IO) {
                val diskFile = tileFile(context, layer, z, x, y)

                // 1. Fast disk cache lookup (enables instant panning & offline re-view)
                if (diskFile.exists() && diskFile.length() > 0L) {
                    val bytes = runCatching { diskFile.readBytes() }.getOrNull()
                    if (bytes != null) {
                        val bmp = decodeValidBitmap(layer, bytes)
                        if (bmp != null) {
                            val img = bmp.asImageBitmap()
                            memoryCache.put(k, img)
                            return@withContext img
                        } else {
                            runCatching { diskFile.delete() }
                        }
                    }
                }

                // 2. Network fetch
                val fetched = fetchBytes(layer.urlFor(z, x, y))
                when {
                    fetched == null -> {
                        failedUntilMs[k] = System.currentTimeMillis() + 20_000L
                        null
                    }
                    fetched.isEmpty() -> {
                        // HTTP 404 / no imagery at this zoom
                        missingTiles.add(k)
                        null
                    }
                    else -> {
                        val bmp = decodeValidBitmap(layer, fetched)
                        if (bmp == null) {
                            if (layer == MapTileLayer.SATELLITE) {
                                missingTiles.add(k)
                            }
                            null
                        } else {
                            runCatching {
                                diskFile.parentFile?.mkdirs()
                                diskFile.writeBytes(fetched)
                            }
                            val img = bmp.asImageBitmap()
                            memoryCache.put(k, img)
                            img
                        }
                    }
                }
            }
        } finally {
            inFlight.remove(k)
        }
    }

    private fun tileFile(context: Context, layer: MapTileLayer, z: Int, x: Int, y: Int): File {
        return File(context.cacheDir, "map_tiles/${layer.prefix}/${z}_${x}_${y}.tile")
    }

    private fun fetchBytes(urlStr: String): ByteArray? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6000
                readTimeout = 8000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "RRLocationFinder/1.2.26 (Android; Contact: rafiq.it091@gmail.com)")
            }
            when (conn.responseCode) {
                in 200..299 -> conn.inputStream.use { it.readBytes() }
                404 -> ByteArray(0)
                else -> null
            }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun decodeValidBitmap(layer: MapTileLayer, bytes: ByteArray): Bitmap? {
        val opts = BitmapFactory.Options().apply {
            inPreferredConfig = if (layer == MapTileLayer.SATELLITE || layer == MapTileLayer.DEFAULT_MAP) {
                Bitmap.Config.RGB_565
            } else {
                Bitmap.Config.ARGB_8888
            }
        }
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
        if (layer == MapTileLayer.SATELLITE && isUnavailableGreyPlaceholder(bmp)) {
            bmp.recycle()
            return null
        }
        return bmp
    }

    /**
     * Detects Esri World_Imagery's solid flat light-grey "Map data not yet available" tiles
     * at high zoom levels so the map falls back seamlessly to the crisp lower-zoom parent tile.
     */
    private fun isUnavailableGreyPlaceholder(bmp: Bitmap): Boolean {
        val w = bmp.width
        val h = bmp.height
        if (w < 64 || h < 64) return true
        val samplePts = arrayOf(
            8 to 8, (w / 2) to 8, (w - 8) to 8,
            8 to (h / 2), (w - 8) to (h / 2),
            8 to (h - 8), (w / 2) to (h - 8), (w - 8) to (h - 8),
            (w / 4) to (h / 4), (3 * w / 4) to (h / 4),
            (w / 4) to (3 * h / 4), (3 * w / 4) to (3 * h / 4)
        )
        var greyMatches = 0
        for ((px, py) in samplePts) {
            val c = bmp.getPixel(px, py)
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            val isNeutralLightGrey = abs(r - g) <= 4 && abs(g - b) <= 4 && r in 190..225
            if (isNeutralLightGrey) greyMatches++
        }
        return greyMatches >= 11
    }
}
