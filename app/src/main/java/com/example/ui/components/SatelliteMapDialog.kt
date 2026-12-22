package com.example.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.tan

private enum class MapBaseMode { SATELLITE, DEFAULT }

private const val MIN_ZOOM = 4.0
private const val MAX_ZOOM = 20.5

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

    var mapMode by remember { mutableStateOf(MapBaseMode.SATELLITE) }
    var showLabels by remember { mutableStateOf(true) }
    var tileTick by remember { mutableIntStateOf(0) }
    var failedTilesCount by remember { mutableIntStateOf(0) }

    val effectiveLink = remember(sideA, sideB, linkResult) {
        linkResult ?: if (sideA != null && sideB != null) {
            GeodesyEngine.calculateLink(sideA, sideB)
        } else {
            null
        }
    }

    // Camera state stored in Double Web Mercator normalized coords [0..1] —
    // NEVER re-keyed on live GPS updates so pinching/panning can NEVER snap back.
    val initialCenter = remember {
        when {
            effectiveLink != null -> effectiveLink.midpoint
            sideA != null && sideB != null -> LatLon((sideA.lat + sideB.lat) / 2.0, (sideA.lon + sideB.lon) / 2.0)
            sideA != null -> sideA
            sideB != null -> sideB
            else -> LatLon(23.810331, 90.412518)
        }
    }

    var camXNorm by remember { mutableDoubleStateOf(lonToXNorm(initialCenter.lon)) }
    var camYNorm by remember { mutableDoubleStateOf(latToYNorm(initialCenter.lat)) }
    var camZoom by remember { mutableDoubleStateOf(15.0) }
    var initializedFit by remember { mutableStateOf(false) }
    var activeMotionJob by remember { mutableStateOf<Job?>(null) }

    val currentSideA by rememberUpdatedState(sideA)
    val currentSideB by rememberUpdatedState(sideB)

    val redLinePoints = remember(sideA, sideB) {
        if (sideA != null && sideB != null) {
            GeodesyEngine.sampleGeodesicPath(sideA, sideB, segments = 24)
        } else {
            emptyList()
        }
    }

    fun cancelMotion() {
        activeMotionJob?.cancel()
        activeMotionJob = null
    }

    fun animateCameraTo(targetX: Double, targetY: Double, targetZ: Double, durationMs: Int = 260) {
        cancelMotion()
        val startX = camXNorm
        val startY = camYNorm
        val startZ = camZoom
        // Shortest horizontal wrap delta across the antimeridian
        val dx = shortestWrapDelta(startX, wrapNormX(targetX))
        val clampedY = targetY.coerceIn(0.01, 0.99)
        val clampedZ = targetZ.coerceIn(MIN_ZOOM, MAX_ZOOM)
        activeMotionJob = scope.launch {
            val progress = Animatable(0f)
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = durationMs, easing = FastOutSlowInEasing)
            ) {
                val t = value.toDouble()
                camXNorm = wrapNormX(startX + dx * t)
                camYNorm = (startY + (clampedY - startY) * t).coerceIn(0.01, 0.99)
                camZoom = startZ + (clampedZ - startZ) * t
            }
        }
    }

    fun startFling(vxPxPerSec: Float, vyPxPerSec: Float) {
        val speed = hypot(vxPxPerSec, vyPxPerSec)
        if (speed < 120f) return
        cancelMotion()
        val decay = exponentialDecay<Float>(frictionMultiplier = 1.6f)
        activeMotionJob = scope.launch {
            var lastX = 0f
            var lastY = 0f
            coroutineScope {
                launch {
                    Animatable(0f).animateDecay(vxPxPerSec, decay) {
                        val delta = value - lastX
                        lastX = value
                        val world = 256.0 * 2.0.pow(camZoom)
                        camXNorm = wrapNormX(camXNorm - delta / world)
                    }
                }
                launch {
                    Animatable(0f).animateDecay(vyPxPerSec, decay) {
                        val delta = value - lastY
                        lastY = value
                        val world = 256.0 * 2.0.pow(camZoom)
                        camYNorm = (camYNorm - delta / world).coerceIn(0.01, 0.99)
                    }
                }
            }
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
                // Compact Top Summary Bar (Distance, Bearing, Back Bearing)
                Surface(
                    color = TacticalSlate950,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            if (effectiveLink != null) {
                                Text(
                                    text = String.format(
                                        Locale.US,
                                        "Distance: %.2f KM  •  Brg: %.0f°  •  Back: %.0f°",
                                        effectiveLink.distanceKm,
                                        effectiveLink.forwardBearingDeg,
                                        effectiveLink.backBearingDeg
                                    ),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = Color.White,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1
                                )
                                Text(
                                    text = String.format(
                                        Locale.US,
                                        "Exact: %.3f km  •  %.1f° (%.0f mil)",
                                        effectiveLink.distanceKm,
                                        effectiveLink.forwardBearingDeg,
                                        effectiveLink.forwardBearingMils
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TacticalEmerald,
                                    maxLines = 1
                                )
                            } else {
                                Text(
                                    text = "SATELLITE LOS MAP",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Satellite Obstacle & Line-of-Sight Check",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TacticalEmerald
                                )
                            }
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

                // Full-area Interactive Map Canvas
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(TacticalSlate900)
                        .clipToBounds()
                ) {
                    val viewW = with(density) { maxWidth.toPx() }
                    val viewH = with(density) { maxHeight.toPx() }
                    val currentViewW by rememberUpdatedState(viewW)
                    val currentViewH by rememberUpdatedState(viewH)

                    fun computeFitBounds(): Triple<Double, Double, Double>? {
                        val a = currentSideA
                        val b = currentSideB
                        return if (a != null && b != null && currentViewW > 0f && currentViewH > 0f) {
                            val ax = lonToXNorm(a.lon)
                            val ay = latToYNorm(a.lat)
                            val bx = lonToXNorm(b.lon)
                            val by = latToYNorm(b.lat)
                            val midX = (ax + bx) / 2.0
                            val midY = (ay + by) / 2.0
                            val dxNorm = abs(ax - bx)
                            val dyNorm = abs(ay - by)
                            val targetW = currentViewW * 0.72
                            val targetH = currentViewH * 0.68
                            val zX = if (dxNorm > 1e-7) log2(targetW / (256.0 * dxNorm)) else 16.5
                            val zY = if (dyNorm > 1e-7) log2(targetH / (256.0 * dyNorm)) else 16.5
                            Triple(wrapNormX(midX), midY.coerceIn(0.01, 0.99), min(zX, zY).coerceIn(5.0, 17.5))
                        } else {
                            val pt = a ?: b ?: return null
                            Triple(lonToXNorm(pt.lon), latToYNorm(pt.lat), 16.5)
                        }
                    }

                    // Initial fit runs strictly ONCE when layout size is first ready
                    LaunchedEffect(viewW > 0f && viewH > 0f) {
                        if (!initializedFit && viewW > 0f && viewH > 0f) {
                            computeFitBounds()?.let { (fx, fy, fz) ->
                                camXNorm = fx
                                camYNorm = fy
                                camZoom = fz
                            }
                            initializedFit = true
                        }
                    }

                    val baseLayer = if (mapMode == MapBaseMode.SATELLITE) {
                        MapTileLayer.SATELLITE
                    } else {
                        MapTileLayer.DEFAULT_MAP
                    }
                    val tileZ = floor(camZoom).toInt().coerceIn(3, baseLayer.maxZoom)
                    val nTiles = 1 shl tileZ
                    val worldSize = 256.0 * 2.0.pow(camZoom)
                    val centerWorldX = camXNorm * worldSize
                    val centerWorldY = camYNorm * worldSize
                    val tilePx = (worldSize / nTiles.toDouble()).toFloat()

                    val minTx = floor((centerWorldX - viewW / 2.0) / tilePx).toInt()
                    val maxTx = floor((centerWorldX + viewW / 2.0) / tilePx).toInt()
                    val minTy = floor((centerWorldY - viewH / 2.0) / tilePx).toInt().coerceIn(0, nTiles - 1)
                    val maxTy = floor((centerWorldY + viewH / 2.0) / tilePx).toInt().coerceIn(0, nTiles - 1)

                    // Prioritized, cancellable tile loading (center tiles first)
                    LaunchedEffect(tileZ, minTx, maxTx, minTy, maxTy, mapMode, showLabels) {
                        val centerTx = (minTx + maxTx) / 2.0
                        val centerTy = (minTy + maxTy) / 2.0
                        val orderedTiles = buildList {
                            for (ty in minTy..maxTy) {
                                for (txRaw in minTx..maxTx) {
                                    val tx = ((txRaw % nTiles) + nTiles) % nTiles
                                    val distSq = (txRaw - centerTx).pow(2) + (ty - centerTy).pow(2)
                                    add(Triple(tx, ty, distSq))
                                }
                            }
                        }.sortedBy { it.third }

                        val layersToFetch = if (mapMode == MapBaseMode.SATELLITE) {
                            if (showLabels) {
                                listOf(MapTileLayer.SATELLITE, MapTileLayer.PLACES, MapTileLayer.ROADS)
                            } else {
                                listOf(MapTileLayer.SATELLITE)
                            }
                        } else {
                            listOf(MapTileLayer.DEFAULT_MAP)
                        }

                        for ((tx, ty, _) in orderedTiles) {
                            for (layer in layersToFetch) {
                                val effectiveZ = tileZ.coerceAtMost(layer.maxZoom)
                                val shift = tileZ - effectiveZ
                                val ltx = tx shr shift
                                val lty = ty shr shift
                                val k = MapTileCache.key(layer, effectiveZ, ltx, lty)
                                if (MapTileCache.getMemory(k) == null && !MapTileCache.isMissing(k)) {
                                    launch {
                                        val bmp = MapTileCache.loadTile(context, layer, effectiveZ, ltx, lty)
                                        if (bmp != null) {
                                            tileTick++
                                        } else if (layer == baseLayer && !MapTileCache.isMissing(k)) {
                                            failedTilesCount++
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            // Double-tap zooms straight into the tapped building/tree
                            .pointerInput(Unit) {
                                detectTapGestures(
                                    onDoubleTap = { tapOffset ->
                                        val curWorld = 256.0 * 2.0.pow(camZoom)
                                        val tapNormX = camXNorm + (tapOffset.x - currentViewW / 2.0) / curWorld
                                        val tapNormY = camYNorm + (tapOffset.y - currentViewH / 2.0) / curWorld
                                        val newZoom = (camZoom + 1.6).coerceAtMost(MAX_ZOOM)
                                        val newWorld = 256.0 * 2.0.pow(newZoom)
                                        val targetX = tapNormX - (tapOffset.x - currentViewW / 2.0) / newWorld
                                        val targetY = tapNormY - (tapOffset.y - currentViewH / 2.0) / newWorld
                                        animateCameraTo(targetX, targetY, newZoom, durationMs = 240)
                                    }
                                )
                            }
                            // Unified jump-free multi-touch pan + centroid-anchored pinch zoom + fling
                            .pointerInput(Unit) {
                                awaitEachGesture {
                                    awaitFirstDown(requireUnconsumed = false)
                                    cancelMotion()
                                    val velocityTracker = VelocityTracker()
                                    var didPinch = false
                                    var didDrag = false

                                    while (true) {
                                        val event = awaitPointerEvent()
                                        if (event.changes.all { !it.pressed }) {
                                            if (didDrag && !didPinch) {
                                                val v = velocityTracker.calculateVelocity()
                                                startFling(v.x, v.y)
                                            }
                                            break
                                        }

                                        // Only transform pointers pressed both before and after this event
                                        // so lifting or placing a second finger NEVER causes a jump!
                                        val active = event.changes.filter { it.pressed && it.previousPressed }
                                        if (active.isEmpty()) continue

                                        if (active.size == 1) {
                                            val c = active[0]
                                            val dx = c.position.x - c.previousPosition.x
                                            val dy = c.position.y - c.previousPosition.y
                                            if (dx != 0f || dy != 0f) {
                                                didDrag = true
                                                val world = 256.0 * 2.0.pow(camZoom)
                                                camXNorm = wrapNormX(camXNorm - dx / world)
                                                camYNorm = (camYNorm - dy / world).coerceIn(0.01, 0.99)
                                                velocityTracker.addPosition(c.uptimeMillis, c.position)
                                                c.consume()
                                            }
                                        } else {
                                            didPinch = true
                                            didDrag = false
                                            velocityTracker.resetTracking()
                                            val prevC = averagePosition(active) { it.previousPosition }
                                            val currC = averagePosition(active) { it.position }
                                            val prevSpan = averageDistance(active, prevC) { it.previousPosition }
                                            val currSpan = averageDistance(active, currC) { it.position }

                                            val zoomFactor = if (prevSpan > 8f && currSpan > 8f) {
                                                (currSpan / prevSpan).toDouble().coerceIn(0.5, 2.0)
                                            } else {
                                                1.0
                                            }

                                            val oldWorld = 256.0 * 2.0.pow(camZoom)
                                            val anchorX = camXNorm + (prevC.x - currentViewW / 2.0) / oldWorld
                                            val anchorY = camYNorm + (prevC.y - currentViewH / 2.0) / oldWorld

                                            val newZoom = (camZoom + log2(zoomFactor)).coerceIn(MIN_ZOOM, MAX_ZOOM)
                                            val newWorld = 256.0 * 2.0.pow(newZoom)

                                            camXNorm = wrapNormX(anchorX - (currC.x - currentViewW / 2.0) / newWorld)
                                            camYNorm = (anchorY - (currC.y - currentViewH / 2.0) / newWorld).coerceIn(0.01, 0.99)
                                            camZoom = newZoom
                                            active.forEach { it.consume() }
                                        }
                                    }
                                }
                            }
                    ) {
                        val unusedTick = tileTick
                        if (unusedTick < 0) return@Canvas

                        val drawTileSize = ceil(tilePx).toInt() + 1
                        val baseBg = if (mapMode == MapBaseMode.SATELLITE) TacticalSlate800 else Color(0xFFE9E6DF)

                        // 1. Base imagery tiles (with smooth bilinear filtering & 6-level parent fallback)
                        for (ty in minTy..maxTy) {
                            for (txRaw in minTx..maxTx) {
                                val tx = ((txRaw % nTiles) + nTiles) % nTiles
                                val left = (size.width / 2f + txRaw * tilePx - centerWorldX.toFloat()).roundToInt()
                                val top = (size.height / 2f + ty * tilePx - centerWorldY.toFloat()).roundToInt()

                                val drawnBase = drawTileOrParentFallback(
                                    layer = baseLayer,
                                    tileZ = tileZ,
                                    tx = tx,
                                    ty = ty,
                                    dstOffset = IntOffset(left, top),
                                    dstSize = IntSize(drawTileSize, drawTileSize)
                                )
                                if (!drawnBase) {
                                    drawRect(
                                        color = baseBg,
                                        topLeft = Offset(left.toFloat(), top.toFloat()),
                                        size = Size(tilePx, tilePx)
                                    )
                                }

                                // Hybrid overlays (roads + place names) over Satellite mode
                                if (mapMode == MapBaseMode.SATELLITE && showLabels) {
                                    drawTileOrParentFallback(
                                        layer = MapTileLayer.ROADS,
                                        tileZ = tileZ,
                                        tx = tx,
                                        ty = ty,
                                        dstOffset = IntOffset(left, top),
                                        dstSize = IntSize(drawTileSize, drawTileSize)
                                    )
                                    drawTileOrParentFallback(
                                        layer = MapTileLayer.PLACES,
                                        tileZ = tileZ,
                                        tx = tx,
                                        ty = ty,
                                        dstOffset = IntOffset(left, top),
                                        dstSize = IntSize(drawTileSize, drawTileSize)
                                    )
                                }
                            }
                        }

                        fun toScreen(pt: LatLon): Offset {
                            val dxNorm = shortestWrapDelta(camXNorm, lonToXNorm(pt.lon))
                            val sx = size.width / 2f + (dxNorm * worldSize).toFloat()
                            val sy = size.height / 2f + ((latToYNorm(pt.lat) - camYNorm) * worldSize).toFloat()
                            return Offset(sx, sy)
                        }

                        // 2. Straight RED Air-Distance LOS Line
                        if (redLinePoints.size >= 2) {
                            val path = Path()
                            redLinePoints.forEachIndexed { idx, pt ->
                                val o = toScreen(pt)
                                if (idx == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y)
                            }
                            drawPath(
                                path = path,
                                color = Color.Black.copy(alpha = 0.55f),
                                style = Stroke(
                                    width = 5.5.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round
                                )
                            )
                            drawPath(
                                path = path,
                                color = Color(0xFFFF1744),
                                style = Stroke(
                                    width = 3.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round
                                )
                            )

                            // Quarter tick dots along the red line
                            val q1 = toScreen(redLinePoints[redLinePoints.size / 4])
                            val q3 = toScreen(redLinePoints[(redLinePoints.size * 3) / 4])
                            drawCircle(color = Color.White, radius = 3.dp.toPx(), center = q1)
                            drawCircle(color = Color(0xFFFF1744), radius = 2.dp.toPx(), center = q1)
                            drawCircle(color = Color.White, radius = 3.dp.toPx(), center = q3)
                            drawCircle(color = Color(0xFFFF1744), radius = 2.dp.toPx(), center = q3)

                            effectiveLink?.let { res ->
                                val midScreen = toScreen(redLinePoints[redLinePoints.size / 2])
                                drawAirDistancePill(
                                    center = midScreen,
                                    text = String.format(Locale.US, "%.2f km", res.distanceKm),
                                    textMeasurer = textMeasurer
                                )
                            }
                        }

                        // 3. Google-style Red Teardrop Pins for Side A & Side B
                        sideA?.let { pt ->
                            drawTeardropSitePin(
                                tip = toScreen(pt),
                                label = "A",
                                accentColor = TacticalEmerald,
                                textMeasurer = textMeasurer
                            )
                        }
                        sideB?.let { pt ->
                            drawTeardropSitePin(
                                tip = toScreen(pt),
                                label = "B",
                                accentColor = TacticalAmber,
                                textMeasurer = textMeasurer
                            )
                        }
                    }

                    // Offline / missing sites notice (top-left)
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
                        }

                        if (failedTilesCount > 4) {
                            Surface(
                                color = TacticalSlate950.copy(alpha = 0.9f),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, TacticalRed.copy(alpha = 0.7f))
                            ) {
                                Text(
                                    text = "Turn on Internet to load map imagery",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TacticalAmber,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }

                    // Bottom-left: Default | Satellite switcher (mirrors familiar map UX)
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = TacticalSlate950.copy(alpha = 0.90f),
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(1.dp, TacticalSlate700)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                MapModeOption(
                                    label = "Default",
                                    selected = mapMode == MapBaseMode.DEFAULT,
                                    onClick = { mapMode = MapBaseMode.DEFAULT },
                                    testTag = "btn_map_mode_default"
                                )
                                MapModeOption(
                                    label = "Satellite",
                                    selected = mapMode == MapBaseMode.SATELLITE,
                                    onClick = { mapMode = MapBaseMode.SATELLITE },
                                    testTag = "btn_map_mode_satellite"
                                )
                            }
                        }

                        if (mapMode == MapBaseMode.SATELLITE) {
                            Surface(
                                onClick = { showLabels = !showLabels },
                                color = if (showLabels) TacticalCyan.copy(alpha = 0.22f) else TacticalSlate950.copy(alpha = 0.9f),
                                shape = RoundedCornerShape(999.dp),
                                border = BorderStroke(1.dp, if (showLabels) TacticalCyan else TacticalSlate700),
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Layers,
                                        contentDescription = "Toggle map labels and roads",
                                        tint = if (showLabels) TacticalCyan else Color.White,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = "Labels",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (showLabels) TacticalCyan else Color.White,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }

                    // Bottom-right: Fit & Zoom Controls
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalAlignment = Alignment.End
                    ) {
                        Surface(
                            onClick = {
                                computeFitBounds()?.let { (fx, fy, fz) ->
                                    animateCameraTo(fx, fy, fz, durationMs = 300)
                                }
                            },
                            color = TacticalSlate950.copy(alpha = 0.92f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, TacticalEmerald.copy(alpha = 0.7f)),
                            modifier = Modifier.minimumInteractiveComponentSize()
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
                                IconButton(
                                    onClick = { animateCameraTo(camXNorm, camYNorm, camZoom + 1.0, 200) }
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = "Zoom in", tint = Color.White)
                                }
                                IconButton(
                                    onClick = { animateCameraTo(camXNorm, camYNorm, camZoom - 1.0, 200) }
                                ) {
                                    Icon(Icons.Default.Remove, contentDescription = "Zoom out", tint = Color.White)
                                }
                            }
                        }
                    }
                }

                // Bottom Bar with Zoom Readout & External Google Maps Launcher
                Surface(
                    color = TacticalSlate950,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Pinch or double-tap to zoom • Slide smoothly along red line",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                            Text(
                                text = String.format(
                                    Locale.US,
                                    "Zoom: %.1f / %.0f  •  %s",
                                    camZoom,
                                    MAX_ZOOM,
                                    if (mapMode == MapBaseMode.SATELLITE) {
                                        if (showLabels) "Satellite + Labels" else "Satellite"
                                    } else {
                                        "Default Street Map"
                                    }
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = TacticalCyan
                            )
                        }
                        if (sideA != null || sideB != null) {
                            OutlinedButton(
                                onClick = {
                                    val url = if (sideA != null && sideB != null) {
                                        val aLat = String.format(Locale.US, "%.6f", sideA.lat)
                                        val aLon = String.format(Locale.US, "%.6f", sideA.lon)
                                        val bLat = String.format(Locale.US, "%.6f", sideB.lat)
                                        val bLon = String.format(Locale.US, "%.6f", sideB.lon)
                                        "https://www.google.com/maps/dir/$aLat,$aLon/$bLat,$bLon/data=!3m1!1e3"
                                    } else {
                                        val pt = sideA ?: sideB!!
                                        val latStr = String.format(Locale.US, "%.6f", pt.lat)
                                        val lonStr = String.format(Locale.US, "%.6f", pt.lon)
                                        "https://www.google.com/maps/@$latStr,$lonStr,18z/data=!3m1!1e3"
                                    }
                                    val uri = Uri.parse(url)
                                    val mapsIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                                        setPackage("com.google.android.apps.maps")
                                    }
                                    val launchedApp = runCatching { context.startActivity(mapsIntent) }.isSuccess
                                    if (!launchedApp) {
                                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                                    }
                                },
                                border = BorderStroke(1.dp, TacticalEmerald.copy(alpha = 0.7f)),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("btn_open_google_maps")
                            ) {
                                Icon(
                                    Icons.Default.OpenInNew,
                                    contentDescription = null,
                                    tint = TacticalEmerald,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Google Maps", style = MaterialTheme.typography.labelSmall, color = TacticalEmerald)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MapModeOption(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(14.dp)
                .background(
                    color = Color.Transparent,
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val stroke = 1.6.dp.toPx()
                val ringColor = if (selected) TacticalEmerald else Color.White.copy(alpha = 0.7f)
                drawCircle(color = ringColor, style = Stroke(width = stroke))
                if (selected) {
                    drawCircle(color = TacticalEmerald, radius = size.minDimension * 0.28f)
                }
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) TacticalEmerald else Color.White
        )
    }
}

private fun DrawScope.drawTileOrParentFallback(
    layer: MapTileLayer,
    tileZ: Int,
    tx: Int,
    ty: Int,
    dstOffset: IntOffset,
    dstSize: IntSize
): Boolean {
    val startZ = tileZ.coerceAtMost(layer.maxZoom)
    val baseShift = tileZ - startZ
    val baseTx = tx shr baseShift
    val baseTy = ty shr baseShift
    val maxLevels = (startZ - 3).coerceAtMost(6)

    for (levelsUp in 0..maxLevels) {
        val pz = startZ - levelsUp
        val scale = 1 shl (baseShift + levelsUp)
        val ptx = baseTx shr levelsUp
        val pty = baseTy shr levelsUp
        val bmp = MapTileCache.getMemory(MapTileCache.key(layer, pz, ptx, pty))
        if (bmp != null) {
            val subW = bmp.width.toFloat() / scale.toFloat()
            val subH = bmp.height.toFloat() / scale.toFloat()
            val srcX = ((tx % scale) * subW).roundToInt().coerceIn(0, bmp.width - 1)
            val srcY = ((ty % scale) * subH).roundToInt().coerceIn(0, bmp.height - 1)
            val srcW = ceil(subW).toInt().coerceAtLeast(1).coerceAtMost(bmp.width - srcX)
            val srcH = ceil(subH).toInt().coerceAtLeast(1).coerceAtMost(bmp.height - srcY)
            drawImage(
                image = bmp,
                srcOffset = IntOffset(srcX, srcY),
                srcSize = IntSize(srcW, srcH),
                dstOffset = dstOffset,
                dstSize = dstSize,
                filterQuality = FilterQuality.Medium
            )
            return true
        }
    }
    return false
}

private fun DrawScope.drawAirDistancePill(
    center: Offset,
    text: String,
    textMeasurer: TextMeasurer
) {
    val layout = textMeasurer.measure(
        text = text,
        style = TextStyle(
            color = Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold
        )
    )
    val padX = 7.dp.toPx()
    val padY = 3.dp.toPx()
    val boxW = layout.size.width + padX * 2f
    val boxH = layout.size.height + padY * 2f
    val boxLeft = center.x - boxW / 2f
    val boxTop = center.y - boxH / 2f
    drawRoundRect(
        color = TacticalSlate950.copy(alpha = 0.92f),
        topLeft = Offset(boxLeft, boxTop),
        size = Size(boxW, boxH),
        cornerRadius = CornerRadius(10.dp.toPx())
    )
    drawRoundRect(
        color = Color(0xFFFF1744),
        topLeft = Offset(boxLeft, boxTop),
        size = Size(boxW, boxH),
        cornerRadius = CornerRadius(10.dp.toPx()),
        style = Stroke(width = 1.4.dp.toPx())
    )
    drawText(
        textLayoutResult = layout,
        topLeft = Offset(boxLeft + padX, boxTop + padY)
    )
}

private fun DrawScope.drawTeardropSitePin(
    tip: Offset,
    label: String,
    accentColor: Color,
    textMeasurer: TextMeasurer
) {
    val pinHeight = 32.dp.toPx()
    val headRadius = 12.dp.toPx()
    val headCenter = Offset(tip.x, tip.y - pinHeight + headRadius)

    val pinPath = Path().apply {
        moveTo(tip.x, tip.y)
        cubicTo(
            tip.x - headRadius * 0.35f, tip.y - pinHeight * 0.32f,
            headCenter.x - headRadius * 1.15f, headCenter.y + headRadius * 0.45f,
            headCenter.x - headRadius, headCenter.y
        )
        arcTo(
            rect = androidx.compose.ui.geometry.Rect(
                headCenter.x - headRadius,
                headCenter.y - headRadius,
                headCenter.x + headRadius,
                headCenter.y + headRadius
            ),
            startAngleDegrees = 180f,
            sweepAngleDegrees = 180f,
            forceMoveTo = false
        )
        cubicTo(
            headCenter.x + headRadius * 1.15f, headCenter.y + headRadius * 0.45f,
            tip.x + headRadius * 0.35f, tip.y - pinHeight * 0.32f,
            tip.x, tip.y
        )
        close()
    }

    // Subtle ground shadow right under exact tip
    drawOval(
        color = Color.Black.copy(alpha = 0.45f),
        topLeft = Offset(tip.x - 6.dp.toPx(), tip.y - 2.5.dp.toPx()),
        size = Size(12.dp.toPx(), 5.dp.toPx())
    )

    // Classic bright red teardrop pin with crisp white border
    drawPath(path = pinPath, color = Color(0xFFEA4335))
    drawPath(path = pinPath, color = Color.White, style = Stroke(width = 1.6.dp.toPx()))

    // Inner dot tinted with site accent (A=emerald, B=amber)
    drawCircle(
        color = accentColor,
        radius = 7.dp.toPx(),
        center = headCenter
    )
    val layout = textMeasurer.measure(
        text = label,
        style = TextStyle(
            color = Color(0xFF0A0F1A),
            fontSize = 10.sp,
            fontWeight = FontWeight.ExtraBold
        )
    )
    drawText(
        textLayoutResult = layout,
        topLeft = Offset(
            headCenter.x - layout.size.width / 2f,
            headCenter.y - layout.size.height / 2f
        )
    )
}

private inline fun averagePosition(
    changes: List<PointerInputChange>,
    selector: (PointerInputChange) -> Offset
): Offset {
    var sx = 0f
    var sy = 0f
    for (c in changes) {
        val p = selector(c)
        sx += p.x
        sy += p.y
    }
    return Offset(sx / changes.size, sy / changes.size)
}

private inline fun averageDistance(
    changes: List<PointerInputChange>,
    centroid: Offset,
    selector: (PointerInputChange) -> Offset
): Float {
    var sum = 0f
    for (c in changes) {
        val p = selector(c)
        sum += hypot(p.x - centroid.x, p.y - centroid.y)
    }
    return sum / changes.size
}

private fun wrapNormX(x: Double): Double {
    val m = x % 1.0
    return if (m < 0.0) m + 1.0 else m
}

private fun shortestWrapDelta(fromNormX: Double, toNormX: Double): Double {
    var d = toNormX - fromNormX
    if (d > 0.5) d -= 1.0
    if (d < -0.5) d += 1.0
    return d
}

private fun lonToXNorm(lon: Double): Double = (lon + 180.0) / 360.0

private fun latToYNorm(lat: Double): Double {
    val clamped = lat.coerceIn(-85.05112878, 85.05112878)
    val rad = Math.toRadians(clamped)
    return (1.0 - ln(tan(rad) + 1.0 / cos(rad)) / PI) / 2.0
}
