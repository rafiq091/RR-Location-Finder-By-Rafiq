package com.example.ui.screens

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.minimumInteractiveComponentSize
import com.example.geodesy.GeodesyEngine
import com.example.hardware.CompassSensorManager
import com.example.hardware.CompassSource
import com.example.ui.CompassModePreference
import com.example.ui.TacticalUiState
import com.example.ui.components.TacticalPanelCard
import com.example.ui.theme.TacticalAmber
import com.example.ui.theme.TacticalCyan
import com.example.ui.theme.TacticalEmerald
import com.example.ui.theme.TacticalEmeraldDark
import com.example.ui.theme.TacticalRed
import com.example.ui.theme.TacticalSlate700
import com.example.ui.theme.TacticalSlate800
import com.example.ui.theme.TacticalSlate950
import com.example.ui.theme.TacticalWhite
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

@Composable
fun CompassLevelScreen(
    uiState: TacticalUiState,
    onCompassModeChange: (CompassModePreference) -> Unit,
    onSetGyroReference: (Double) -> Unit,
    onTargetBearingInputChange: (String) -> Unit,
    onToggleUnitMils: (Boolean) -> Unit,
    onLockBearing: (Double?) -> Unit,
    onToggleSoundAlert: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reading = uiState.compassReading
    val azimuth = reading.azimuthDeg.toDouble()
    val mils = GeodesyEngine.degreesToMils(azimuth)
    val cardinal = GeodesyEngine.cardinalDirection(azimuth)
    val magStrength = reading.magneticFieldMicroTesla
    val isInterference = reading.magneticInterference || (magStrength > 0f && (magStrength < 22f || magStrength > 65f))
    val showCalibrationWarning = uiState.compassMode == CompassModePreference.MAG &&
        (!reading.hasHardwareCompass || reading.accuracyStatus.needsCalibration || isInterference) ||
        (uiState.compassMode == CompassModePreference.AUTO && (!reading.hasHardwareCompass || isInterference))

    val sourceBadgeText = when (reading.activeSource) {
        CompassSource.GPS -> if (uiState.gpsSpeedKmh >= 3f) {
            String.format(Locale.US, "GPS %.0f km/h", uiState.gpsSpeedKmh)
        } else {
            "GPS COURSE"
        }
        CompassSource.GYRO -> "GYRO SAFE"
        CompassSource.GYRO_HOLD -> "GYRO HOLD"
        CompassSource.MAG -> if (magStrength > 0f) {
            String.format(Locale.US, "%.0f µT • MAG", magStrength)
        } else {
            "MAGNETIC"
        }
    }
    val sourceBadgeColor = when (reading.activeSource) {
        CompassSource.GPS -> TacticalCyan
        CompassSource.GYRO -> TacticalEmerald
        CompassSource.GYRO_HOLD -> TacticalAmber
        CompassSource.MAG -> if (isInterference) TacticalRed else TacticalEmerald
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (showCalibrationWarning) {
            item {
                Surface(
                    color = TacticalAmber.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, TacticalAmber.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Default.Warning,
                            contentDescription = null,
                            tint = TacticalAmber,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = when {
                                    !reading.hasHardwareCompass -> "NO MAGNETOMETER DETECTED"
                                    reading.activeSource == CompassSource.GYRO_HOLD ->
                                        "IRON DETECTED (${String.format(Locale.US, "%.0f µT", magStrength)}) — GYRO HOLD ON"
                                    isInterference ->
                                        "MAGNETIC INTERFERENCE (${String.format(Locale.US, "%.0f µT", magStrength)})"
                                    else -> reading.accuracyStatus.label
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = TacticalAmber,
                                maxLines = 1
                            )
                            Text(
                                text = when {
                                    !reading.hasHardwareCompass -> "Use GPS mode while moving or manual bearing."
                                    reading.activeSource == CompassSource.GYRO_HOLD ->
                                        "Using gyro to ignore iron/car interference. Move outdoors to re-sync."
                                    else -> "Switch to GYRO (iron-safe) or GPS (moving vehicle)."
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }

        // 360° Tactical Compass Dial Card with Mode Switcher & Corner Bubble Level
        item {
            val isLevel = abs(reading.pitchDeg) <= 1.5f && abs(reading.rollDeg) <= 1.5f
            val dialBorder = if (uiState.isTargetAligned) TacticalEmerald else TacticalSlate700
            TacticalPanelCard(
                containerColor = TacticalSlate950,
                borderColor = dialBorder,
                contentPadding = PaddingValues(10.dp)
            ) {
                // Compact 4-way Mode Switcher (AUTO | GYRO | GPS | MAG)
                Surface(
                    color = TacticalSlate800,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, TacticalSlate700),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        CompassModePreference.entries.forEach { mode ->
                            val selected = uiState.compassMode == mode
                            val activeColor = when (mode) {
                                CompassModePreference.AUTO -> TacticalEmerald
                                CompassModePreference.GYRO -> TacticalAmber
                                CompassModePreference.GPS -> TacticalCyan
                                CompassModePreference.MAG -> TacticalWhite
                            }
                            Surface(
                                color = if (selected) activeColor.copy(alpha = 0.22f) else Color.Transparent,
                                shape = RoundedCornerShape(7.dp),
                                border = if (selected) BorderStroke(1.dp, activeColor.copy(alpha = 0.85f)) else null,
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .clickable { onCompassModeChange(mode) }
                                    .testTag("compass_mode_${mode.name.lowercase(Locale.US)}")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(vertical = 8.dp)
                                ) {
                                    Text(
                                        text = mode.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium,
                                        color = if (selected) activeColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "AZIMUTH",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Surface(
                                color = sourceBadgeColor.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(999.dp),
                                border = BorderStroke(1.dp, sourceBadgeColor.copy(alpha = 0.7f))
                            ) {
                                Text(
                                    text = sourceBadgeText,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = sourceBadgeColor,
                                    maxLines = 1,
                                    modifier = Modifier
                                        .padding(horizontal = 6.dp, vertical = 1.dp)
                                        .testTag("compass_source_badge")
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = String.format(Locale.US, "%03.0f°", azimuth),
                                style = MaterialTheme.typography.displayLarge,
                                color = if (uiState.isTargetAligned) TacticalEmerald else TacticalWhite,
                                modifier = Modifier.testTag("compass_azimuth_text")
                            )
                            Text(
                                text = cardinal,
                                style = MaterialTheme.typography.titleLarge,
                                color = TacticalAmber,
                                modifier = Modifier.padding(bottom = 6.dp)
                            )
                        }
                    }

                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "NATO 6400 MILS",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = String.format(Locale.US, "%04.0f mil", mils),
                            style = MaterialTheme.typography.displayMedium,
                            color = TacticalEmerald
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                // Compass Rose Canvas with Small Bubble Level at Bottom-Right Corner
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1.06f)
                        .semantics { contentDescription = "360 degree tactical compass dial" }
                        .testTag("compass_dial_canvas")
                ) {
                    TacticalCompassCanvas(
                        azimuthDeg = reading.azimuthDeg,
                        targetBearingDeg = uiState.lockedTargetBearingDeg?.toFloat(),
                        isAligned = uiState.isTargetAligned,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(end = 18.dp, bottom = 6.dp)
                            .align(Alignment.Center)
                    )

                    // Compact 2-Axis Bubble Level pinned to bottom-right corner
                    Surface(
                        color = TacticalSlate800.copy(alpha = 0.92f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (isLevel) TacticalEmerald.copy(alpha = 0.85f) else TacticalSlate700
                        ),
                        modifier = Modifier.align(Alignment.BottomEnd)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            BullseyeLevelCanvas(
                                pitchDeg = reading.pitchDeg,
                                rollDeg = reading.rollDeg,
                                isLevel = isLevel,
                                modifier = Modifier
                                    .size(62.dp)
                                    .semantics { contentDescription = "2-axis bullseye spirit level" }
                                    .testTag("bubble_level_canvas")
                            )
                            Text(
                                text = if (isLevel) "LEVEL" else String.format(Locale.US, "P%+.0f° R%+.0f°", reading.pitchDeg, reading.rollDeg),
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                color = if (isLevel) TacticalEmerald else TacticalCyan
                            )
                        }
                    }
                }

                // Contextual quick controls for GYRO (iron-safe) and GPS (vehicle) modes
                if (uiState.compassMode == CompassModePreference.GYRO) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onSetGyroReference(0.0) },
                            border = BorderStroke(1.dp, TacticalAmber.copy(alpha = 0.7f)),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("btn_gyro_set_north")
                        ) {
                            Icon(Icons.Default.MyLocation, contentDescription = null, tint = TacticalAmber, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Set Facing = N (0°)", style = MaterialTheme.typography.labelSmall, color = TacticalAmber, maxLines = 1)
                        }
                        val refBearing = uiState.lockedTargetBearingDeg ?: uiState.linkResult?.forwardBearingDeg
                        if (refBearing != null) {
                            OutlinedButton(
                                onClick = { onSetGyroReference(refBearing) },
                                border = BorderStroke(1.dp, TacticalEmerald.copy(alpha = 0.7f)),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("btn_gyro_set_link")
                            ) {
                                Text(
                                    text = String.format(Locale.US, "Set = %.0f°", refBearing),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TacticalEmerald,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                } else if (uiState.compassMode == CompassModePreference.GPS && !uiState.isCompassUsingGps) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Surface(
                        color = TacticalCyan.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, TacticalCyan.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.GpsFixed, contentDescription = null, tint = TacticalCyan, modifier = Modifier.size(15.dp))
                            Text(
                                text = "Move 5–10m in vehicle/outdoors to lock iron-free GPS course",
                                style = MaterialTheme.typography.labelSmall,
                                color = TacticalCyan
                            )
                        }
                    }
                }

                // Target alignment guidance pill
                uiState.lockedTargetBearingDeg?.let { targetDeg ->
                    Spacer(modifier = Modifier.height(6.dp))
                    val diff = CompassSensorManager.shortestAngleDiff(azimuth, targetDeg)
                    val statusColor = if (uiState.isTargetAligned) TacticalEmerald else TacticalAmber
                    val guidanceText = when {
                        uiState.isTargetAligned -> "ON TARGET — ANTENNA ALIGNED (±2.5°)"
                        diff > 0 -> String.format(Locale.US, "TURN RIGHT +%.1f° (%.0f mil)", abs(diff), GeodesyEngine.degreesToMils(abs(diff)))
                        else -> String.format(Locale.US, "TURN LEFT -%.1f° (%.0f mil)", abs(diff), GeodesyEngine.degreesToMils(abs(diff)))
                    }
                    Surface(
                        color = statusColor.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, statusColor),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = guidanceText,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = statusColor,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }

        // Target Bearing Lock Card
        item {
            TacticalPanelCard(
                borderColor = TacticalAmber.copy(alpha = 0.45f),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("TARGET BEARING LOCK", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = TacticalAmber)
                    IconButton(onClick = onToggleSoundAlert) {
                        Icon(
                            imageVector = if (uiState.soundAlertEnabled) Icons.Default.VolumeUp else Icons.Default.VolumeOff,
                            contentDescription = "Toggle alignment sound alert",
                            tint = if (uiState.soundAlertEnabled) TacticalEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = uiState.targetBearingInput,
                        onValueChange = onTargetBearingInputChange,
                        label = { Text(if (uiState.targetBearingInMils) "Target (0–6400 mils)" else "Target (0–360°)") },
                        placeholder = { Text(if (uiState.targetBearingInMils) "1600" else "135.5") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        textStyle = MaterialTheme.typography.labelMedium,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = TacticalAmber,
                            unfocusedBorderColor = TacticalSlate700,
                            focusedContainerColor = TacticalSlate950,
                            unfocusedContainerColor = TacticalSlate950
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("target_bearing_input")
                    )
                    OutlinedButton(
                        onClick = { onToggleUnitMils(!uiState.targetBearingInMils) },
                        border = BorderStroke(1.dp, TacticalSlate700)
                    ) {
                        Text(if (uiState.targetBearingInMils) "MILS" else "DEG", style = MaterialTheme.typography.labelLarge)
                    }
                    if (uiState.lockedTargetBearingDeg != null) {
                        IconButton(onClick = { onLockBearing(null) }) {
                            Icon(Icons.Default.Clear, contentDescription = "Clear target bearing", tint = TacticalRed)
                        }
                    }
                }

                uiState.linkResult?.let { link ->
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = { onLockBearing(link.forwardBearingDeg) },
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = TacticalEmeraldDark,
                                contentColor = TacticalEmerald
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Explore, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                String.format(Locale.US, "Link Fwd %.1f°", link.forwardBearingDeg),
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        FilledTonalButton(
                            onClick = { onLockBearing(link.backBearingDeg) },
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = TacticalSlate800,
                                contentColor = TacticalAmber
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Explore, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                String.format(Locale.US, "Link Back %.1f°", link.backBearingDeg),
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(8.dp)) }
    }
}

@Composable
private fun TacticalCompassCanvas(
    azimuthDeg: Float,
    targetBearingDeg: Float?,
    isAligned: Boolean,
    modifier: Modifier = Modifier
) {
    val cardinalPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
        }
    }
    val degreePaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.MONOSPACE
        }
    }

    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val radius = size.minDimension / 2f * 0.90f

        // Outer tactical ring
        drawCircle(
            color = Color(0xFF1E293B),
            radius = radius,
            center = Offset(cx, cy)
        )
        drawCircle(
            color = if (isAligned) TacticalEmerald else TacticalSlate700,
            radius = radius,
            center = Offset(cx, cy),
            style = Stroke(width = 4f)
        )

        // Inner concentric radar rings
        drawCircle(
            color = TacticalSlate700.copy(alpha = 0.5f),
            radius = radius * 0.62f,
            center = Offset(cx, cy),
            style = Stroke(width = 2f)
        )
        drawCircle(
            color = TacticalSlate700.copy(alpha = 0.35f),
            radius = radius * 0.30f,
            center = Offset(cx, cy),
            style = Stroke(width = 1.5f)
        )

        // Rotating Compass Rose (-azimuthDeg)
        rotate(degrees = -azimuthDeg, pivot = Offset(cx, cy)) {
            for (deg in 0 until 360 step 5) {
                val rad = Math.toRadians(deg.toDouble() - 90.0)
                val isMajor = deg % 30 == 0
                val isMid = deg % 15 == 0
                val innerR = when {
                    isMajor -> radius * 0.80f
                    isMid -> radius * 0.86f
                    else -> radius * 0.91f
                }
                val start = Offset(
                    cx + (innerR * cos(rad)).toFloat(),
                    cy + (innerR * sin(rad)).toFloat()
                )
                val end = Offset(
                    cx + (radius * 0.96f * cos(rad)).toFloat(),
                    cy + (radius * 0.96f * sin(rad)).toFloat()
                )
                drawLine(
                    color = when {
                        deg == 0 -> TacticalRed
                        isMajor -> TacticalWhite
                        isMid -> Color(0xFF94A3B8)
                        else -> Color(0xFF475569)
                    },
                    start = start,
                    end = end,
                    strokeWidth = if (isMajor) 4f else 2f,
                    cap = StrokeCap.Round
                )

                if (isMajor && deg % 90 != 0) {
                    val textR = radius * 0.68f
                    val tx = cx + (textR * cos(rad)).toFloat()
                    val ty = cy + (textR * sin(rad)).toFloat()
                    degreePaint.color = android.graphics.Color.parseColor("#94A3B8")
                    degreePaint.textSize = radius * 0.11f
                    drawContext.canvas.nativeCanvas.drawText(
                        deg.toString(),
                        tx,
                        ty + degreePaint.textSize * 0.35f,
                        degreePaint
                    )
                }
            }

            // Cardinal letters
            val cardinals = listOf(
                0 to ("N" to android.graphics.Color.parseColor("#EF4444")),
                90 to ("E" to android.graphics.Color.parseColor("#F8FAFC")),
                180 to ("S" to android.graphics.Color.parseColor("#F8FAFC")),
                270 to ("W" to android.graphics.Color.parseColor("#F8FAFC"))
            )
            cardinals.forEach { (deg, pair) ->
                val rad = Math.toRadians(deg.toDouble() - 90.0)
                val textR = radius * 0.67f
                val tx = cx + (textR * cos(rad)).toFloat()
                val ty = cy + (textR * sin(rad)).toFloat()
                cardinalPaint.color = pair.second
                cardinalPaint.textSize = radius * 0.18f
                drawContext.canvas.nativeCanvas.drawText(
                    pair.first,
                    tx,
                    ty + cardinalPaint.textSize * 0.36f,
                    cardinalPaint
                )
            }

            // Target bearing marker on the compass rose
            if (targetBearingDeg != null) {
                val tRad = Math.toRadians(targetBearingDeg.toDouble() - 90.0)
                val markerColor = if (isAligned) TacticalEmerald else TacticalAmber
                val startPt = Offset(cx, cy)
                val endPt = Offset(
                    cx + (radius * 0.94f * cos(tRad)).toFloat(),
                    cy + (radius * 0.94f * sin(tRad)).toFloat()
                )
                drawLine(
                    color = markerColor,
                    start = startPt,
                    end = endPt,
                    strokeWidth = 6f,
                    cap = StrokeCap.Round
                )
                drawCircle(
                    color = markerColor,
                    radius = 12f,
                    center = endPt
                )
            }
        }

        // Fixed Top Lubber Line (Phone heading direction)
        drawLine(
            color = if (isAligned) TacticalEmerald else TacticalAmber,
            start = Offset(cx, cy - radius * 1.07f),
            end = Offset(cx, cy - radius * 0.80f),
            strokeWidth = 7f,
            cap = StrokeCap.Round
        )

        // Center Crosshair
        drawLine(
            color = TacticalEmerald.copy(alpha = 0.6f),
            start = Offset(cx - 24f, cy),
            end = Offset(cx + 24f, cy),
            strokeWidth = 3f
        )
        drawLine(
            color = TacticalEmerald.copy(alpha = 0.6f),
            start = Offset(cx, cy - 24f),
            end = Offset(cx, cy + 24f),
            strokeWidth = 3f
        )
    }
}

@Composable
private fun BullseyeLevelCanvas(
    pitchDeg: Float,
    rollDeg: Float,
    isLevel: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val outerR = size.minDimension / 2f * 0.92f
        val accent = if (isLevel) TacticalEmerald else TacticalCyan

        drawCircle(color = Color(0xFF0B1120), radius = outerR, center = Offset(cx, cy))
        drawCircle(color = accent.copy(alpha = 0.7f), radius = outerR, center = Offset(cx, cy), style = Stroke(3f))
        drawCircle(color = TacticalSlate700, radius = outerR * 0.60f, center = Offset(cx, cy), style = Stroke(2f))
        drawCircle(color = accent.copy(alpha = 0.85f), radius = outerR * 0.24f, center = Offset(cx, cy), style = Stroke(2.5f))

        // Crosshairs
        drawLine(TacticalSlate700, Offset(cx - outerR, cy), Offset(cx + outerR, cy), strokeWidth = 2f)
        drawLine(TacticalSlate700, Offset(cx, cy - outerR), Offset(cx, cy + outerR), strokeWidth = 2f)

        // Map ±30° tilt to radius inside outer ring
        val maxTilt = 30f
        var nx = (rollDeg / maxTilt).coerceIn(-1f, 1f)
        var ny = (-pitchDeg / maxTilt).coerceIn(-1f, 1f)
        val mag = hypot(nx, ny)
        if (mag > 1f) {
            nx /= mag
            ny /= mag
        }

        val bubbleR = outerR * 0.16f
        val travelR = outerR - bubbleR - 6f
        val bx = cx + nx * travelR
        val by = cy + ny * travelR

        drawCircle(
            color = if (isLevel) TacticalEmerald else TacticalAmber,
            radius = bubbleR,
            center = Offset(bx, by)
        )
        drawCircle(
            color = TacticalWhite.copy(alpha = 0.55f),
            radius = bubbleR * 0.35f,
            center = Offset(bx - bubbleR * 0.25f, by - bubbleR * 0.25f)
        )
    }
}
