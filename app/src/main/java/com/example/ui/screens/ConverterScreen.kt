package com.example.ui.screens

import android.content.Intent
import android.net.Uri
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
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Transform
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.geodesy.LatLon
import com.example.hardware.LocationFixState
import com.example.ui.ConverterInputFormat
import com.example.ui.TacticalUiState
import com.example.ui.components.BangladeshBoundsBanner
import com.example.ui.components.CopyableReadoutRow
import com.example.ui.components.TacticalPanelCard
import com.example.ui.components.TacticalSectionHeader
import com.example.ui.components.TacticalSegmentedRow
import com.example.ui.theme.TacticalAmber
import com.example.ui.theme.TacticalCyan
import com.example.ui.theme.TacticalEmerald
import com.example.ui.theme.TacticalRed
import com.example.ui.theme.TacticalSlate700
import com.example.ui.theme.TacticalSlate950
import java.util.Locale

@Composable
fun ConverterScreen(
    uiState: TacticalUiState,
    onFormatChange: (ConverterInputFormat) -> Unit,
    onMgrsFieldsChange: (zone: String?, squareId: String?, digits: String?) -> Unit,
    onRawInputChange: (String) -> Unit,
    onFillFromGps: () -> Unit,
    onSendToTerminal: (isA: Boolean, latLon: LatLon) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val hasGps = uiState.locationFixState is LocationFixState.Fix

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            TacticalPanelCard(borderColor = TacticalCyan.copy(alpha = 0.5f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "GR ↔ LAT/LON CONVERTER",
                        style = MaterialTheme.typography.titleMedium,
                        color = TacticalCyan
                    )
                    if (hasGps) {
                        OutlinedButton(
                            onClick = onFillFromGps,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            border = BorderStroke(1.dp, TacticalEmerald.copy(alpha = 0.6f))
                        ) {
                            Icon(
                                Icons.Default.MyLocation,
                                contentDescription = null,
                                tint = TacticalEmerald,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Fill GPS", style = MaterialTheme.typography.labelSmall, color = TacticalEmerald)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                TacticalSegmentedRow(
                    items = ConverterInputFormat.entries,
                    selectedItem = uiState.converterFormat,
                    labelProvider = { it.label },
                    onSelect = onFormatChange
                )
                Spacer(modifier = Modifier.height(12.dp))

                if (uiState.converterFormat == ConverterInputFormat.MGRS_GR) {
                    // Quick Bangladesh Zone presets
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("45Q", "46Q", "45R", "46R").forEach { z ->
                            val selected = uiState.converterZone.equals(z, ignoreCase = true)
                            Surface(
                                onClick = { onMgrsFieldsChange(z, null, null) },
                                color = if (selected) TacticalEmerald.copy(alpha = 0.22f) else TacticalSlate950,
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, if (selected) TacticalEmerald else TacticalSlate700),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = z,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) TacticalEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 8.dp, horizontal = 10.dp)
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = uiState.converterZone,
                            onValueChange = { onMgrsFieldsChange(it.uppercase(Locale.US), null, null) },
                            label = { Text("Zone") },
                            placeholder = { Text("46Q") },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.labelMedium,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = TacticalCyan,
                                unfocusedBorderColor = TacticalSlate700,
                                focusedContainerColor = TacticalSlate950,
                                unfocusedContainerColor = TacticalSlate950
                            ),
                            modifier = Modifier
                                .weight(0.9f)
                                .testTag("converter_mgrs_zone_input")
                        )
                        OutlinedTextField(
                            value = uiState.converterSquareId,
                            onValueChange = { onMgrsFieldsChange(null, it.uppercase(Locale.US), null) },
                            label = { Text("100km ID") },
                            placeholder = { Text("BM") },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.labelMedium,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = TacticalCyan,
                                unfocusedBorderColor = TacticalSlate700,
                                focusedContainerColor = TacticalSlate950,
                                unfocusedContainerColor = TacticalSlate950
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("converter_mgrs_square_input")
                        )
                        OutlinedTextField(
                            value = uiState.converterGridDigits,
                            onValueChange = { onMgrsFieldsChange(null, null, it) },
                            label = { Text("E / N (6,8,10)") },
                            placeholder = { Text("3648 3466") },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.labelMedium,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = TacticalCyan,
                                unfocusedBorderColor = TacticalSlate700,
                                focusedContainerColor = TacticalSlate950,
                                unfocusedContainerColor = TacticalSlate950
                            ),
                            modifier = Modifier
                                .weight(1.7f)
                                .testTag("converter_mgrs_digits_input")
                        )
                    }
                } else {
                    val label = when (uiState.converterFormat) {
                        ConverterInputFormat.BTM_GR -> "BTM Easting / Northing or BTM Grid"
                        ConverterInputFormat.DECIMAL_DD -> "Decimal Degrees (Lat, Lon)"
                        ConverterInputFormat.DMS -> "DMS (Deg° Min' Sec\" N/E)"
                        ConverterInputFormat.MGRS_GR -> ""
                    }
                    val hint = when (uiState.converterFormat) {
                        ConverterInputFormat.BTM_GR -> "e.g. E 542031 N 633452 or BTM-56 4203 3345"
                        ConverterInputFormat.DECIMAL_DD -> "e.g. 23.810331, 90.412518"
                        ConverterInputFormat.DMS -> "e.g. 23°48'37.2\"N, 90°24'45.1\"E"
                        ConverterInputFormat.MGRS_GR -> ""
                    }
                    OutlinedTextField(
                        value = uiState.converterRawInput,
                        onValueChange = onRawInputChange,
                        label = { Text(label) },
                        placeholder = { Text(hint) },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.labelMedium,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = TacticalCyan,
                            unfocusedBorderColor = TacticalSlate700,
                            focusedContainerColor = TacticalSlate950,
                            unfocusedContainerColor = TacticalSlate950
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("converter_raw_input")
                    )
                }

                if (uiState.converterError != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = uiState.converterError,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TacticalRed
                    )
                }
            }
        }

        val res = uiState.converterResult
        if (res != null) {
            item {
                TacticalPanelCard(
                    containerColor = TacticalSlate950,
                    borderColor = TacticalEmerald.copy(alpha = 0.6f),
                    modifier = Modifier.testTag("converter_result_card")
                ) {
                    TacticalSectionHeader(
                        title = "CONVERTED COORDINATES",
                        badgeText = "UTM ${res.utm.zone}${res.utm.band}",
                        badgeColor = TacticalEmerald
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    BangladeshBoundsBanner(isOutside = res.isOutsideBangladesh)
                    Spacer(modifier = Modifier.height(10.dp))

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        CopyableReadoutRow("DECIMAL DEGREES (WGS84)", res.decimalStr, TacticalEmerald)
                        CopyableReadoutRow("DMS FORMAT", res.dmsStr)
                        CopyableReadoutRow(
                            "UTM (WGS84 ZONE ${res.utm.zone}${res.utm.band})",
                            String.format(Locale.US, "E %.1f m  N %.1f m", res.utm.easting, res.utm.northing),
                            TacticalCyan
                        )
                        CopyableReadoutRow("MGRS 6-DIGIT (100m)", res.mgrs.formatted6, TacticalAmber)
                        CopyableReadoutRow("MGRS 8-DIGIT (10m)", res.mgrs.formatted8, TacticalEmerald)
                        CopyableReadoutRow("MGRS 10-DIGIT (1m)", res.mgrs.formatted10, TacticalCyan)
                        CopyableReadoutRow(
                            "BTM (EPSG:3106 GULSHAN 303)",
                            "${res.btm.formatted6}  |  ${res.btm.formatted8}  |  ${res.btm.formatted10}"
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = {
                            val latStr = String.format(Locale.US, "%.6f", res.latLon.lat)
                            val lonStr = String.format(Locale.US, "%.6f", res.latLon.lon)
                            val uri = Uri.parse("geo:$latStr,$lonStr?q=$latStr,$lonStr(${Uri.encode(res.mgrs.formatted8)})")
                            val mapIntent = Intent(Intent.ACTION_VIEW, uri)
                            runCatching { context.startActivity(mapIntent) }.onFailure {
                                val webIntent = Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://maps.google.com/?q=$latStr,$lonStr")
                                )
                                context.startActivity(webIntent)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = TacticalEmerald),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Map, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("OPEN ON GOOGLE MAPS", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onSendToTerminal(true, res.latLon) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Send to Term A", style = MaterialTheme.typography.labelSmall)
                        }
                        OutlinedButton(
                            onClick = { onSendToTerminal(false, res.latLon) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Send to Term B", style = MaterialTheme.typography.labelSmall)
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
                            imageVector = Icons.Default.Transform,
                            contentDescription = null,
                            tint = TacticalCyan,
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("Offline Bangladesh & Global Geodesy", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Supports UTM Zones 45Q/46Q/45R/46R, 6/8/10-digit MGRS, EPSG:3106 BTM, Decimal Degrees, and DMS.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }
}
