package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.GpsNotFixed
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.geodesy.BangladeshBounds
import com.example.geodesy.GeodesyEngine
import com.example.geodesy.LatLon
import com.example.hardware.LocationFixState
import com.example.ui.TacticalUiState
import com.example.ui.components.BangladeshBoundsBanner
import com.example.ui.components.CopyableReadoutRow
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
import com.example.ui.theme.TacticalSlate950
import java.util.Locale

@Composable
fun MyLocationScreen(
    uiState: TacticalUiState,
    onRequestGpsFix: () -> Unit,
    onStopGpsTracking: () -> Unit,
    onUpdateCallsign: (String) -> Unit,
    onBuildShareMessage: (LocationFixState.Fix) -> String,
    onSendToTerminal: (isA: Boolean, latLon: LatLon) -> Unit,
    onSaveStation: (name: String, latLon: LatLon, alt: Double?, notes: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showSaveDialog by remember { mutableStateOf(false) }
    val currentFix = uiState.locationFixState as? LocationFixState.Fix

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // One-Tap GPS Acquisition Card
        item {
            TacticalPanelCard(borderColor = TacticalEmerald.copy(alpha = 0.5f)) {
                TacticalSectionHeader(
                    title = "HIGH-ACCURACY GPS FIX",
                    badgeText = when (uiState.locationFixState) {
                        is LocationFixState.Fix -> "LOCKED"
                        LocationFixState.Acquiring -> "ACQUIRING"
                        LocationFixState.GpsDisabled -> "GPS OFF"
                        LocationFixState.PermissionRequired -> "PERM REQ"
                        is LocationFixState.Error -> "ERROR"
                        LocationFixState.Idle -> "STANDBY"
                    },
                    badgeColor = when (uiState.locationFixState) {
                        is LocationFixState.Fix -> TacticalEmerald
                        LocationFixState.Acquiring -> TacticalAmber
                        LocationFixState.GpsDisabled, LocationFixState.PermissionRequired, is LocationFixState.Error -> TacticalRed
                        LocationFixState.Idle -> TacticalSlate700
                    }
                )
                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = uiState.customStationCallsign,
                    onValueChange = onUpdateCallsign,
                    label = { Text("Station / Callsign Label (Optional)") },
                    placeholder = { Text("e.g. Alpha-1 Relay (or uses UTC time)") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = TacticalEmerald,
                        unfocusedBorderColor = TacticalSlate700,
                        focusedContainerColor = TacticalSlate950,
                        unfocusedContainerColor = TacticalSlate950
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onRequestGpsFix,
                        colors = ButtonDefaults.buttonColors(containerColor = TacticalEmerald),
                        contentPadding = PaddingValues(vertical = 14.dp, horizontal = 16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("acquire_gps_button")
                    ) {
                        if (uiState.locationFixState is LocationFixState.Acquiring) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Icon(Icons.Default.GpsFixed, contentDescription = null)
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (uiState.isTrackingGps) "REFRESH GPS FIX" else "GET MY LOCATION",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (uiState.isTrackingGps) {
                        OutlinedButton(
                            onClick = onStopGpsTracking,
                            border = BorderStroke(1.dp, TacticalRed.copy(alpha = 0.6f)),
                            contentPadding = PaddingValues(vertical = 14.dp, horizontal = 12.dp)
                        ) {
                            Icon(Icons.Default.Stop, contentDescription = "Stop GPS", tint = TacticalRed)
                        }
                    }
                }

                // Error / Disabled / Permission Banners
                when (val fixState = uiState.locationFixState) {
                    LocationFixState.PermissionRequired -> {
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            color = TacticalRed.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, TacticalRed.copy(alpha = 0.5f))
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Default.Warning, contentDescription = null, tint = TacticalRed)
                                Text(
                                    text = "Location permission is required for GPS fix. Tap GET MY LOCATION to grant permission.",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }
                    LocationFixState.GpsDisabled -> {
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            color = TacticalAmber.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, TacticalAmber.copy(alpha = 0.5f))
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = "Device GPS / Location Services are turned off.",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TacticalAmber
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                OutlinedButton(
                                    onClick = {
                                        context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                                    }
                                ) {
                                    Text("Open Location Settings")
                                }
                            }
                        }
                    }
                    is LocationFixState.Error -> {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(fixState.message, color = TacticalRed, style = MaterialTheme.typography.bodyMedium)
                    }
                    else -> {}
                }
            }
        }

        // Live Fix Display + Simultaneous Formats + Tactical Share
        val fix = currentFix
        if (fix != null) {
            val mgrs = GeodesyEngine.latLonToMgrs(fix.lat, fix.lon)
            val btm = GeodesyEngine.latLonToBtm(fix.lat, fix.lon)
            val topoGr6 = GeodesyEngine.latLonToTopoGr6(fix.lat, fix.lon)
            val mapSheet = GeodesyEngine.latLonToMapSheet(fix.lat, fix.lon)
            val dms = GeodesyEngine.formatDmsPair(fix.lat, fix.lon)
            val dd = String.format(Locale.US, "%.6f, %.6f", fix.lat, fix.lon)
            val isOutsideBd = !BangladeshBounds.isWithinBangladesh(fix.lat, fix.lon)

            item {
                TacticalPanelCard(
                    containerColor = TacticalSlate950,
                    borderColor = TacticalEmerald.copy(alpha = 0.6f)
                ) {
                    // Accuracy & Altitude Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val accVal = fix.accuracyMeters
                        val accColor = when {
                            accVal == null -> TacticalAmber
                            accVal <= 10f -> TacticalEmerald
                            accVal <= 30f -> TacticalAmber
                            else -> TacticalRed
                        }
                        Surface(
                            modifier = Modifier.weight(1f),
                            color = accColor.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, accColor.copy(alpha = 0.5f))
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text("ACCURACY", style = MaterialTheme.typography.labelSmall, color = accColor)
                                Text(
                                    text = accVal?.let { String.format(Locale.US, "±%.1f m", it) } ?: "N/A",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = accColor
                                )
                            }
                        }
                        Surface(
                            modifier = Modifier.weight(1f),
                            color = TacticalCyan.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, TacticalCyan.copy(alpha = 0.4f))
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text("ELEVATION (ALT)", style = MaterialTheme.typography.labelSmall, color = TacticalCyan)
                                Text(
                                    text = fix.altitudeMeters?.let { String.format(Locale.US, "%.1f m", it) } ?: "N/A",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = TacticalCyan
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    BangladeshBoundsBanner(isOutside = isOutsideBd)
                    Spacer(modifier = Modifier.height(12.dp))

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        CopyableReadoutRow("DECIMAL DEGREES (WGS84)", dd, TacticalEmerald)
                        CopyableReadoutRow(
                            label = "GR & MAP SHEET (BD TOPO)",
                            value = "GR: $topoGr6\nMap Sheet: $mapSheet",
                            accentColor = TacticalAmber,
                            testTag = "location_gr_map_sheet_row"
                        )
                        CopyableReadoutRow("DMS FORMAT", dms)
                        CopyableReadoutRow("6-DIGIT GR (100m • MGRS)", mgrs.formatted6, TacticalAmber)
                        CopyableReadoutRow("8-DIGIT GR (10m • MGRS)", mgrs.formatted8, TacticalEmerald)
                        CopyableReadoutRow("10-DIGIT GR (1m • MGRS)", mgrs.formatted10, TacticalCyan)
                        CopyableReadoutRow("BTM (BD TRANSVERSE MERCATOR)", "${btm.formatted8}  |  ${btm.formatted10}")
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onSendToTerminal(true, LatLon(fix.lat, fix.lon)) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Set Term A", style = MaterialTheme.typography.labelSmall)
                        }
                        OutlinedButton(
                            onClick = { onSendToTerminal(false, LatLon(fix.lat, fix.lon)) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Set Term B", style = MaterialTheme.typography.labelSmall)
                        }
                        OutlinedButton(
                            onClick = { showSaveDialog = true },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Save", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }

            // One-Tap Share & Comms Dispatch Card
            item {
                val shareMsg = remember(fix, uiState.customStationCallsign) {
                    onBuildShareMessage(fix)
                }
                TacticalPanelCard(borderColor = TacticalAmber.copy(alpha = 0.5f)) {
                    TacticalSectionHeader(
                        title = "INSTANT TACTICAL SHARE",
                        badgeText = "COMMS READY",
                        badgeColor = TacticalAmber
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        color = TacticalSlate950,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, TacticalSlate700),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = shareMsg,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))

                    Button(
                        onClick = {
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "Tactical Position Report")
                                putExtra(Intent.EXTRA_TEXT, shareMsg)
                            }
                            context.startActivity(Intent.createChooser(intent, "Share Position"))
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = TacticalEmerald),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("share_location_button")
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("SHARE LOCATION", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val waIntent = Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://wa.me/?text=${Uri.encode(shareMsg)}")
                                )
                                runCatching { context.startActivity(waIntent) }.onFailure {
                                    val fallback = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, shareMsg)
                                    }
                                    context.startActivity(Intent.createChooser(fallback, "Share via WhatsApp"))
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("WhatsApp", style = MaterialTheme.typography.labelSmall, color = TacticalEmerald)
                        }
                        OutlinedButton(
                            onClick = {
                                val smsIntent = Intent(Intent.ACTION_SENDTO).apply {
                                    data = Uri.parse("smsto:")
                                    putExtra("sms_body", shareMsg)
                                }
                                runCatching { context.startActivity(smsIntent) }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Sms, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("SMS", style = MaterialTheme.typography.labelSmall)
                        }
                        OutlinedButton(
                            onClick = { copyToClipboard(context, "Position Report", shareMsg) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Copy", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        } else {
            item {
                TacticalPanelCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Default.GpsNotFixed,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(34.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("No Active GPS Position", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Tap GET MY LOCATION above to acquire live coordinates, elevation, 6/8/10-digit GR, and instant tactical share.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }

    if (showSaveDialog && currentFix != null) {
        val mgrs8 = remember(currentFix) { GeodesyEngine.latLonToMgrs(currentFix.lat, currentFix.lon).formatted8 }
        SaveStationDialog(
            initialName = uiState.customStationCallsign,
            coordSummary = "GPS Fix • $mgrs8",
            onDismiss = { showSaveDialog = false },
            onConfirm = { name, notes ->
                onSaveStation(name, LatLon(currentFix.lat, currentFix.lon), currentFix.altitudeMeters, notes)
                showSaveDialog = false
            }
        )
    }
}
