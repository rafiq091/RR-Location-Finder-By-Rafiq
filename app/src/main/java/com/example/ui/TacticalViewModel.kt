package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.AnalyticsTracker
import com.example.data.AppDatabase
import com.example.data.AppUpdateInfo
import com.example.data.ElevationRepository
import com.example.data.LinkElevationReport
import com.example.data.StationProfileEntity
import com.example.data.StationRepository
import com.example.data.UpdateCheckResult
import com.example.data.UpdateRepository
import com.example.geodesy.BangladeshBounds
import com.example.geodesy.BtmCoordinate
import com.example.geodesy.CoordinateInputMode
import com.example.geodesy.GeodesyEngine
import com.example.geodesy.LatLon
import com.example.geodesy.LinkCalculationResult
import com.example.geodesy.MgrsCoordinate
import com.example.geodesy.UtmCoordinate
import com.example.hardware.CompassReading
import com.example.hardware.CompassSensorManager
import com.example.hardware.CompassSource
import com.example.hardware.LocationFixState
import com.example.hardware.LocationTracker
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

enum class TacticalTab(val label: String) {
    LINK_PLANNER("Link"),
    MY_LOCATION("Location"),
    CONVERTER("GR Conv"),
    COMPASS("Compass")
}

enum class ConverterScreenMode {
    MENU,
    LAT_LON_TO_GR,
    GR_TO_LAT_LON
}

enum class CompassModePreference(val label: String) {
    AUTO("AUTO"),
    GYRO("GYRO"),
    GPS("GPS"),
    MAG("MAG")
}

data class TerminalUiState(
    val mode: CoordinateInputMode = CoordinateInputMode.DECIMAL,
    val rawInput: String = "",
    val latInput: String = "",
    val lonInput: String = "",
    val parsedLatLon: LatLon? = null,
    val errorMessage: String? = null,
    val isOutsideBangladesh: Boolean = false
)

data class ConverterResultUi(
    val latLon: LatLon,
    val topoGr6: String,
    val mapSheet: String,
    val decimalStr: String,
    val dmsStr: String,
    val utm: UtmCoordinate,
    val mgrs: MgrsCoordinate,
    val btm: BtmCoordinate,
    val isOutsideBangladesh: Boolean
)

sealed class LinkElevationUiState {
    data object Idle : LinkElevationUiState()
    data object Loading : LinkElevationUiState()
    data class Ready(val report: LinkElevationReport) : LinkElevationUiState()
}

sealed class UpdateUiState {
    data object Idle : UpdateUiState()
    data object Checking : UpdateUiState()
    data class Available(val info: AppUpdateInfo, val showDialog: Boolean = true) : UpdateUiState()
    data object UpToDate : UpdateUiState()
    data object NotFoundOrPrivate : UpdateUiState()
    data object NetworkError : UpdateUiState()
}

data class TacticalUiState(
    val currentTab: TacticalTab = TacticalTab.LINK_PLANNER,
    val terminalA: TerminalUiState = TerminalUiState(),
    val terminalB: TerminalUiState = TerminalUiState(),
    val linkResult: LinkCalculationResult? = null,
    val elevationState: LinkElevationUiState = LinkElevationUiState.Idle,
    val updateState: UpdateUiState = UpdateUiState.Idle,
    val locationFixState: LocationFixState = LocationFixState.Idle,
    val isTrackingGps: Boolean = false,
    val isSideASyncedWithGps: Boolean = false,
    val pendingGpsTarget: String? = null, // "A", "B", "CONVERTER", or null
    val customStationCallsign: String = "",
    val converterMode: ConverterScreenMode = ConverterScreenMode.MENU,
    val converterLatInput: String = "",
    val converterLonInput: String = "",
    val converterMapSheetInput: String = "",
    val converterGrInput: String = "",
    val converterResult: ConverterResultUi? = null,
    val converterError: String? = null,
    val compassReading: CompassReading = CompassReading(),
    val compassMode: CompassModePreference = CompassModePreference.AUTO,
    val manualGyroOffsetDeg: Double? = null,
    val lastGpsCourseDeg: Float? = null,
    val gpsSpeedKmh: Float = 0f,
    val isCompassUsingGps: Boolean = false,
    val lockedTargetBearingDeg: Double? = null,
    val targetBearingInput: String = "",
    val targetBearingInMils: Boolean = false,
    val soundAlertEnabled: Boolean = true,
    val isTargetAligned: Boolean = false
)

class TacticalViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = StationRepository(
        AppDatabase.getInstance(application).stationProfileDao()
    )
    private val elevationRepository = ElevationRepository()
    private val updateRepository = UpdateRepository()
    private val locationTracker = LocationTracker(application)
    private val compassManager = CompassSensorManager(application)

    private val _uiState = MutableStateFlow(TacticalUiState())
    val uiState: StateFlow<TacticalUiState> = _uiState.asStateFlow()

    val savedStations: StateFlow<List<StationProfileEntity>> = repository.stations.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    private var gpsJob: Job? = null
    private var elevationJob: Job? = null
    private var updateJob: Job? = null
    private var hasAutoCheckedUpdate = false
    private var compassJob: Job? = null
    private var lastAlignedBeepMs = 0L

    init {
        startCompassObserver()
    }

    fun selectTab(tab: TacticalTab) {
        _uiState.update { it.copy(currentTab = tab) }
    }

    fun checkForAppUpdate(manual: Boolean) {
        if (!manual && hasAutoCheckedUpdate) return
        if (!manual) hasAutoCheckedUpdate = true

        updateJob?.cancel()
        if (manual) {
            _uiState.update { it.copy(updateState = UpdateUiState.Checking) }
        }
        updateJob = viewModelScope.launch {
            val result = updateRepository.checkForUpdate(
                currentVersionCode = BuildConfig.VERSION_CODE,
                currentVersionName = BuildConfig.VERSION_NAME
            )
            _uiState.update { state ->
                val next = when (result) {
                    is UpdateCheckResult.UpdateAvailable -> UpdateUiState.Available(result.info, showDialog = true)
                    UpdateCheckResult.UpToDate -> if (manual) UpdateUiState.UpToDate else state.updateState
                    UpdateCheckResult.NotFoundOrPrivate -> if (manual) UpdateUiState.NotFoundOrPrivate else state.updateState
                    UpdateCheckResult.NetworkError -> if (manual) UpdateUiState.NetworkError else state.updateState
                }
                state.copy(updateState = next)
            }
        }
    }

    fun dismissUpdateDialog() {
        _uiState.update { state ->
            val current = state.updateState
            if (current is UpdateUiState.Available) {
                state.copy(updateState = current.copy(showDialog = false))
            } else {
                state
            }
        }
    }

    fun clearManualUpdateStatus() {
        _uiState.update { state ->
            when (state.updateState) {
                UpdateUiState.UpToDate,
                UpdateUiState.NotFoundOrPrivate,
                UpdateUiState.NetworkError -> state.copy(updateState = UpdateUiState.Idle)
                else -> state
            }
        }
    }

    // ==================== Tab 1: Link Planner ====================

    fun updateTerminalInput(isTerminalA: Boolean, input: String) {
        _uiState.update { state ->
            val current = if (isTerminalA) state.terminalA else state.terminalB
            val updated = evaluateTerminal(current.mode, input)
            val newState = if (isTerminalA) {
                state.copy(terminalA = updated, isSideASyncedWithGps = false)
            } else {
                state.copy(terminalB = updated)
            }
            recalculateLink(newState)
        }
    }

    fun updateTerminalLatLon(isTerminalA: Boolean, latStr: String, lonStr: String) {
        _uiState.update { state ->
            val current = if (isTerminalA) state.terminalA else state.terminalB
            val updated = evaluateDecimalLatLon(latStr, lonStr, current.mode)
            val newState = if (isTerminalA) {
                state.copy(terminalA = updated, isSideASyncedWithGps = false)
            } else {
                state.copy(terminalB = updated)
            }
            recalculateLink(newState)
        }
    }

    fun enableManualSideA() {
        _uiState.update { it.copy(isSideASyncedWithGps = false, pendingGpsTarget = null) }
    }

    fun updateTerminalMode(isTerminalA: Boolean, newMode: CoordinateInputMode) {
        _uiState.update { state ->
            val current = if (isTerminalA) state.terminalA else state.terminalB
            val updated = if (current.parsedLatLon != null) {
                buildTerminalFromLatLon(newMode, current.parsedLatLon)
            } else {
                TerminalUiState(mode = newMode)
            }
            val newState = if (isTerminalA) state.copy(terminalA = updated) else state.copy(terminalB = updated)
            recalculateLink(newState)
        }
    }

    fun setTerminalCoordinate(isTerminalA: Boolean, latLon: LatLon) {
        _uiState.update { state ->
            val current = if (isTerminalA) state.terminalA else state.terminalB
            val updated = buildTerminalFromLatLon(current.mode, latLon)
            val newState = if (isTerminalA) {
                state.copy(terminalA = updated, isSideASyncedWithGps = false)
            } else {
                state.copy(terminalB = updated)
            }
            recalculateLink(newState)
        }
    }

    fun swapTerminals() {
        _uiState.update { state ->
            val swapped = state.copy(
                terminalA = state.terminalB,
                terminalB = state.terminalA,
                isSideASyncedWithGps = false
            )
            recalculateLink(swapped)
        }
    }

    private fun buildTerminalFromLatLon(mode: CoordinateInputMode, latLon: LatLon): TerminalUiState {
        return TerminalUiState(
            mode = mode,
            rawInput = GeodesyEngine.formatLatLonForMode(latLon, mode),
            latInput = String.format(Locale.US, "%.6f", latLon.lat),
            lonInput = String.format(Locale.US, "%.6f", latLon.lon),
            parsedLatLon = latLon,
            errorMessage = null,
            isOutsideBangladesh = !BangladeshBounds.isWithinBangladesh(latLon.lat, latLon.lon)
        )
    }

    private fun normalizeDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when (ch) {
                in '০'..'৯' -> sb.append(('0'.code + (ch.code - '০'.code)).toChar())
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun evaluateDecimalLatLon(latStr: String, lonStr: String, mode: CoordinateInputMode): TerminalUiState {
        if (latStr.isBlank() && lonStr.isBlank()) {
            return TerminalUiState(mode = mode, latInput = latStr, lonInput = lonStr)
        }
        val lat = normalizeDigits(latStr).trim().toDoubleOrNull()
        val lon = normalizeDigits(lonStr).trim().toDoubleOrNull()
        if (lat != null && lon != null && lat in -90.0..90.0 && lon in -180.0..180.0) {
            val latLon = LatLon(lat, lon)
            return TerminalUiState(
                mode = mode,
                rawInput = "$latStr, $lonStr",
                latInput = latStr,
                lonInput = lonStr,
                parsedLatLon = latLon,
                errorMessage = null,
                isOutsideBangladesh = !BangladeshBounds.isWithinBangladesh(lat, lon)
            )
        }
        val err = when {
            latStr.isBlank() || lonStr.isBlank() -> null
            lat == null || lat !in -90.0..90.0 -> "Invalid Latitude (-90 to 90, e.g. 23.810331)"
            else -> "Invalid Longitude (-180 to 180, e.g. 90.412518)"
        }
        return TerminalUiState(
            mode = mode,
            rawInput = "$latStr, $lonStr",
            latInput = latStr,
            lonInput = lonStr,
            parsedLatLon = null,
            errorMessage = err
        )
    }

    private fun evaluateTerminal(mode: CoordinateInputMode, raw: String): TerminalUiState {
        if (raw.isBlank()) {
            return TerminalUiState(mode = mode, rawInput = raw)
        }
        val parsed = GeodesyEngine.parseCoordinateByMode(raw, mode)
        return if (parsed != null) {
            TerminalUiState(
                mode = mode,
                rawInput = raw,
                latInput = String.format(Locale.US, "%.6f", parsed.lat),
                lonInput = String.format(Locale.US, "%.6f", parsed.lon),
                parsedLatLon = parsed,
                errorMessage = null,
                isOutsideBangladesh = !BangladeshBounds.isWithinBangladesh(parsed.lat, parsed.lon)
            )
        } else {
            TerminalUiState(
                mode = mode,
                rawInput = raw,
                parsedLatLon = null,
                errorMessage = when (mode) {
                    CoordinateInputMode.DECIMAL -> "Format: 23.810331, 90.412518"
                    CoordinateInputMode.DMS -> "Format: 23°48'37.2\"N, 90°24'45.1\"E"
                    CoordinateInputMode.MGRS -> "Format: 46Q BM 3648 3466"
                    CoordinateInputMode.BTM -> "Format: E 542031 N 633452 or BTM-56 4203 3345"
                }
            )
        }
    }

    private fun recalculateLink(state: TacticalUiState): TacticalUiState {
        val a = state.terminalA.parsedLatLon
        val b = state.terminalB.parsedLatLon
        val result = if (a != null && b != null) GeodesyEngine.calculateLink(a, b) else null
        return state.copy(linkResult = result)
    }

    fun saveStation(name: String, latLon: LatLon, elevationMeters: Double? = null, notes: String = "") {
        if (name.isBlank()) return
        viewModelScope.launch {
            repository.saveStation(name, latLon.lat, latLon.lon, elevationMeters, notes)
        }
    }

    fun deleteStation(id: Long) {
        viewModelScope.launch {
            repository.deleteStation(id)
        }
    }

    fun fetchDualElevation() {
        AnalyticsTracker.logFeatureUsed(getApplication(), "elevation_lookup")
        val state = _uiState.value
        val fix = state.locationFixState as? LocationFixState.Fix
        val sideA = state.terminalA.parsedLatLon ?: fix?.let { LatLon(it.lat, it.lon) }
        val sideB = state.terminalB.parsedLatLon
        elevationJob?.cancel()
        elevationJob = viewModelScope.launch {
            _uiState.update { it.copy(elevationState = LinkElevationUiState.Loading) }
            val report = elevationRepository.fetchLinkElevation(
                sideA = sideA,
                sideB = sideB,
                gpsAltitudeFallbackMeters = fix?.altitudeMeters
            )
            _uiState.update { it.copy(elevationState = LinkElevationUiState.Ready(report)) }
        }
    }

    // ==================== Tab 2: GPS Location ====================

    fun hasLocationPermission(): Boolean = locationTracker.hasLocationPermission()

    fun requestGpsFix(assignToTerminal: String? = null) {
        AnalyticsTracker.logFeatureUsed(getApplication(), "gps_fix")
        _uiState.update { state ->
            val existingFix = state.locationFixState as? LocationFixState.Fix
            var nextState = state.copy(
                pendingGpsTarget = if (existingFix != null && assignToTerminal != null) {
                    null
                } else {
                    assignToTerminal
                },
                isSideASyncedWithGps = if (assignToTerminal == "A") true else state.isSideASyncedWithGps
            )
            if (existingFix != null) {
                val latLon = LatLon(existingFix.lat, existingFix.lon)
                if (assignToTerminal == "A" || nextState.isSideASyncedWithGps) {
                    nextState = nextState.copy(
                        terminalA = buildTerminalFromLatLon(nextState.terminalA.mode, latLon)
                    )
                    nextState = recalculateLink(nextState)
                }
                when (assignToTerminal) {
                    "B" -> {
                        nextState = nextState.copy(
                            terminalB = buildTerminalFromLatLon(nextState.terminalB.mode, latLon)
                        )
                        nextState = recalculateLink(nextState)
                    }
                    "CONVERTER" -> {
                        nextState = applyGpsToConverter(nextState, latLon)
                    }
                }
            }
            nextState
        }
        if (!locationTracker.hasLocationPermission()) {
            _uiState.update { it.copy(locationFixState = LocationFixState.PermissionRequired) }
            return
        }
        gpsJob?.cancel()
        gpsJob = viewModelScope.launch {
            _uiState.update { it.copy(isTrackingGps = true) }
            locationTracker.observeLocationFixes().collect { fixState ->
                _uiState.update { state ->
                    val effectiveFixState = if (fixState is LocationFixState.Acquiring && state.locationFixState is LocationFixState.Fix) {
                        state.locationFixState
                    } else {
                        fixState
                    }
                    var nextState = state.copy(
                        locationFixState = effectiveFixState,
                        isTrackingGps = fixState is LocationFixState.Acquiring || fixState is LocationFixState.Fix
                    )
                    if (fixState is LocationFixState.Fix) {
                        val latLon = LatLon(fixState.lat, fixState.lon)
                        if (fixState.speedMps != null) {
                            nextState = nextState.copy(gpsSpeedKmh = (fixState.speedMps * 3.6f).coerceAtLeast(0f))
                        }
                        if (fixState.bearingDeg != null && (fixState.speedMps ?: 0f) >= 0.8f) {
                            nextState = nextState.copy(lastGpsCourseDeg = fixState.bearingDeg)
                        }
                        nextState = applyEffectiveCompass(nextState, nextState.compassReading)
                        if (state.isSideASyncedWithGps || state.pendingGpsTarget == "A") {
                            val updatedA = buildTerminalFromLatLon(nextState.terminalA.mode, latLon)
                            nextState = nextState.copy(
                                terminalA = updatedA,
                                pendingGpsTarget = if (state.pendingGpsTarget == "A") null else nextState.pendingGpsTarget
                            )
                            nextState = recalculateLink(nextState)
                        }
                        when (state.pendingGpsTarget) {
                            "B" -> {
                                val updatedB = buildTerminalFromLatLon(nextState.terminalB.mode, latLon)
                                nextState = nextState.copy(
                                    terminalB = updatedB,
                                    pendingGpsTarget = null
                                )
                                nextState = recalculateLink(nextState)
                            }
                            "CONVERTER" -> {
                                nextState = applyGpsToConverter(nextState, latLon).copy(pendingGpsTarget = null)
                            }
                        }
                    }
                    nextState
                }
            }
        }
    }

    fun stopGpsTracking() {
        gpsJob?.cancel()
        gpsJob = null
        _uiState.update { it.copy(isTrackingGps = false) }
    }

    fun updateCustomStationCallsign(name: String) {
        _uiState.update { it.copy(customStationCallsign = name) }
    }

    fun buildTacticalShareMessage(fix: LocationFixState.Fix): String {
        val label = _uiState.value.customStationCallsign.trim().ifEmpty {
            SimpleDateFormat("HH:mm:ss 'UTC'Z", Locale.US).format(Date(fix.timestampMillis))
        }
        val topoGr6 = GeodesyEngine.latLonToTopoGr6(fix.lat, fix.lon)
        val mapSheet = GeodesyEngine.latLonToMapSheet(fix.lat, fix.lon)
        val mgrs8 = GeodesyEngine.latLonToMgrs(fix.lat, fix.lon).formatted8
        val latStr = String.format(Locale.US, "%.6f", fix.lat)
        val lonStr = String.format(Locale.US, "%.6f", fix.lon)
        return "My Current Position: $label | GR: $topoGr6 | Map Sheet: $mapSheet | MGRS: $mgrs8 | Lat/Lon: $latStr, $lonStr | Google Maps: https://maps.google.com/?q=$latStr,$lonStr"
    }

    // ==================== Tab 3: GR Converter ====================

    fun setConverterMode(mode: ConverterScreenMode) {
        _uiState.update { state ->
            val cleared = state.copy(converterMode = mode, converterError = null)
            when (mode) {
                ConverterScreenMode.MENU -> cleared.copy(converterResult = null)
                ConverterScreenMode.LAT_LON_TO_GR -> recomputeLatLonToGr(cleared, showMissingError = false)
                ConverterScreenMode.GR_TO_LAT_LON -> recomputeGrToLatLon(cleared, showMissingError = false)
            }
        }
    }

    fun updateConverterLatLon(latStr: String, lonStr: String) {
        _uiState.update { state ->
            val next = state.copy(
                converterLatInput = latStr,
                converterLonInput = lonStr,
                converterError = null,
                pendingGpsTarget = if (state.pendingGpsTarget == "CONVERTER") null else state.pendingGpsTarget
            )
            recomputeLatLonToGr(next, showMissingError = false)
        }
    }

    fun showConverterGrAndMapSheet() {
        AnalyticsTracker.logFeatureUsed(getApplication(), "gr_convert_to_gr")
        _uiState.update { state ->
            recomputeLatLonToGr(state, showMissingError = true)
        }
    }

    fun updateConverterMapSheetAndGr(mapSheet: String, gr: String) {
        _uiState.update { state ->
            val next = state.copy(
                converterMapSheetInput = mapSheet,
                converterGrInput = gr,
                converterError = null
            )
            recomputeGrToLatLon(next, showMissingError = false)
        }
    }

    fun showConverterLatLonFromGr() {
        AnalyticsTracker.logFeatureUsed(getApplication(), "gr_convert_to_latlon")
        _uiState.update { state ->
            recomputeGrToLatLon(state, showMissingError = true)
        }
    }

    private fun applyGpsToConverter(state: TacticalUiState, latLon: LatLon): TacticalUiState {
        val next = state.copy(
            converterMode = ConverterScreenMode.LAT_LON_TO_GR,
            converterLatInput = String.format(Locale.US, "%.6f", latLon.lat),
            converterLonInput = String.format(Locale.US, "%.6f", latLon.lon),
            converterError = null
        )
        return recomputeLatLonToGr(next, showMissingError = false)
    }

    private fun buildConverterResult(pt: LatLon): ConverterResultUi {
        return ConverterResultUi(
            latLon = pt,
            topoGr6 = GeodesyEngine.latLonToTopoGr6(pt.lat, pt.lon),
            mapSheet = GeodesyEngine.latLonToMapSheet(pt.lat, pt.lon),
            decimalStr = String.format(Locale.US, "%.6f, %.6f", pt.lat, pt.lon),
            dmsStr = GeodesyEngine.formatDmsPair(pt.lat, pt.lon),
            utm = GeodesyEngine.latLonToUtm(pt.lat, pt.lon),
            mgrs = GeodesyEngine.latLonToMgrs(pt.lat, pt.lon),
            btm = GeodesyEngine.latLonToBtm(pt.lat, pt.lon),
            isOutsideBangladesh = !BangladeshBounds.isWithinBangladesh(pt.lat, pt.lon)
        )
    }

    private fun recomputeLatLonToGr(state: TacticalUiState, showMissingError: Boolean): TacticalUiState {
        val latRaw = state.converterLatInput
        val lonRaw = state.converterLonInput
        if (latRaw.isBlank() || lonRaw.isBlank()) {
            val err = if (showMissingError) "Enter both Latitude and Longitude" else null
            return state.copy(converterResult = null, converterError = err)
        }
        val lat = normalizeDigits(latRaw).trim().toDoubleOrNull()
        val lon = normalizeDigits(lonRaw).trim().toDoubleOrNull()
        if (lat == null || lat !in -90.0..90.0) {
            return state.copy(converterResult = null, converterError = "Invalid Latitude (-90 to 90)")
        }
        if (lon == null || lon !in -180.0..180.0) {
            return state.copy(converterResult = null, converterError = "Invalid Longitude (-180 to 180)")
        }
        return state.copy(
            converterResult = buildConverterResult(LatLon(lat, lon)),
            converterError = null
        )
    }

    private fun recomputeGrToLatLon(state: TacticalUiState, showMissingError: Boolean): TacticalUiState {
        val sheetRaw = normalizeDigits(state.converterMapSheetInput).trim()
        val grRaw = normalizeDigits(state.converterGrInput).trim()

        if (grRaw.isBlank()) {
            val err = if (showMissingError) "Enter 6-digit GR (e.g. 218495) and Map Sheet (e.g. 78 G/1)" else null
            return state.copy(converterResult = null, converterError = err)
        }

        val parsed: LatLon?
        val errMsg: String?
        if (sheetRaw.isNotEmpty()) {
            parsed = GeodesyEngine.mapSheetAndGrToLatLon(sheetRaw, grRaw)
            errMsg = if (parsed == null) {
                "Invalid Map Sheet or GR. Example: Sheet 78 G/1, GR 218495"
            } else {
                null
            }
        } else {
            // Allow full MGRS / BTM if Map Sheet left blank; otherwise prompt for Map Sheet
            val fullCoord = GeodesyEngine.mgrsToLatLon(grRaw) ?: GeodesyEngine.btmToLatLon(grRaw)
            if (fullCoord != null) {
                parsed = fullCoord
                errMsg = null
            } else {
                parsed = null
                errMsg = if (showMissingError || grRaw.all { it.isDigit() || it.isWhitespace() }) {
                    "Enter Map Sheet (e.g. 78 G/1) for 6-digit GR"
                } else {
                    "Invalid GR format"
                }
            }
        }

        if (parsed == null) {
            return state.copy(converterResult = null, converterError = if (showMissingError || (sheetRaw.isNotEmpty() && grRaw.length >= 6)) errMsg else null)
        }
        return state.copy(
            converterResult = buildConverterResult(parsed),
            converterError = null
        )
    }

    // ==================== Tab 4: Compass & Spirit Level ====================

    private fun startCompassObserver() {
        compassJob?.cancel()
        compassJob = viewModelScope.launch {
            compassManager.observeCompass().collect { reading ->
                var shouldTriggerFeedback = false
                var soundEnabled = true

                _uiState.update { state ->
                    val nextState = applyEffectiveCompass(state, reading)
                    val target = nextState.lockedTargetBearingDeg
                    val aligned = if (target != null && (reading.hasHardwareCompass || nextState.isCompassUsingGps)) {
                        abs(CompassSensorManager.shortestAngleDiff(nextState.compassReading.azimuthDeg.toDouble(), target)) <= 2.5
                    } else {
                        false
                    }

                    if (aligned && !state.isTargetAligned && state.currentTab == TacticalTab.COMPASS) {
                        val now = System.currentTimeMillis()
                        if (now - lastAlignedBeepMs > 1200L) {
                            lastAlignedBeepMs = now
                            shouldTriggerFeedback = true
                            soundEnabled = state.soundAlertEnabled
                        }
                    }

                    nextState.copy(isTargetAligned = aligned)
                }

                if (shouldTriggerFeedback) {
                    compassManager.triggerTargetLockFeedback(soundEnabled)
                }
            }
        }
    }

    private fun applyEffectiveCompass(state: TacticalUiState, raw: CompassReading): TacticalUiState {
        val fix = state.locationFixState as? LocationFixState.Fix
        val speedMps = fix?.speedMps ?: 0f
        val gpsBearing = fix?.bearingDeg
        val movingAutoGps = speedMps >= 1.4f && gpsBearing != null
        val movingManualGps = speedMps >= 0.8f && gpsBearing != null

        var manualOffset = state.manualGyroOffsetDeg
        var usingGps = false
        val effective: CompassReading = when (state.compassMode) {
            CompassModePreference.AUTO -> when {
                movingAutoGps -> {
                    usingGps = true
                    raw.copy(azimuthDeg = gpsBearing!!, activeSource = CompassSource.GPS)
                }
                else -> raw
            }
            CompassModePreference.GYRO -> {
                if (raw.hasGyroStabilizer) {
                    if (manualOffset == null) {
                        manualOffset = CompassSensorManager.wrap360(raw.azimuthDeg.toDouble() - raw.rawGyroYawDeg.toDouble())
                    }
                    raw.copy(
                        azimuthDeg = CompassSensorManager.wrap360(raw.rawGyroYawDeg.toDouble() + manualOffset).toFloat(),
                        activeSource = CompassSource.GYRO
                    )
                } else {
                    raw
                }
            }
            CompassModePreference.GPS -> when {
                movingManualGps -> {
                    usingGps = true
                    raw.copy(azimuthDeg = gpsBearing!!, activeSource = CompassSource.GPS)
                }
                state.lastGpsCourseDeg != null -> {
                    usingGps = true
                    raw.copy(azimuthDeg = state.lastGpsCourseDeg, activeSource = CompassSource.GPS)
                }
                else -> raw.copy(activeSource = CompassSource.GPS)
            }
            CompassModePreference.MAG -> {
                raw.copy(
                    azimuthDeg = if (raw.rawMagneticAzimuthDeg != 0f || raw.hasHardwareCompass) raw.rawMagneticAzimuthDeg else raw.azimuthDeg,
                    activeSource = CompassSource.MAG
                )
            }
        }
        return state.copy(
            compassReading = effective,
            manualGyroOffsetDeg = manualOffset,
            isCompassUsingGps = usingGps
        )
    }

    fun setCompassMode(mode: CompassModePreference) {
        AnalyticsTracker.logFeatureUsed(getApplication(), "compass_mode_${mode.name.lowercase(Locale.US)}")
        _uiState.update { state ->
            val resetOffset = if (mode == CompassModePreference.GYRO) {
                if (state.compassReading.hasGyroStabilizer) {
                    CompassSensorManager.wrap360(
                        state.compassReading.azimuthDeg.toDouble() - state.compassReading.rawGyroYawDeg.toDouble()
                    )
                } else null
            } else {
                null
            }
            val updated = state.copy(compassMode = mode, manualGyroOffsetDeg = resetOffset)
            applyEffectiveCompass(updated, updated.compassReading)
        }
    }

    fun setGyroReferenceHeading(knownHeadingDeg: Double) {
        _uiState.update { state ->
            val norm = CompassSensorManager.wrap360(knownHeadingDeg)
            val newOffset = CompassSensorManager.wrap360(norm - state.compassReading.rawGyroYawDeg.toDouble())
            val updated = state.copy(
                compassMode = CompassModePreference.GYRO,
                manualGyroOffsetDeg = newOffset
            )
            applyEffectiveCompass(updated, updated.compassReading.copy(azimuthDeg = norm.toFloat()))
        }
    }

    fun lockTargetBearing(degrees: Double?, navigateToCompass: Boolean = false) {
        val norm = degrees?.let { GeodesyEngine.normalizeDegrees(it) }
        _uiState.update { state ->
            val inputText = if (norm != null) {
                if (state.targetBearingInMils) {
                    String.format(Locale.US, "%.0f", GeodesyEngine.degreesToMils(norm))
                } else {
                    String.format(Locale.US, "%.1f", norm)
                }
            } else {
                ""
            }
            state.copy(
                lockedTargetBearingDeg = norm,
                targetBearingInput = inputText,
                currentTab = if (navigateToCompass) TacticalTab.COMPASS else state.currentTab
            )
        }
    }

    fun updateTargetBearingInput(text: String) {
        _uiState.update { state ->
            val num = text.trim().toDoubleOrNull()
            val deg = when {
                num == null -> null
                state.targetBearingInMils && num in 0.0..6400.0 -> GeodesyEngine.milsToDegrees(num)
                !state.targetBearingInMils && num in 0.0..360.0 -> GeodesyEngine.normalizeDegrees(num)
                else -> null
            }
            state.copy(
                targetBearingInput = text,
                lockedTargetBearingDeg = deg
            )
        }
    }

    fun toggleTargetBearingUnit(inMils: Boolean) {
        _uiState.update { state ->
            val deg = state.lockedTargetBearingDeg
            val updatedText = if (deg != null) {
                if (inMils) {
                    String.format(Locale.US, "%.0f", GeodesyEngine.degreesToMils(deg))
                } else {
                    String.format(Locale.US, "%.1f", deg)
                }
            } else {
                state.targetBearingInput
            }
            state.copy(targetBearingInMils = inMils, targetBearingInput = updatedText)
        }
    }

    fun toggleSoundAlert() {
        _uiState.update { it.copy(soundAlertEnabled = !it.soundAlertEnabled) }
    }

    override fun onCleared() {
        super.onCleared()
        gpsJob?.cancel()
        elevationJob?.cancel()
        updateJob?.cancel()
        compassJob?.cancel()
        compassManager.release()
    }
}
