package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Terrain
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.LinkElevationReport
import com.example.data.StationProfileEntity
import com.example.geodesy.GeodesyEngine
import com.example.geodesy.LatLon
import com.example.geodesy.LinkCalculationResult
import com.example.hardware.LocationFixState
import com.example.ui.LinkElevationUiState
import com.example.ui.TacticalUiState
import com.example.ui.TerminalUiState
import com.example.ui.components.SatelliteMapDialog
import com.example.ui.components.SaveStationDialog
import com.example.ui.components.TacticalPanelCard
import com.example.ui.components.TacticalSectionHeader
import com.example.ui.components.copyToClipboard
import com.example.ui.theme.TacticalAmber
import com.example.ui.theme.TacticalCyan
import com.example.ui.theme.TacticalEmerald
import com.example.ui.theme.TacticalEmeraldDark
import com.example.ui.theme.TacticalRed
import com.example.ui.theme.TacticalSlate700
import com.example.ui.theme.TacticalSlate800
import com.example.ui.theme.TacticalSlate950
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LinkPlannerScreen(
    uiState: TacticalUiState,
    savedStations: List<StationProfileEntity>,
    onUpdateTerminalLatLon: (isA: Boolean, lat: String, lon: String) -> Unit,
    onEnableManualSideA: () -> Unit,
    onUseGpsForTerminal: (isA: Boolean) -> Unit,
    onSwapTerminals: () -> Unit,
    onSaveStation: (name: String, latLon: LatLon, notes: String) -> Unit,
    onLoadStationToTerminal: (isA: Boolean, station: StationProfileEntity) -> Unit,
    onDeleteStation: (id: Long) -> Unit,
    onLockBearingInCompass: (degrees: Double) -> Unit,
    onFetchDualElevation: () -> Unit,
    onBuildShareMessage: (LocationFixState.Fix) -> String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()

    var showSavedSheetForTerminalA by remember { mutableStateOf<Boolean?>(null) }
    var saveDialogTarget by remember { mutableStateOf<Pair<String, LatLon>?>(null) }
    var showElevationDialog by remember { mutableStateOf(false) }
    var showSatelliteMapDialog by remember { mutableStateOf(false) }

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .testTag("link_planner_list"),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Index 0: First Location (Side A)
        item {
            TerminalInputCard(
                title = "FIRST LOCATION (SIDE A)",
                accentColor = TacticalEmerald,
                isSideA = true,
                isGpsSynced = uiState.isSideASyncedWithGps,
                locationFixState = uiState.locationFixState,
                state = uiState.terminalA,
                testTagPrefix = "terminal_a",
                onEnableManual = onEnableManualSideA,
                onLatLonChange = { lat, lon -> onUpdateTerminalLatLon(true, lat, lon) },
                onUseGps = { onUseGpsForTerminal(true) },
                onSwapTerminals = onSwapTerminals,
                onOpenSaved = { showSavedSheetForTerminalA = true },
                onSaveCurrent = {
                    uiState.terminalA.parsedLatLon?.let {
                        saveDialogTarget = "Side A" to it
                    }
                }
            )
        }

        // Index 1: Second Location (Side B)
        item {
            TerminalInputCard(
                title = "SECOND LOCATION (SIDE B)",
                accentColor = TacticalAmber,
                isSideA = false,
                isGpsSynced = false,
                locationFixState = uiState.locationFixState,
                state = uiState.terminalB,
                testTagPrefix = "terminal_b",
                onEnableManual = {},
                onLatLonChange = { lat, lon -> onUpdateTerminalLatLon(false, lat, lon) },
                onUseGps = { onUseGpsForTerminal(false) },
                onSwapTerminals = onSwapTerminals,
                onOpenSaved = { showSavedSheetForTerminalA = false },
                onSaveCurrent = {
                    uiState.terminalB.parsedLatLon?.let {
                        saveDialogTarget = "Side B" to it
                    }
                }
            )
        }

        // Index 2: Action Button Grid
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { onUseGpsForTerminal(true) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = TacticalEmeraldDark,
                            contentColor = TacticalEmerald
                        ),
                        border = BorderStroke(1.dp, TacticalEmerald.copy(alpha = 0.6f)),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("btn_get_own_gps")
                    ) {
                        Icon(Icons.Default.GpsFixed, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "GET OWN LOCATION\nVIA GPS",
                            style = MaterialTheme.typography.labelSmall,
                            textAlign = TextAlign.Center
                        )
                    }

                    Button(
                        onClick = {
                            val fix = uiState.locationFixState as? LocationFixState.Fix
                            val msg = when {
                                fix != null -> onBuildShareMessage(fix)
                                uiState.terminalA.parsedLatLon != null -> {
                                    val pt = uiState.terminalA.parsedLatLon
                                    val mgrs8 = GeodesyEngine.latLonToMgrs(pt.lat, pt.lon).formatted8
                                    val latStr = String.format(Locale.US, "%.6f", pt.lat)
                                    val lonStr = String.format(Locale.US, "%.6f", pt.lon)
                                    "Side A Position | GR: $mgrs8 | Lat/Lon: $latStr, $lonStr | Google Maps: https://maps.google.com/?q=$latStr,$lonStr"
                                }
                                else -> null
                            }
                            if (msg != null) {
                                val smsIntent = Intent(Intent.ACTION_SENDTO).apply {
                                    data = Uri.parse("smsto:")
                                    putExtra("sms_body", msg)
                                }
                                runCatching { context.startActivity(smsIntent) }
                            } else {
                                onUseGpsForTerminal(true)
                                Toast.makeText(context, "Acquiring GPS for SMS...", Toast.LENGTH_SHORT).show()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = TacticalSlate800,
                            contentColor = TacticalAmber
                        ),
                        border = BorderStroke(1.dp, TacticalAmber.copy(alpha = 0.55f)),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("btn_send_sms")
                    ) {
                        Icon(Icons.Default.Sms, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "SEND OWN LOCATION\nVIA SMS",
                            style = MaterialTheme.typography.labelSmall,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            onFetchDualElevation()
                            showElevationDialog = true
                        },
                        border = BorderStroke(1.dp, TacticalCyan.copy(alpha = 0.5f)),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 9.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("btn_view_elevation")
                    ) {
                        Icon(Icons.Default.Terrain, contentDescription = null, tint = TacticalCyan, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("VIEW ELEVATION", style = MaterialTheme.typography.labelSmall, color = TacticalCyan, maxLines = 1)
                    }

                    OutlinedButton(
                        onClick = {
                            val a = uiState.terminalA.parsedLatLon
                            val b = uiState.terminalB.parsedLatLon
                            val fixPt = (uiState.locationFixState as? LocationFixState.Fix)?.let { LatLon(it.lat, it.lon) }
                            if (a != null || b != null || fixPt != null) {
                                showSatelliteMapDialog = true
                            } else {
                                Toast.makeText(context, "Enter Side A & Side B or sync GPS first", Toast.LENGTH_SHORT).show()
                            }
                        },
                        border = BorderStroke(1.dp, TacticalSlate700),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 9.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("btn_view_in_map")
                    ) {
                        Icon(Icons.Default.Map, contentDescription = null, tint = TacticalEmerald, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("VIEW IN MAP", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }
                }

                Button(
                    onClick = {
                        if (uiState.linkResult != null) {
                            coroutineScope.launch {
                                listState.animateScrollToItem(3)
                            }
                        } else {
                            Toast.makeText(
                                context,
                                "Enter valid Latitude & Longitude for Side A and Side B",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = TacticalEmerald),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(vertical = 10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("btn_calculate_distance")
                ) {
                    Icon(Icons.Default.Calculate, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "CALCULATE DISTANCE & BEARING",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }

        // Index 3: Distance, Bearing, Back Bearing Results right below the Calculate button
        item {
            val result = uiState.linkResult
            if (result != null) {
                LinkTelemetryResultCard(
                    result = result,
                    onLockForward = { onLockBearingInCompass(result.forwardBearingDeg) },
                    onLockBack = { onLockBearingInCompass(result.backBearingDeg) }
                )
            } else {
                TacticalPanelCard(
                    containerColor = TacticalSlate950,
                    borderColor = TacticalSlate700
                ) {
                    Text("Distance: --", style = MaterialTheme.typography.titleMedium, color = TacticalEmerald)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Bearing: --", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Back Bearing: --", style = MaterialTheme.typography.titleMedium, color = TacticalAmber)
                }
            }
        }

        item { Spacer(modifier = Modifier.height(8.dp)) }
    }

    // Dual-Site Elevation Dialog (Side A & Side B comparison in meters & feet)
    if (showElevationDialog) {
        DualElevationDialog(
            elevationState = uiState.elevationState,
            linkResult = uiState.linkResult,
            onRefresh = onFetchDualElevation,
            onDismiss = { showElevationDialog = false }
        )
    }

    // Satellite LOS Map Dialog (Straight Red Line between Side A & Side B)
    if (showSatelliteMapDialog) {
        val fixPt = (uiState.locationFixState as? LocationFixState.Fix)?.let { LatLon(it.lat, it.lon) }
        SatelliteMapDialog(
            sideA = uiState.terminalA.parsedLatLon ?: fixPt,
            sideB = uiState.terminalB.parsedLatLon,
            linkResult = uiState.linkResult,
            onDismiss = { showSatelliteMapDialog = false }
        )
    }

    // Save Station Dialog
    saveDialogTarget?.let { (defaultLabel, latLon) ->
        val mgrs8 = remember(latLon) { GeodesyEngine.latLonToMgrs(latLon.lat, latLon.lon).formatted8 }
        SaveStationDialog(
            initialName = "",
            coordSummary = "$defaultLabel • $mgrs8",
            onDismiss = { saveDialogTarget = null },
            onConfirm = { name, notes ->
                onSaveStation(name, latLon, notes)
                saveDialogTarget = null
            }
        )
    }

    // Saved Stations Bottom Sheet
    showSavedSheetForTerminalA?.let { isTargetA ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showSavedSheetForTerminalA = null },
            sheetState = sheetState,
            containerColor = TacticalSlate800
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TacticalSectionHeader(
                    title = "SAVED STATIONS → ${if (isTargetA) "SIDE A" else "SIDE B"}",
                    badgeText = "${savedStations.size} SAVED"
                )
                if (savedStations.isEmpty()) {
                    Surface(
                        color = TacticalSlate950,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, TacticalSlate700),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Default.Bookmarks,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("No saved station profiles yet", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Enter a valid coordinate on Side A or B and tap Save to store it offline.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        items(savedStations, key = { it.id }) { station ->
                            val mgrs = remember(station.latitude, station.longitude) {
                                GeodesyEngine.latLonToMgrs(station.latitude, station.longitude).formatted8
                            }
                            Surface(
                                onClick = {
                                    onLoadStationToTerminal(isTargetA, station)
                                    showSavedSheetForTerminalA = null
                                },
                                color = TacticalSlate950,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, TacticalSlate700),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = station.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = TacticalEmerald
                                        )
                                        Text(
                                            text = "$mgrs • ${String.format(Locale.US, "%.5f, %.5f", station.latitude, station.longitude)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        if (station.notes.isNotBlank()) {
                                            Text(
                                                text = station.notes,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    IconButton(onClick = { onDeleteStation(station.id) }) {
                                        Icon(
                                            imageVector = Icons.Default.DeleteOutline,
                                            contentDescription = "Delete ${station.name}",
                                            tint = TacticalRed
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun DualElevationDialog(
    elevationState: LinkElevationUiState,
    linkResult: LinkCalculationResult?,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TacticalSlate800,
        title = {
            Text(
                text = "ELEVATION COMPARISON",
                style = MaterialTheme.typography.titleLarge,
                color = Color.White
            )
        },
        text = {
            when (elevationState) {
                LinkElevationUiState.Idle, LinkElevationUiState.Loading -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(color = TacticalCyan, modifier = Modifier.size(24.dp))
                        Text(
                            text = "Fetching Side A & Side B elevation...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                is LinkElevationUiState.Ready -> {
                    val report: LinkElevationReport = elevationState.report
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ElevationSiteTile(
                                title = "SIDE A",
                                elevMeters = report.sideAMeters,
                                accentColor = TacticalEmerald,
                                modifier = Modifier.weight(1f)
                            )
                            ElevationSiteTile(
                                title = "SIDE B",
                                elevMeters = report.sideBMeters,
                                accentColor = TacticalAmber,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        if (report.sideAMeters != null && report.sideBMeters != null) {
                            val diffM = report.sideBMeters - report.sideAMeters
                            val absM = abs(diffM)
                            val absFt = absM * 3.28084
                            val isSame = absM < 0.5
                            val isBHigher = diffM > 0
                            val diffColor = when {
                                isSame -> TacticalEmerald
                                isBHigher -> TacticalAmber
                                else -> TacticalCyan
                            }
                            Surface(
                                color = TacticalSlate950,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, diffColor.copy(alpha = 0.65f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (!isSame) {
                                        Icon(
                                            imageVector = if (isBHigher) Icons.Default.ArrowUpward else Icons.Default.ArrowDownward,
                                            contentDescription = null,
                                            tint = diffColor,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    Column {
                                        Text(
                                            text = "HEIGHT DIFFERENCE",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = when {
                                                isSame -> "Both sites are at equal level (±0.5 m)"
                                                isBHigher -> String.format(
                                                    Locale.US,
                                                    "Side B is %.1f m (%.1f ft) HIGHER than Side A",
                                                    absM,
                                                    absFt
                                                )
                                                else -> String.format(
                                                    Locale.US,
                                                    "Side B is %.1f m (%.1f ft) LOWER than Side A",
                                                    absM,
                                                    absFt
                                                )
                                            },
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = diffColor
                                        )
                                    }
                                }
                            }
                        }

                        if (report.pathProfileMeters.size >= 2) {
                            TerrainLosMiniChart(
                                profile = report.pathProfileMeters,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(76.dp)
                            )
                            val peakM = report.peakMeters
                            val peakFrac = report.peakFraction
                            if (peakM != null && peakFrac != null) {
                                val distInfo = if (linkResult != null) {
                                    String.format(Locale.US, " at %.2f km from Side A", linkResult.distanceKm * peakFrac)
                                } else {
                                    ""
                                }
                                Text(
                                    text = String.format(
                                        Locale.US,
                                        "Peak Terrain Along Line: %.1f m (%.1f ft)%s",
                                        peakM,
                                        peakM * 3.28084,
                                        distInfo
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TacticalCyan
                                )
                            }
                        }

                        if (report.errorMessage != null) {
                            Text(
                                text = report.errorMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                color = TacticalAmber
                            )
                        } else if (report.sourceLabel.isNotBlank()) {
                            Text(
                                text = "Source: ${report.sourceLabel}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onRefresh) {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Refresh")
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = TacticalEmerald)
            ) {
                Text("Close")
            }
        }
    )
}

@Composable
private fun ElevationSiteTile(
    title: String,
    elevMeters: Double?,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = TacticalSlate950,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.5f))
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(title, style = MaterialTheme.typography.labelSmall, color = accentColor)
            Spacer(modifier = Modifier.height(4.dp))
            if (elevMeters != null) {
                Text(
                    text = String.format(Locale.US, "%.1f m", elevMeters),
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = String.format(Locale.US, "%.1f ft", elevMeters * 3.28084),
                    style = MaterialTheme.typography.labelMedium,
                    color = TacticalCyan
                )
            } else {
                Text(
                    text = "--",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Not available",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun TerrainLosMiniChart(
    profile: List<Double>,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = TacticalSlate950,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, TacticalSlate700)
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            val minE = (profile.minOrNull() ?: 0.0) - 2.0
            val maxE = (profile.maxOrNull() ?: 10.0) + 2.0
            val span = (maxE - minE).coerceAtLeast(5.0)
            val stepX = size.width / (profile.size - 1).coerceAtLeast(1)

            fun pointAt(idx: Int): Offset {
                val x = idx * stepX
                val y = size.height - (((profile[idx] - minE) / span).toFloat() * size.height)
                return Offset(x, y)
            }

            val terrainPath = Path()
            profile.indices.forEach { i ->
                val pt = pointAt(i)
                if (i == 0) terrainPath.moveTo(pt.x, pt.y) else terrainPath.lineTo(pt.x, pt.y)
            }
            drawPath(
                path = terrainPath,
                color = TacticalEmerald,
                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )

            val startPt = pointAt(0)
            val endPt = pointAt(profile.lastIndex)
            drawLine(
                color = Color(0xFFFF1744),
                start = startPt,
                end = endPt,
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawCircle(color = TacticalEmerald, radius = 4.dp.toPx(), center = startPt)
            drawCircle(color = TacticalAmber, radius = 4.dp.toPx(), center = endPt)
        }
    }
}

@Composable
private fun LinkTelemetryResultCard(
    result: LinkCalculationResult,
    onLockForward: () -> Unit,
    onLockBack: () -> Unit
) {
    val context = LocalContext.current
    TacticalPanelCard(
        borderColor = TacticalEmerald.copy(alpha = 0.7f),
        containerColor = TacticalSlate950,
        modifier = Modifier.testTag("link_result_card")
    ) {
        TacticalSectionHeader(
            title = "DISTANCE & BEARING RESULT",
            badgeText = "WGS84 VINCENTY",
            badgeColor = TacticalEmerald
        )
        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = "DISTANCE",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = String.format(Locale.US, "%.3f", result.distanceKm),
                style = MaterialTheme.typography.displayLarge,
                color = TacticalEmerald,
                modifier = Modifier.testTag("link_distance_km")
            )
            Text(
                text = "KM",
                style = MaterialTheme.typography.titleLarge,
                color = TacticalEmerald,
                modifier = Modifier.padding(bottom = 6.dp)
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MetricMiniPill(
                label = "METERS",
                value = String.format(Locale.US, "%,.1f m", result.distanceMeters),
                modifier = Modifier.weight(1f)
            )
            MetricMiniPill(
                label = "MILES",
                value = String.format(Locale.US, "%.3f mi", result.distanceMiles),
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(color = TacticalSlate700)
        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            BearingTile(
                title = "BEARING (A→B)",
                deg = result.forwardBearingDeg,
                mils = result.forwardBearingMils,
                accentColor = TacticalEmerald,
                onLockClick = onLockForward,
                testTag = "lock_forward_bearing_button",
                modifier = Modifier.weight(1f)
            )
            BearingTile(
                title = "BACK BEARING (B→A)",
                deg = result.backBearingDeg,
                mils = result.backBearingMils,
                accentColor = TacticalAmber,
                onLockClick = onLockBack,
                testTag = "lock_back_bearing_button",
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
        Surface(
            onClick = {
                val summary = "Distance: ${String.format(Locale.US, "%.3f km (%.0f m)", result.distanceKm, result.distanceMeters)} | Bearing: ${String.format(Locale.US, "%.1f° (%.0f mil)", result.forwardBearingDeg, result.forwardBearingMils)} | Back Bearing: ${String.format(Locale.US, "%.1f° (%.0f mil)", result.backBearingDeg, result.backBearingMils)}"
                copyToClipboard(context, "Link Report", summary)
            },
            color = TacticalSlate800,
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, TacticalSlate700),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "TAP TO COPY FULL LINK REPORT",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(vertical = 9.dp, horizontal = 12.dp)
            )
        }
    }
}

@Composable
private fun MetricMiniPill(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        color = TacticalSlate800,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, TacticalSlate700)
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
private fun BearingTile(
    title: String,
    deg: Double,
    mils: Double,
    accentColor: Color,
    onLockClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = TacticalSlate800,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f))
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = String.format(Locale.US, "%05.1f° %s", deg, GeodesyEngine.cardinalDirection(deg)),
                style = MaterialTheme.typography.titleLarge,
                color = accentColor
            )
            Text(
                text = String.format(Locale.US, "%.0f MILS", mils),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            FilledTonalButton(
                onClick = onLockClick,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = accentColor.copy(alpha = 0.18f),
                    contentColor = accentColor
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(testTag)
            ) {
                Icon(Icons.Default.Explore, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Compass Lock", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun TerminalInputCard(
    title: String,
    accentColor: Color,
    isSideA: Boolean,
    isGpsSynced: Boolean,
    locationFixState: LocationFixState,
    state: TerminalUiState,
    testTagPrefix: String,
    onEnableManual: () -> Unit,
    onLatLonChange: (lat: String, lon: String) -> Unit,
    onUseGps: () -> Unit,
    onSwapTerminals: () -> Unit,
    onOpenSaved: () -> Unit,
    onSaveCurrent: () -> Unit
) {
    val context = LocalContext.current

    TacticalPanelCard(
        borderColor = accentColor.copy(alpha = 0.5f),
        contentPadding = PaddingValues(start = 10.dp, end = 4.dp, top = 2.dp, bottom = 10.dp)
    ) {
        // Slim single-line header with Swap / Saved / Save icons (48.dp touch targets)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = accentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val badgeText = when {
                    isSideA && isGpsSynced && state.parsedLatLon != null -> "GPS"
                    isSideA && isGpsSynced -> "SYNC"
                    state.parsedLatLon != null -> "OK"
                    else -> null
                }
                if (badgeText != null) {
                    Surface(
                        color = accentColor.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(4.dp),
                        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.5f))
                    ) {
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall,
                            color = accentColor,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!isSideA) {
                    IconButton(
                        onClick = onSwapTerminals,
                        modifier = Modifier.testTag("swap_terminals_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.SwapVert,
                            contentDescription = "Swap Side A and Side B",
                            tint = TacticalAmber,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                IconButton(onClick = onOpenSaved) {
                    Icon(
                        imageVector = Icons.Default.Bookmarks,
                        contentDescription = "Load saved station",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = onSaveCurrent,
                    enabled = state.parsedLatLon != null
                ) {
                    Icon(
                        imageVector = Icons.Default.BookmarkAdd,
                        contentDescription = "Save station",
                        tint = if (state.parsedLatLon != null) accentColor else TacticalSlate700,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(end = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (isSideA) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val gpsSelected = isGpsSynced
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (gpsSelected) TacticalEmerald else TacticalSlate950)
                            .border(
                                width = 1.dp,
                                color = if (gpsSelected) TacticalEmerald else TacticalSlate700,
                                shape = RoundedCornerShape(8.dp)
                            )
                            .clickable { onUseGps() }
                            .padding(horizontal = 6.dp, vertical = 7.dp)
                            .testTag("side_a_option_gps"),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.MyLocation,
                            contentDescription = null,
                            tint = if (gpsSelected) Color(0xFF022C22) else TacticalEmerald,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Sync GPS",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            color = if (gpsSelected) Color(0xFF022C22) else MaterialTheme.colorScheme.onSurface
                        )
                    }

                    val manualSelected = !isGpsSynced
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (manualSelected) TacticalEmerald else TacticalSlate950)
                            .border(
                                width = 1.dp,
                                color = if (manualSelected) TacticalEmerald else TacticalSlate700,
                                shape = RoundedCornerShape(8.dp)
                            )
                            .clickable { onEnableManual() }
                            .padding(horizontal = 6.dp, vertical = 7.dp)
                            .testTag("side_a_option_manual"),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = null,
                            tint = if (manualSelected) Color(0xFF022C22) else TacticalAmber,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Manual Lat/Lon",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            color = if (manualSelected) Color(0xFF022C22) else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                if (isGpsSynced && locationFixState == LocationFixState.GpsDisabled) {
                    Surface(
                        color = TacticalAmber.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, TacticalAmber.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Default.Warning, contentDescription = null, tint = TacticalAmber, modifier = Modifier.size(14.dp))
                                Text("Location is OFF", style = MaterialTheme.typography.labelSmall, color = TacticalAmber)
                            }
                            OutlinedButton(
                                onClick = { context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                border = BorderStroke(1.dp, TacticalAmber)
                            ) {
                                Text("Turn On", style = MaterialTheme.typography.labelSmall, color = TacticalAmber)
                            }
                        }
                    }
                }
            }

            // Side-by-side compact Latitude & Longitude fields
            val isReadOnly = isSideA && isGpsSynced
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CompactCoordinateField(
                    label = "Latitude",
                    value = state.latInput,
                    onValueChange = { onLatLonChange(it, state.lonInput) },
                    readOnly = isReadOnly,
                    isError = state.errorMessage != null,
                    accentColor = accentColor,
                    testTag = "${testTagPrefix}_lat_input",
                    modifier = Modifier.weight(1f)
                )
                CompactCoordinateField(
                    label = "Longitude",
                    value = state.lonInput,
                    onValueChange = { onLatLonChange(state.latInput, it) },
                    readOnly = isReadOnly,
                    isError = state.errorMessage != null,
                    accentColor = accentColor,
                    testTag = "${testTagPrefix}_lon_input",
                    modifier = Modifier.weight(1f)
                )
            }

            if (state.errorMessage != null) {
                Text(state.errorMessage, style = MaterialTheme.typography.labelSmall, color = TacticalRed)
            }
        }
    }
}

@Composable
private fun CompactCoordinateField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    readOnly: Boolean,
    isError: Boolean,
    accentColor: Color,
    testTag: String,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    val borderColor = when {
        isError -> TacticalRed
        focused -> accentColor
        else -> TacticalSlate700
    }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (focused) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 10.sp
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(TacticalSlate950)
                .border(
                    width = if (focused || isError) 1.5.dp else 1.dp,
                    color = borderColor,
                    shape = RoundedCornerShape(8.dp)
                )
                .padding(horizontal = 10.dp, vertical = 9.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                readOnly = readOnly,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                cursorBrush = SolidColor(accentColor),
                textStyle = MaterialTheme.typography.labelMedium.copy(
                    color = MaterialTheme.colorScheme.onSurface
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focused = it.isFocused }
                    .testTag(testTag)
            )
        }
    }
}
