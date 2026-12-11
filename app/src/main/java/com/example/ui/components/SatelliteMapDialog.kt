package com.example.ui.components

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.geodesy.GeodesyEngine
import com.example.geodesy.LatLon
import com.example.geodesy.LinkCalculationResult
import com.example.ui.theme.TacticalAmber
import com.example.ui.theme.TacticalCyan
import com.example.ui.theme.TacticalEmerald
import com.example.ui.theme.TacticalRed
import com.example.ui.theme.TacticalSlate700
import com.example.ui.theme.TacticalSlate800
import com.example.ui.theme.TacticalSlate900
import com.example.ui.theme.TacticalSlate950
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sinh
import kotlin.math.tan

private object SatelliteTileCache {
    val cache = LruCache<String, ImageBitmap>(180)
    val inFlight = HashSet<String>()
}

@Composable
fun SatelliteMapDialog(
    sideA: LatLon?,
    sideB: LatLon?,
    linkResult: LinkCalculationResult?,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current

    var showLabels by remember { mutableStateOf(true) }
    var tileTick by remember { mutableIntStateOf(0) }
    var failedTilesCount by remember { mutableIntStateOf(0) }

    val initialCenter = remember(sideA, sideB, linkResult) {
        when {
            linkResult != null -> linkResult.midpoint
            sideA != null && sideB != null -> LatLon((sideA.lat + sideB.lat) / 2.0, (sideA.lon + sideB.lon) / 2.0)
            sideA != null -> sideA
            sideB != null -> sideB
            else -> LatLon(23.810331, 90.412518)
        }
    }

    var centerLat by remember(initialCenter) { mutableStateOf(initialCenter.lat) }
    var centerLon by remember(initialCenter) { mutableStateOf(initialCenter.lon) }
    var zoom by remember(sideA, sideB) { mutableFloatStateOf(15f) }
    var initializedFit by remember(sideA, sideB) { mutableStateOf(false) }

    val redLinePoints = remember(sideA, sideB) {
        if (sideA != null && sideB != null) {
            GeodesyEngine.sampleGeodesicPath(sideA, sideB, segments = 24)
        } else {
            emptyList()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .testTag("satellite_map_dialog"),
            color = TacticalSlate950
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Top Header Bar
                Surface(
                    color = TacticalSlate950,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "SATELLITE LOS MAP",
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (linkResult != null) {
                                    String.format(
                                        Locale.US,
                                        "%.3f km • %.1f° (%.0f mil)",
                                        linkResult.distanceKm,
                                        linkResult.forwardBearingDeg,
                                        linkResult.forwardBearingMils
                                    )
                                } else {
                                    "Satellite Obstacle & Line-of-Sight Check"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = TacticalEmerald
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = { showLabels = !showLabels },
                                border = BorderStroke(1.dp, if (showLabels) TacticalCyan else TacticalSlate700),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = if (showLabels) TacticalCyan else Color.White
                                )
                            ) {
                                Icon(Icons.Default.Layers, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Labels", style = MaterialTheme.typography.labelSmall)
                            }

                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.testTag("btn_close_satellite_map")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Close map",
                                    tint = Color.White
                                )
                            }
                        }
                    }
                }

                // Interactive Satellite Canvas
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(TacticalSlate900)
                        .clipToBounds()
                ) {
                    val viewW = with(density) { maxWidth.toPx() }
                    val viewH = with(density) { maxHeight.toPx() }

                    fun fitLinkBounds() {
                        if (sideA != null && sideB != null && viewW > 0f && viewH > 0f) {
                            centerLat = (sideA.lat + sideB.lat) / 2.0
                            centerLon = (sideA.lon + sideB.lon) / 2.0
                            val dxNorm = kotlin.math.abs(lonToXNorm(sideA.lon) - lonToXNorm(sideB.lon))
                            val dyNorm = kotlin.math.abs(latToYNorm(sideA.lat) - latToYNorm(sideB.lat))
                            val targetW = viewW * 0.62
                            val targetH = viewH * 0.62
                            val zX = if (dxNorm > 1e-7) log2(targetW / (256.0 * dxNorm)) else 16.5
                            val zY = if (dyNorm > 1e-7) log2(targetH / (256.0 * dyNorm)) else 16.5
                            zoom = min(zX, zY).toFloat().coerceIn(5.0f, 17.5f)
                        } else {
                            val pt = sideA ?: sideB
                            if (pt != null) {
                                centerLat = pt.lat
                                centerLon = pt.lon
                                zoom = 16.0f
                            }
                        }
                    }

                    LaunchedEffect(sideA, sideB, viewW, viewH) {
                        if (!initializedFit && viewW > 0f && viewH > 0f) {
                            fitLinkBounds()
                            initializedFit = true
                        }
                    }

                    val tileZ = floor(zoom).toInt().coerceIn(3, 18)
                    val nTiles = 1 shl tileZ
                    val worldSize = 256.0 * 2.0.pow(zoom.toDouble())
                    val centerWorldX = lonToXNorm(centerLon) * worldSize
                    val centerWorldY = latToYNorm(centerLat) * worldSize
                    val tilePx = (worldSize / nTiles.toDouble()).toFloat()

                    val minTx = floor((centerWorldX - viewW / 2.0) / tilePx).toInt()
                    val maxTx = floor((centerWorldX + viewW / 2.0) / tilePx).toInt()
                    val minTy = floor((centerWorldY - viewH / 2.0) / tilePx).toInt().coerceIn(0, nTiles - 1)
                    val maxTy = floor((centerWorldY + viewH / 2.0) / tilePx).toInt().coerceIn(0, nTiles - 1)

                    LaunchedEffect(tileZ, minTx, maxTx, minTy, maxTy, showLabels) {
                        for (ty in minTy..maxTy) {
                            for (txRaw in minTx..maxTx) {
                                val tx = ((txRaw % nTiles) + nTiles) % nTiles
                                val satKey = "sat_${tileZ}_${tx}_${ty}"
                                if (SatelliteTileCache.cache.get(satKey) == null &&
                                    !SatelliteTileCache.inFlight.contains(satKey)
                                ) {
                                    SatelliteTileCache.inFlight.add(satKey)
                                    scope.launch {
                                        val bmp = fetchTileBitmap(
                                            "https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/$tileZ/$ty/$tx"
                                        )
                                        SatelliteTileCache.inFlight.remove(satKey)
                                        if (bmp != null) {
                                            SatelliteTileCache.cache.put(satKey, bmp)
                                            tileTick++
                                        } else {
                                            failedTilesCount++
                                        }
                                    }
                                }

                                if (showLabels) {
                                    val lblKey = "lbl_${tileZ}_${tx}_${ty}"
                                    if (SatelliteTileCache.cache.get(lblKey) == null &&
                                        !SatelliteTileCache.inFlight.contains(lblKey)
                                    ) {
                                        SatelliteTileCache.inFlight.add(lblKey)
                                        scope.launch {
                                            val bmp = fetchTileBitmap(
                                                "https://server.arcgisonline.com/ArcGIS/rest/services/Reference/World_Boundaries_and_Places/MapServer/tile/$tileZ/$ty/$tx"
                                            )
                                            SatelliteTileCache.inFlight.remove(lblKey)
                                            if (bmp != null) {
                                                SatelliteTileCache.cache.put(lblKey, bmp)
                                                tileTick++
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectTransformGestures { _, pan, zoomChange, _ ->
                                    val curWorld = 256.0 * 2.0.pow(zoom.toDouble())
                                    val cX = lonToXNorm(centerLon) * curWorld - pan.x
                                    val cY = latToYNorm(centerLat) * curWorld - pan.y
                                    centerLon = ((cX / curWorld) * 360.0 - 180.0).coerceIn(-180.0, 180.0)
                                    centerLat = yNormToLat(cY / curWorld).coerceIn(-85.0, 85.0)
                                    if (zoomChange != 1f) {
                                        zoom = (zoom + log2(zoomChange)).coerceIn(4.0f, 19.2f)
                                    }
                                }
                            }
                    ) {
                        // Consume tileTick so canvas invalidates when tiles arrive
                        val unusedTick = tileTick
                        if (unusedTick < 0) return@Canvas

                        val drawTileSize = ceil(tilePx).toInt() + 1

                        // 1. Draw Satellite Imagery & Labels
                        for (ty in minTy..maxTy) {
                            for (txRaw in minTx..maxTx) {
                                val tx = ((txRaw % nTiles) + nTiles) % nTiles
                                val left = (size.width / 2f + txRaw * tilePx - centerWorldX.toFloat()).roundToInt()
                                val top = (size.height / 2f + ty * tilePx - centerWorldY.toFloat()).roundToInt()

                                val satBmp = SatelliteTileCache.cache.get("sat_${tileZ}_${tx}_${ty}")
                                if (satBmp != null) {
                                    drawImage(
                                        image = satBmp,
                                        dstOffset = IntOffset(left, top),
                                        dstSize = IntSize(drawTileSize, drawTileSize)
                                    )
                                } else {
                                    drawRect(
                                        color = TacticalSlate800,
                                        topLeft = Offset(left.toFloat(), top.toFloat()),
                                        size = androidx.compose.ui.geometry.Size(tilePx, tilePx)
                                    )
                                }

                                if (showLabels) {
                                    val lblBmp = SatelliteTileCache.cache.get("lbl_${tileZ}_${tx}_${ty}")
                                    if (lblBmp != null) {
                                        drawImage(
                                            image = lblBmp,
                                            dstOffset = IntOffset(left, top),
                                            dstSize = IntSize(drawTileSize, drawTileSize)
                                        )
                                    }
                                }
                            }
                        }

                        fun toScreen(pt: LatLon): Offset {
                            val sx = size.width / 2f + (lonToXNorm(pt.lon) * worldSize - centerWorldX).toFloat()
                            val sy = size.height / 2f + (latToYNorm(pt.lat) * worldSize - centerWorldY).toFloat()
                            return Offset(sx, sy)
                        }

                        // 2. Draw Straight RED Line between Side A and Side B
                        if (redLinePoints.size >= 2) {
                            val path = Path()
                            redLinePoints.forEachIndexed { idx, pt ->
                                val o = toScreen(pt)
                                if (idx == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y)
                            }
                            drawPath(
                                path = path,
                                color = Color.Black.copy(alpha = 0.65f),
                                style = Stroke(
                                    width = 7.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round
                                )
                            )
                            drawPath(
                                path = path,
                                color = Color(0xFFFF1744),
                                style = Stroke(
                                    width = 3.5.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round
                                )
                            )
                        }

                        // 3. Draw Side A and Side B Markers
                        sideA?.let { pt ->
                            drawSitePin(
                                center = toScreen(pt),
                                label = "SIDE A",
                                color = TacticalEmerald,
                                textMeasurer = textMeasurer
                            )
                        }
                        sideB?.let { pt ->
                            drawSitePin(
                                center = toScreen(pt),
                                label = "SIDE B",
                                color = TacticalAmber,
                                textMeasurer = textMeasurer
                            )
                        }
                    }

                    // Legend & warning pill (top-left)
                    Column(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (sideA == null || sideB == null) {
                            Surface(
                                color = TacticalSlate950.copy(alpha = 0.9f),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, TacticalAmber)
                            ) {
                                Text(
                                    text = "Enter both Side A & Side B to draw the red LOS line",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TacticalAmber,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        } else {
                            Surface(
                                color = TacticalSlate950.copy(alpha = 0.88f),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, TacticalSlate700)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Box(modifier = Modifier.size(8.dp).background(TacticalEmerald, CircleShape))
                                        Text("Side A", style = MaterialTheme.typography.labelSmall, color = Color.White)
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Box(modifier = Modifier.width(14.dp).height(3.dp).background(Color(0xFFFF1744)))
                                        Text("LOS Line", style = MaterialTheme.typography.labelSmall, color = Color.White)
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Box(modifier = Modifier.size(8.dp).background(TacticalAmber, CircleShape))
                                        Text("Side B", style = MaterialTheme.typography.labelSmall, color = Color.White)
                                    }
                                }
                            }
                        }

                        if (failedTilesCount > 3) {
                            Surface(
                                color = TacticalSlate950.copy(alpha = 0.9f),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, TacticalRed.copy(alpha = 0.7f))
                            ) {
                                Text(
                                    text = "Turn on Internet to load Satellite imagery",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TacticalAmber,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }

                    // Zoom & Fit Controls (bottom-right)
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalAlignment = Alignment.End
                    ) {
                        Surface(
                            onClick = { fitLinkBounds() },
                            color = TacticalSlate950.copy(alpha = 0.92f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, TacticalEmerald.copy(alpha = 0.7f))
                        ) {
                            Icon(
                                imageVector = Icons.Default.CenterFocusStrong,
                                contentDescription = "Fit both sites",
                                tint = TacticalEmerald,
                                modifier = Modifier.padding(12.dp)
                            )
                        }

                        Surface(
                            color = TacticalSlate950.copy(alpha = 0.92f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, TacticalSlate700)
                        ) {
                            Column {
                                IconButton(onClick = { zoom = (zoom + 1f).coerceAtMost(19.2f) }) {
                                    Icon(Icons.Default.Add, contentDescription = "Zoom in", tint = Color.White)
                                }
                                IconButton(onClick = { zoom = (zoom - 1f).coerceAtLeast(4.0f) }) {
                                    Icon(Icons.Default.Remove, contentDescription = "Zoom out", tint = Color.White)
                                }
                            }
                        }
                    }
                }

                // Bottom Bar with Coordinates & External Google Maps option
                Surface(
                    color = TacticalSlate950,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Pinch to zoom • Drag to inspect terrain obstacles along red line",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = String.format(Locale.US, "Zoom: %.1fx (Satellite)", zoom),
                                style = MaterialTheme.typography.labelSmall,
                                color = TacticalCyan
                            )
                        }
                        val targetPt = sideB ?: sideA
                        if (targetPt != null) {
                            OutlinedButton(
                                onClick = {
                                    val latStr = String.format(Locale.US, "%.6f", targetPt.lat)
                                    val lonStr = String.format(Locale.US, "%.6f", targetPt.lon)
                                    val uri = Uri.parse("https://maps.google.com/?q=$latStr,$lonStr&t=k")
                                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                                },
                                border = BorderStroke(1.dp, TacticalSlate700),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Google Maps", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSitePin(
    center: Offset,
    label: String,
    color: Color,
    textMeasurer: TextMeasurer
) {
    drawCircle(
        color = Color.Black.copy(alpha = 0.7f),
        radius = 11.dp.toPx(),
        center = center
    )
    drawCircle(
        color = color,
        radius = 8.dp.toPx(),
        center = center
    )
    drawCircle(
        color = Color.White,
        radius = 3.dp.toPx(),
        center = center
    )

    val layout = textMeasurer.measure(
        text = label,
        style = TextStyle(
            color = Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold
        )
    )
    val padX = 6.dp.toPx()
    val padY = 3.dp.toPx()
    val boxW = layout.size.width + padX * 2f
    val boxH = layout.size.height + padY * 2f
    val boxLeft = center.x - boxW / 2f
    val boxTop = center.y - 16.dp.toPx() - boxH
    drawRoundRect(
        color = TacticalSlate950.copy(alpha = 0.9f),
        topLeft = Offset(boxLeft, boxTop),
        size = androidx.compose.ui.geometry.Size(boxW, boxH),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(6.dp.toPx())
    )
    drawRoundRect(
        color = color,
        topLeft = Offset(boxLeft, boxTop),
        size = androidx.compose.ui.geometry.Size(boxW, boxH),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(6.dp.toPx()),
        style = Stroke(width = 1.2.dp.toPx())
    )
    drawText(
        textLayoutResult = layout,
        topLeft = Offset(boxLeft + padX, boxTop + padY)
    )
}

private fun lonToXNorm(lon: Double): Double = (lon + 180.0) / 360.0

private fun latToYNorm(lat: Double): Double {
    val clamped = lat.coerceIn(-85.05112878, 85.05112878)
    val rad = Math.toRadians(clamped)
    return (1.0 - ln(tan(rad) + 1.0 / cos(rad)) / PI) / 2.0
}

private fun yNormToLat(yNorm: Double): Double {
    val n = PI - 2.0 * PI * yNorm.coerceIn(0.0001, 0.9999)
    return Math.toDegrees(atan(sinh(n)))
}

private suspend fun fetchTileBitmap(urlStr: String): ImageBitmap? = withContext(Dispatchers.IO) {
    var conn: HttpURLConnection? = null
    try {
        conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 7000
            readTimeout = 7000
            setRequestProperty("User-Agent", "RRLocationFinder/1.0")
        }
        if (conn.responseCode !in 200..299) return@withContext null
        val bytes = conn.inputStream.use { it.readBytes() }
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@withContext null
        bmp.asImageBitmap()
    } catch (_: Exception) {
        null
    } finally {
        conn?.disconnect()
    }
}
