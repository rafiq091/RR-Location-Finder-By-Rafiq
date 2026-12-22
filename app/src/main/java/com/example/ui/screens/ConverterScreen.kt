package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.geodesy.LatLon
import com.example.hardware.LocationFixState
import com.example.ui.ConverterResultUi
import com.example.ui.ConverterScreenMode
import com.example.ui.TacticalUiState
import com.example.ui.components.TacticalPanelCard
import com.example.ui.components.copyToClipboard
import com.example.ui.theme.TacticalAmber
import com.example.ui.theme.TacticalCyan
import com.example.ui.theme.TacticalEmerald
import com.example.ui.theme.TacticalEmeraldDark
import com.example.ui.theme.TacticalRed
import com.example.ui.theme.TacticalSlate700
import com.example.ui.theme.TacticalSlate800
import com.example.ui.theme.TacticalSlate950
import java.util.Locale

@Composable
fun ConverterScreen(
    uiState: TacticalUiState,
    onModeChange: (ConverterScreenMode) -> Unit,
    onLatLonChange: (lat: String, lon: String) -> Unit,
    onShowGrAndMapSheet: () -> Unit,
    onRequestOwnLocation: () -> Unit,
    onMapSheetAndGrChange: (mapSheet: String, gr: String) -> Unit,
    onShowLatLonFromGr: () -> Unit,
    onSendToTerminal: (isA: Boolean, latLon: LatLon) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    BackHandler(enabled = uiState.converterMode != ConverterScreenMode.MENU) {
        onModeChange(ConverterScreenMode.MENU)
    }

    when (uiState.converterMode) {
        ConverterScreenMode.MENU -> {
            ConverterModeMenu(
                onSelectLatLonToGr = { onModeChange(ConverterScreenMode.LAT_LON_TO_GR) },
                onSelectGrToLatLon = { onModeChange(ConverterScreenMode.GR_TO_LAT_LON) },
                modifier = modifier
            )
        }
        ConverterScreenMode.LAT_LON_TO_GR -> {
            LatLonToGrScreen(
                uiState = uiState,
                onBack = { onModeChange(ConverterScreenMode.MENU) },
                onLatLonChange = onLatLonChange,
                onShowGrAndMapSheet = onShowGrAndMapSheet,
                onOwnLocation = onRequestOwnLocation,
                onSendLocation = { res -> shareConvertedLocation(context, res) },
                onOpenGoogleMap = { res -> openInGoogleMaps(context, res) },
                onSendToTerminal = onSendToTerminal,
                modifier = modifier
            )
        }
        ConverterScreenMode.GR_TO_LAT_LON -> {
            GrToLatLonScreen(
                uiState = uiState,
                onBack = { onModeChange(ConverterScreenMode.MENU) },
                onMapSheetAndGrChange = onMapSheetAndGrChange,
                onShowLatLon = onShowLatLonFromGr,
                onSendLocation = { res -> shareConvertedLocation(context, res) },
                onOpenGoogleMap = { res -> openInGoogleMaps(context, res) },
                onSendToTerminal = onSendToTerminal,
                modifier = modifier
            )
        }
    }
}

@Composable
private fun ConverterModeMenu(
    onSelectLatLonToGr: () -> Unit,
    onSelectGrToLatLon: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp)
            .testTag("converter_menu_screen"),
        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GrConverterEmblem(
                modifier = Modifier
                    .size(108.dp)
                    .testTag("converter_gr_logo")
            )
            Text(
                text = "COORDINATE & GR CONVERTER",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = TacticalEmerald,
                textAlign = TextAlign.Center
            )
            Text(
                text = "BD Topo 6-Digit GR & 1:50,000 Map Sheet",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }

        Spacer(modifier = Modifier.height(2.dp))

        Button(
            onClick = onSelectLatLonToGr,
            colors = ButtonDefaults.buttonColors(
                containerColor = TacticalEmeraldDark,
                contentColor = TacticalEmerald
            ),
            border = BorderStroke(1.5.dp, TacticalEmerald.copy(alpha = 0.85f)),
            shape = RoundedCornerShape(14.dp),
            elevation = ButtonDefaults.buttonElevation(defaultElevation = 4.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(68.dp)
                .testTag("btn_mode_latlon_to_gr")
        ) {
            Text(
                text = "LATITUDE & LONGITUDE\nTO GR",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White,
                textAlign = TextAlign.Center
            )
        }

        Button(
            onClick = onSelectGrToLatLon,
            colors = ButtonDefaults.buttonColors(
                containerColor = TacticalSlate800,
                contentColor = TacticalAmber
            ),
            border = BorderStroke(1.5.dp, TacticalAmber.copy(alpha = 0.75f)),
            shape = RoundedCornerShape(14.dp),
            elevation = ButtonDefaults.buttonElevation(defaultElevation = 4.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(68.dp)
                .testTag("btn_mode_gr_to_latlon")
        ) {
            Text(
                text = "GR TO\nLATITUDE & LONGITUDE",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                color = TacticalAmber,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun LatLonToGrScreen(
    uiState: TacticalUiState,
    onBack: () -> Unit,
    onLatLonChange: (lat: String, lon: String) -> Unit,
    onShowGrAndMapSheet: () -> Unit,
    onOwnLocation: () -> Unit,
    onSendLocation: (ConverterResultUi?) -> Unit,
    onOpenGoogleMap: (ConverterResultUi?) -> Unit,
    onSendToTerminal: (isA: Boolean, latLon: LatLon) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val res = uiState.converterResult

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag("converter_latlon_to_gr_screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ConverterModeHeader(
            title = "LATITUDE & LONGITUDE TO GR",
            accentColor = TacticalEmerald,
            onBack = onBack
        )

        TacticalPanelCard(borderColor = TacticalEmerald.copy(alpha = 0.5f)) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Latitude:",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    OutlinedTextField(
                        value = uiState.converterLatInput,
                        onValueChange = { onLatLonChange(it, uiState.converterLonInput) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        textStyle = MaterialTheme.typography.titleMedium,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = TacticalEmerald,
                            unfocusedBorderColor = TacticalSlate700,
                            focusedContainerColor = TacticalSlate950,
                            unfocusedContainerColor = TacticalSlate950
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("converter_lat_input")
                    )

                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Longitude:",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    OutlinedTextField(
                        value = uiState.converterLonInput,
                        onValueChange = { onLatLonChange(uiState.converterLatInput, it) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        textStyle = MaterialTheme.typography.titleMedium,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = TacticalEmerald,
                            unfocusedBorderColor = TacticalSlate700,
                            focusedContainerColor = TacticalSlate950,
                            unfocusedContainerColor = TacticalSlate950
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("converter_lon_input")
                    )

                    Spacer(modifier = Modifier.height(4.dp))
                    Surface(
                        color = TacticalSlate950,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(
                            1.dp,
                            if (res != null) TacticalEmerald.copy(alpha = 0.65f) else TacticalSlate700
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("converter_result_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "GR: ${res?.topoGr6 ?: "—"}",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (res != null) TacticalEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.testTag("converter_result_gr_text")
                                )
                                if (res != null) {
                                    IconButton(
                                        onClick = {
                                            copyToClipboard(
                                                context,
                                                "GR & Map Sheet",
                                                "GR: ${res.topoGr6}\nMap Sheet: ${res.mapSheet}"
                                            )
                                        },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.ContentCopy,
                                            contentDescription = "Copy GR and Map Sheet",
                                            tint = TacticalEmerald,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                            Text(
                                text = "Map Sheet: ${res?.mapSheet ?: "—"}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (res != null) TacticalAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("converter_result_sheet_text")
                            )
                            if (res != null) {
                                Text(
                                    text = "MGRS: ${res.mgrs.formatted8}  •  DMS: ${res.dmsStr}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TacticalCyan
                                )
                            }
                        }
                    }

                    if (uiState.converterError != null) {
                        Text(
                            text = uiState.converterError,
                            style = MaterialTheme.typography.labelMedium,
                            color = TacticalRed,
                            modifier = Modifier.testTag("converter_error_text")
                        )
                    } else if (uiState.pendingGpsTarget == "CONVERTER") {
                        when (val fixState = uiState.locationFixState) {
                            LocationFixState.Acquiring -> Text(
                                text = "Acquiring GPS fix...",
                                style = MaterialTheme.typography.labelMedium,
                                color = TacticalCyan,
                                modifier = Modifier.testTag("converter_gps_status_text")
                            )
                            LocationFixState.GpsDisabled -> Text(
                                text = "GPS is turned off. Please enable Location.",
                                style = MaterialTheme.typography.labelMedium,
                                color = TacticalAmber,
                                modifier = Modifier.testTag("converter_gps_status_text")
                            )
                            is LocationFixState.Error -> Text(
                                text = fixState.message,
                                style = MaterialTheme.typography.labelMedium,
                                color = TacticalRed,
                                modifier = Modifier.testTag("converter_gps_status_text")
                            )
                            else -> Unit
                        }
                    }
                }
            }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = {
                        focusManager.clearFocus()
                        onShowGrAndMapSheet()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TacticalEmerald,
                        contentColor = Color(0xFF022C22)
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .testTag("btn_show_gr_map_sheet")
                ) {
                    Text(
                        text = "SHOW GR & MAP SHEET",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.ExtraBold
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = {
                            focusManager.clearFocus()
                            onOwnLocation()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = TacticalEmeraldDark,
                            contentColor = TacticalEmerald
                        ),
                        border = BorderStroke(1.dp, TacticalEmerald.copy(alpha = 0.65f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(56.dp)
                            .testTag("btn_converter_own_location")
                    ) {
                        Icon(Icons.Default.MyLocation, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "OWN LOCATION",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                    }

                    Button(
                        onClick = { onSendLocation(res) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = TacticalSlate800,
                            contentColor = TacticalAmber
                        ),
                        border = BorderStroke(1.dp, TacticalAmber.copy(alpha = 0.65f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(56.dp)
                            .testTag("btn_converter_send_location")
                    ) {
                        Icon(Icons.Default.Sms, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "SEND LOCATION",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                Button(
                    onClick = { onOpenGoogleMap(res) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TacticalSlate800,
                        contentColor = TacticalCyan
                    ),
                    border = BorderStroke(1.dp, TacticalCyan.copy(alpha = 0.65f)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .testTag("btn_converter_google_map")
                ) {
                    Icon(Icons.Default.Map, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "VIEW IN GOOGLE MAP",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.ExtraBold
                    )
                }

                if (res != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onSendToTerminal(true, res.latLon) },
                            border = BorderStroke(1.dp, TacticalEmerald.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("btn_converter_set_a")
                        ) {
                            Icon(Icons.Default.GpsFixed, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Set Term A", style = MaterialTheme.typography.labelSmall)
                        }
                        OutlinedButton(
                            onClick = { onSendToTerminal(false, res.latLon) },
                            border = BorderStroke(1.dp, TacticalAmber.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("btn_converter_set_b")
                        ) {
                            Icon(Icons.Default.Explore, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Set Term B", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
    }
}

@Composable
private fun GrToLatLonScreen(
    uiState: TacticalUiState,
    onBack: () -> Unit,
    onMapSheetAndGrChange: (mapSheet: String, gr: String) -> Unit,
    onShowLatLon: () -> Unit,
    onSendLocation: (ConverterResultUi?) -> Unit,
    onOpenGoogleMap: (ConverterResultUi?) -> Unit,
    onSendToTerminal: (isA: Boolean, latLon: LatLon) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val res = uiState.converterResult

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag("converter_gr_to_latlon_screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ConverterModeHeader(
            title = "GR TO LATITUDE & LONGITUDE",
            accentColor = TacticalAmber,
            onBack = onBack
        )

        TacticalPanelCard(borderColor = TacticalAmber.copy(alpha = 0.5f)) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Map Sheet:",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    OutlinedTextField(
                        value = uiState.converterMapSheetInput,
                        onValueChange = { onMapSheetAndGrChange(it.uppercase(Locale.US), uiState.converterGrInput) },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.titleMedium,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = TacticalAmber,
                            unfocusedBorderColor = TacticalSlate700,
                            focusedContainerColor = TacticalSlate950,
                            unfocusedContainerColor = TacticalSlate950
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("converter_map_sheet_input")
                    )

                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "GR:",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    OutlinedTextField(
                        value = uiState.converterGrInput,
                        onValueChange = { onMapSheetAndGrChange(uiState.converterMapSheetInput, it.uppercase(Locale.US)) },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.titleMedium,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = TacticalAmber,
                            unfocusedBorderColor = TacticalSlate700,
                            focusedContainerColor = TacticalSlate950,
                            unfocusedContainerColor = TacticalSlate950
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("converter_gr_input")
                    )

                    Spacer(modifier = Modifier.height(4.dp))
                    Surface(
                        color = TacticalSlate950,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(
                            1.dp,
                            if (res != null) TacticalEmerald.copy(alpha = 0.65f) else TacticalSlate700
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("converter_result_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Latitude: ${res?.let { String.format(Locale.US, "%.6f", it.latLon.lat) } ?: "—"}",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (res != null) TacticalEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.testTag("converter_result_lat_text")
                                )
                                if (res != null) {
                                    IconButton(
                                        onClick = {
                                            copyToClipboard(context, "Latitude / Longitude", res.decimalStr)
                                        },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.ContentCopy,
                                            contentDescription = "Copy Latitude and Longitude",
                                            tint = TacticalEmerald,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                            Text(
                                text = "Longitude: ${res?.let { String.format(Locale.US, "%.6f", it.latLon.lon) } ?: "—"}",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (res != null) TacticalAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("converter_result_lon_text")
                            )
                            if (res != null) {
                                Text(
                                    text = "DMS: ${res.dmsStr}  •  MGRS: ${res.mgrs.formatted8}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TacticalCyan
                                )
                            }
                        }
                    }

                    if (uiState.converterError != null) {
                        Text(
                            text = uiState.converterError,
                            style = MaterialTheme.typography.labelMedium,
                            color = TacticalRed,
                            modifier = Modifier.testTag("converter_error_text")
                        )
                    }
                }
            }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = {
                        focusManager.clearFocus()
                        onShowLatLon()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TacticalEmerald,
                        contentColor = Color(0xFF022C22)
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .testTag("btn_show_lat_lon")
                ) {
                    Text(
                        text = "SHOW LATITUDE & LONGITUDE",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.ExtraBold
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = {
                            if (res != null) {
                                copyToClipboard(context, "Latitude / Longitude", res.decimalStr)
                            } else {
                                Toast.makeText(context, "Enter Map Sheet & GR first", Toast.LENGTH_SHORT).show()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = TacticalSlate800,
                            contentColor = TacticalEmerald
                        ),
                        border = BorderStroke(1.dp, TacticalEmerald.copy(alpha = 0.65f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(56.dp)
                            .testTag("btn_converter_copy_latlon")
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "COPY LAT / LON",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                    }

                    Button(
                        onClick = { onSendLocation(res) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = TacticalSlate800,
                            contentColor = TacticalAmber
                        ),
                        border = BorderStroke(1.dp, TacticalAmber.copy(alpha = 0.65f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(56.dp)
                            .testTag("btn_converter_send_location")
                    ) {
                        Icon(Icons.Default.Sms, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "SEND LOCATION",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                Button(
                    onClick = { onOpenGoogleMap(res) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TacticalSlate800,
                        contentColor = TacticalCyan
                    ),
                    border = BorderStroke(1.dp, TacticalCyan.copy(alpha = 0.65f)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .testTag("btn_converter_google_map")
                ) {
                    Icon(Icons.Default.Map, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "VIEW IN GOOGLE MAP",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.ExtraBold
                    )
                }

                if (res != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onSendToTerminal(true, res.latLon) },
                            border = BorderStroke(1.dp, TacticalEmerald.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("btn_converter_set_a")
                        ) {
                            Icon(Icons.Default.GpsFixed, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Set Term A", style = MaterialTheme.typography.labelSmall)
                        }
                        OutlinedButton(
                            onClick = { onSendToTerminal(false, res.latLon) },
                            border = BorderStroke(1.dp, TacticalAmber.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("btn_converter_set_b")
                        ) {
                            Icon(Icons.Default.Explore, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Set Term B", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
    }
}

@Composable
private fun ConverterModeHeader(
    title: String,
    accentColor: Color,
    onBack: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("converter_back_button")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back to GR Converter menu",
                tint = accentColor
            )
        }
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.ExtraBold,
            color = Color.White,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun GrConverterEmblem(modifier: Modifier = Modifier) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cx = w / 2f
            val cy = h * 0.46f
            val r = minOf(w, h) * 0.42f

            // Deep-navy circular badge matching app branding
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF132A52), Color(0xFF0B1731), TacticalSlate950),
                    center = Offset(cx, cy * 0.85f),
                    radius = r
                ),
                radius = r,
                center = Offset(cx, cy)
            )

            // Clipped orthographic topographic map grid
            val circleClip = Path().apply {
                addOval(Rect(cx - r, cy - r, cx + r, cy + r))
            }
            clipPath(circleClip) {
                val step = r * 0.42f
                val gridColor = TacticalCyan.copy(alpha = 0.24f)
                val gridStroke = 1.dp.toPx()
                for (i in -2..2) {
                    val x = cx + i * step
                    drawLine(
                        color = gridColor,
                        start = Offset(x, cy - r),
                        end = Offset(x, cy + r),
                        strokeWidth = gridStroke
                    )
                    val y = cy + i * step
                    drawLine(
                        color = gridColor,
                        start = Offset(cx - r, y),
                        end = Offset(cx + r, y),
                        strokeWidth = gridStroke
                    )
                }

                // Highlighted target grid cell
                drawRect(
                    color = TacticalEmerald.copy(alpha = 0.20f),
                    topLeft = Offset(cx - step * 0.5f, cy - step * 0.5f),
                    size = Size(step, step)
                )
                drawRect(
                    color = TacticalEmerald.copy(alpha = 0.78f),
                    topLeft = Offset(cx - step * 0.5f, cy - step * 0.5f),
                    size = Size(step, step),
                    style = Stroke(width = 1.5.dp.toPx())
                )
            }

            // Outer cyan-to-emerald gradient bezel ring
            drawCircle(
                brush = Brush.linearGradient(
                    colors = listOf(TacticalCyan, TacticalEmerald)
                ),
                radius = r,
                center = Offset(cx, cy),
                style = Stroke(width = 2.6.dp.toPx())
            )

            // Crosshair reticle ticks around target cell
            val tickInner = r * 0.36f
            val tickOuter = r * 0.62f
            val tickStroke = 2.dp.toPx()
            drawLine(TacticalCyan, Offset(cx, cy - tickOuter), Offset(cx, cy - tickInner), tickStroke, StrokeCap.Round)
            drawLine(TacticalCyan, Offset(cx, cy + tickInner), Offset(cx, cy + tickOuter), tickStroke, StrokeCap.Round)
            drawLine(TacticalCyan, Offset(cx - tickOuter, cy), Offset(cx - tickInner, cy), tickStroke, StrokeCap.Round)
            drawLine(TacticalCyan, Offset(cx + tickInner, cy), Offset(cx + tickOuter, cy), tickStroke, StrokeCap.Round)

            // Location pin indicator dot at center
            drawCircle(
                color = TacticalEmerald,
                radius = r * 0.14f,
                center = Offset(cx, cy)
            )
            drawCircle(
                color = Color.White,
                radius = r * 0.055f,
                center = Offset(cx, cy)
            )
        }

        // Bottom pill badge showing bidirectional GR conversion
        Surface(
            color = Color(0xFF0B1731),
            shape = RoundedCornerShape(999.dp),
            border = BorderStroke(1.2.dp, TacticalEmerald),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Text(
                text = "GR ⇄ °",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                fontWeight = FontWeight.ExtraBold,
                color = TacticalAmber,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp)
            )
        }
    }
}

private fun shareConvertedLocation(context: Context, res: ConverterResultUi?) {
    if (res == null) {
        Toast.makeText(context, "Enter valid coordinates first", Toast.LENGTH_SHORT).show()
        return
    }
    val latStr = String.format(Locale.US, "%.6f", res.latLon.lat)
    val lonStr = String.format(Locale.US, "%.6f", res.latLon.lon)
    val body = "Location | GR: ${res.topoGr6} | Map Sheet: ${res.mapSheet} | MGRS: ${res.mgrs.formatted8} | Lat/Lon: $latStr, $lonStr | Google Maps: https://maps.google.com/?q=$latStr,$lonStr"
    val smsIntent = Intent(Intent.ACTION_SENDTO).apply {
        data = Uri.parse("smsto:")
        putExtra("sms_body", body)
    }
    runCatching { context.startActivity(smsIntent) }.onFailure {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, body)
        }
        runCatching { context.startActivity(Intent.createChooser(shareIntent, "Send Location")) }
    }
}

private fun openInGoogleMaps(context: Context, res: ConverterResultUi?) {
    if (res == null) {
        Toast.makeText(context, "Enter valid coordinates first", Toast.LENGTH_SHORT).show()
        return
    }
    val latStr = String.format(Locale.US, "%.6f", res.latLon.lat)
    val lonStr = String.format(Locale.US, "%.6f", res.latLon.lon)
    val uri = Uri.parse("geo:$latStr,$lonStr?q=$latStr,$lonStr(${Uri.encode("GR ${res.topoGr6} (${res.mapSheet})")})")
    val mapIntent = Intent(Intent.ACTION_VIEW, uri)
    runCatching { context.startActivity(mapIntent) }.onFailure {
        val webIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://maps.google.com/?q=$latStr,$lonStr")
        )
        runCatching { context.startActivity(webIntent) }
    }
}
