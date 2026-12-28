package com.example.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Transform
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.GpsFixed
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Transform
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.data.AnalyticsTracker
import com.example.hardware.LocationFixState
import com.example.ui.components.AboutAppDialog
import com.example.ui.components.CopyrightFooter
import com.example.ui.components.SplashScreenOverlay
import com.example.ui.components.UpdateAvailableDialog
import com.example.ui.screens.CompassLevelScreen
import com.example.ui.screens.ConverterScreen
import com.example.ui.screens.LinkPlannerScreen
import com.example.ui.screens.MyLocationScreen
import com.example.ui.theme.TacticalAmber
import com.example.ui.theme.TacticalEmerald
import com.example.ui.theme.TacticalEmeraldDark
import com.example.ui.theme.TacticalSlate700
import com.example.ui.theme.TacticalSlate800
import com.example.ui.theme.TacticalSlate900
import com.example.ui.theme.TacticalSlate950

@Composable
fun SigLinkTacApp(
    viewModel: TacticalViewModel = viewModel(),
    showSplashInitial: Boolean = true,
    enableAutoUpdateCheck: Boolean = true
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val savedStations by viewModel.savedStations.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var showSplash by rememberSaveable { mutableStateOf(showSplashInitial) }
    var showAboutDialog by remember { mutableStateOf(false) }
    val pendingTerminalTarget = remember { mutableStateOf<String?>(null) }

    LaunchedEffect(showSplash, enableAutoUpdateCheck) {
        if (!showSplash && enableAutoUpdateCheck) {
            viewModel.checkForAppUpdate(manual = false)
        }
    }

    LaunchedEffect(uiState.currentTab) {
        AnalyticsTracker.logScreenView(context, uiState.currentTab.label)
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            viewModel.requestGpsFix(pendingTerminalTarget.value)
        } else {
            Toast.makeText(context, "Location permission denied", Toast.LENGTH_SHORT).show()
        }
        pendingTerminalTarget.value = null
    }

    fun triggerGps(assignToTerminal: String? = null) {
        if (viewModel.hasLocationPermission()) {
            viewModel.requestGpsFix(assignToTerminal)
        } else {
            pendingTerminalTarget.value = assignToTerminal
            locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    BackHandler(
        enabled = uiState.currentTab != TacticalTab.LINK_PLANNER &&
            !(uiState.currentTab == TacticalTab.CONVERTER && uiState.converterMode != ConverterScreenMode.MENU)
    ) {
        viewModel.selectTab(TacticalTab.LINK_PLANNER)
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(TacticalSlate900)
    ) {
        val useRail = maxWidth >= 700.dp

        if (useRail) {
            Row(modifier = Modifier.fillMaxSize()) {
                NavigationRail(
                    containerColor = TacticalSlate950,
                    modifier = Modifier.fillMaxHeight()
                ) {
                    TacticalTab.entries.forEach { tab ->
                        val selected = uiState.currentTab == tab
                        NavigationRailItem(
                            selected = selected,
                            onClick = { viewModel.selectTab(tab) },
                            icon = { TabIcon(tab = tab, selected = selected) },
                            label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = TacticalEmerald,
                                selectedTextColor = TacticalEmerald,
                                indicatorColor = TacticalEmeraldDark,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                            modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    TacticalTopHeader(
                        uiState = uiState,
                        onOpenAbout = { showAboutDialog = true }
                    )
                    Box(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        Box(modifier = Modifier.widthIn(max = 760.dp).fillMaxSize()) {
                            ActiveTabContent(
                                uiState = uiState,
                                savedStations = savedStations,
                                viewModel = viewModel,
                                onTriggerGps = ::triggerGps
                            )
                        }
                    }
                    CopyrightFooter()
                }
            }
        } else {
            Scaffold(
                containerColor = TacticalSlate900,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                topBar = {
                    TacticalTopHeader(
                        uiState = uiState,
                        onOpenAbout = { showAboutDialog = true }
                    )
                },
                bottomBar = {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        CopyrightFooter()
                        NavigationBar(
                            containerColor = TacticalSlate950,
                            windowInsets = WindowInsets.navigationBars,
                            tonalElevation = 0.dp
                        ) {
                            TacticalTab.entries.forEach { tab ->
                                val selected = uiState.currentTab == tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { viewModel.selectTab(tab) },
                                    icon = { TabIcon(tab = tab, selected = selected) },
                                    label = {
                                        Text(
                                            text = tab.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = TacticalEmerald,
                                        selectedTextColor = TacticalEmerald,
                                        indicatorColor = TacticalEmeraldDark,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    ActiveTabContent(
                        uiState = uiState,
                        savedStations = savedStations,
                        viewModel = viewModel,
                        onTriggerGps = ::triggerGps
                    )
                }
            }
        }

        if (showAboutDialog) {
            AboutAppDialog(
                updateState = uiState.updateState,
                onCheckForUpdate = {
                    AnalyticsTracker.logFeatureUsed(context, "update_check")
                    viewModel.checkForAppUpdate(manual = true)
                },
                onDismiss = {
                    showAboutDialog = false
                    viewModel.clearManualUpdateStatus()
                }
            )
        }

        val availableUpdate = uiState.updateState as? UpdateUiState.Available
        if (availableUpdate != null && availableUpdate.showDialog) {
            UpdateAvailableDialog(
                info = availableUpdate.info,
                onDownload = {
                    AnalyticsTracker.logFeatureUsed(context, "update_download_clicked")
                    Toast.makeText(
                        context,
                        context.getString(com.example.R.string.update_download_toast),
                        Toast.LENGTH_LONG
                    ).show()
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(availableUpdate.info.releasePageUrl))
                    runCatching { context.startActivity(intent) }
                        .onFailure {
                            Toast.makeText(context, "Unable to open browser", Toast.LENGTH_SHORT).show()
                        }
                    viewModel.dismissUpdateDialog()
                },
                onDismiss = viewModel::dismissUpdateDialog
            )
        }

        SplashScreenOverlay(
            visible = showSplash,
            onFinished = { showSplash = false },
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun ActiveTabContent(
    uiState: TacticalUiState,
    savedStations: List<com.example.data.StationProfileEntity>,
    viewModel: TacticalViewModel,
    onTriggerGps: (String?) -> Unit
) {
    when (uiState.currentTab) {
        TacticalTab.LINK_PLANNER -> LinkPlannerScreen(
            uiState = uiState,
            savedStations = savedStations,
            onUpdateTerminalLatLon = viewModel::updateTerminalLatLon,
            onEnableManualSideA = viewModel::enableManualSideA,
            onUseGpsForTerminal = { isA -> onTriggerGps(if (isA) "A" else "B") },
            onSwapTerminals = viewModel::swapTerminals,
            onSaveStation = { name, latLon, notes ->
                viewModel.saveStation(name, latLon, null, notes)
            },
            onLoadStationToTerminal = { isA, station ->
                viewModel.setTerminalCoordinate(isA, com.example.geodesy.LatLon(station.latitude, station.longitude))
            },
            onDeleteStation = viewModel::deleteStation,
            onLockBearingInCompass = { deg ->
                viewModel.lockTargetBearing(deg, navigateToCompass = true)
            },
            onFetchDualElevation = viewModel::fetchDualElevation,
            onBuildShareMessage = viewModel::buildTacticalShareMessage
        )
        TacticalTab.MY_LOCATION -> MyLocationScreen(
            uiState = uiState,
            onRequestGpsFix = { onTriggerGps(null) },
            onStopGpsTracking = viewModel::stopGpsTracking,
            onUpdateCallsign = viewModel::updateCustomStationCallsign,
            onBuildShareMessage = viewModel::buildTacticalShareMessage,
            onSendToTerminal = { isA, latLon ->
                viewModel.setTerminalCoordinate(isA, latLon)
                viewModel.selectTab(TacticalTab.LINK_PLANNER)
            },
            onSaveStation = viewModel::saveStation
        )
        TacticalTab.CONVERTER -> ConverterScreen(
            uiState = uiState,
            onModeChange = viewModel::setConverterMode,
            onLatLonChange = viewModel::updateConverterLatLon,
            onShowGrAndMapSheet = viewModel::showConverterGrAndMapSheet,
            onRequestOwnLocation = { onTriggerGps("CONVERTER") },
            onMapSheetAndGrChange = viewModel::updateConverterMapSheetAndGr,
            onShowLatLonFromGr = viewModel::showConverterLatLonFromGr,
            onSendToTerminal = { isA, latLon ->
                viewModel.setTerminalCoordinate(isA, latLon)
                viewModel.selectTab(TacticalTab.LINK_PLANNER)
            }
        )
        TacticalTab.COMPASS -> CompassLevelScreen(
            uiState = uiState,
            onCompassModeChange = { mode ->
                viewModel.setCompassMode(mode)
                if (mode == CompassModePreference.GPS && !uiState.isTrackingGps) {
                    onTriggerGps(null)
                }
            },
            onSetGyroReference = viewModel::setGyroReferenceHeading,
            onTargetBearingInputChange = viewModel::updateTargetBearingInput,
            onToggleUnitMils = viewModel::toggleTargetBearingUnit,
            onLockBearing = { deg -> viewModel.lockTargetBearing(deg, navigateToCompass = false) },
            onToggleSoundAlert = viewModel::toggleSoundAlert
        )
    }
}

@Composable
private fun TacticalTopHeader(
    uiState: TacticalUiState,
    onOpenAbout: () -> Unit
) {
    Surface(
        color = TacticalSlate950,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.statusBarsPadding()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.siglink_icon),
                        contentDescription = stringResource(R.string.cd_app_logo),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(8.dp))
                    )
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    val gpsFix = uiState.locationFixState as? LocationFixState.Fix
                    val isSeeking = uiState.locationFixState is LocationFixState.Acquiring
                    if (gpsFix != null || isSeeking) {
                        Surface(
                            color = if (gpsFix != null) TacticalEmeraldDark else TacticalSlate800,
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(
                                1.dp,
                                if (gpsFix != null) TacticalEmerald.copy(alpha = 0.7f) else TacticalSlate700
                            )
                        ) {
                            Text(
                                text = if (gpsFix != null) {
                                    "GPS ±${gpsFix.accuracyMeters?.toInt() ?: 0}m"
                                } else {
                                    "GPS SEEK"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (gpsFix != null) TacticalEmerald else TacticalAmber,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = onOpenAbout,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("btn_about_info")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = stringResource(R.string.cd_about_app),
                            tint = TacticalEmerald,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
            HorizontalDivider(color = TacticalSlate700)
        }
    }
}

@Composable
private fun TabIcon(tab: TacticalTab, selected: Boolean) {
    val icon = when (tab) {
        TacticalTab.LINK_PLANNER -> if (selected) Icons.Filled.Radar else Icons.Outlined.Radar
        TacticalTab.MY_LOCATION -> if (selected) Icons.Filled.GpsFixed else Icons.Outlined.GpsFixed
        TacticalTab.CONVERTER -> if (selected) Icons.Filled.Transform else Icons.Outlined.Transform
        TacticalTab.COMPASS -> if (selected) Icons.Filled.Explore else Icons.Outlined.Explore
    }
    Icon(imageVector = icon, contentDescription = tab.label)
}
