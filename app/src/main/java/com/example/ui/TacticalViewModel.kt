package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppDatabase
import com.example.data.StationProfileEntity
import com.example.data.StationRepository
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

enum class ConverterInputFormat(val label: String) {
    MGRS_GR("MGRS / UTM"),
    BTM_GR("BTM (BD)"),
    DECIMAL_DD("Lat / Lon (DD)"),
    DMS("DMS")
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
    val decimalStr: String,
    val dmsStr: String,
    val utm: UtmCoordinate,
    val mgrs: MgrsCoordinate,
    val btm: BtmCoordinate,
    val isOutsideBangladesh: Boolean
)

data class TacticalUiState(
    val currentTab: TacticalTab = TacticalTab.LINK_PLANNER,
    val terminalA: TerminalUiState = TerminalUiState(),
    val terminalB: TerminalUiState = TerminalUiState(),
    val linkResult: LinkCalculationResult? = null,
    val locationFixState: LocationFixState = LocationFixState.Idle,
    val isTrackingGps: Boolean = false,
    val isSideASyncedWithGps: Boolean = false,
    val pendingGpsTarget: String? = null, // "A", "B", or null
    val customStationCallsign: String = "",
    val converterFormat: ConverterInputFormat = ConverterInputFormat.MGRS_GR,
    val converterZone: String = "46Q",
    val converterSquareId: String = "",
    val converterGridDigits: String = "",
    val converterRawInput: String = "",
    val converterResult: ConverterResultUi? = null,
    val converterError: String? = null,
    val compassReading: CompassReading = CompassReading(),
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
    private var compassJob: Job? = null
    private var lastAlignedBeepMs = 0L

    init {
        startCompassObserver()
    }

    fun selectTab(tab: TacticalTab) {
        _uiState.update { it.copy(currentTab = tab) }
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

    // ==================== Tab 2: GPS Location ====================

    fun hasLocationPermission(): Boolean = locationTracker.hasLocationPermission()

    fun requestGpsFix(assignToTerminal: String? = null) {
        _uiState.update { state ->
            var nextState = state.copy(
                pendingGpsTarget = assignToTerminal,
                isSideASyncedWithGps = if (assignToTerminal == "A") true else state.isSideASyncedWithGps
            )
            val existingFix = state.locationFixState as? LocationFixState.Fix
            if (existingFix != null) {
                val latLon = LatLon(existingFix.lat, existingFix.lon)
                if (assignToTerminal == "A" || nextState.isSideASyncedWithGps) {
                    nextState = nextState.copy(
                        terminalA = buildTerminalFromLatLon(nextState.terminalA.mode, latLon)
                    )
                    nextState = recalculateLink(nextState)
                } else if (assignToTerminal == "B") {
                    nextState = nextState.copy(
                        terminalB = buildTerminalFromLatLon(nextState.terminalB.mode, latLon)
                    )
                    nextState = recalculateLink(nextState)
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
                        if (state.isSideASyncedWithGps || state.pendingGpsTarget == "A") {
                            val updatedA = buildTerminalFromLatLon(nextState.terminalA.mode, latLon)
                            nextState = nextState.copy(
                                terminalA = updatedA,
                                pendingGpsTarget = if (state.pendingGpsTarget == "A") null else state.pendingGpsTarget
                            )
                            nextState = recalculateLink(nextState)
                        } else if (state.pendingGpsTarget == "B") {
                            val updatedB = buildTerminalFromLatLon(nextState.terminalB.mode, latLon)
                            nextState = nextState.copy(
                                terminalB = updatedB,
                                pendingGpsTarget = null
                            )
                            nextState = recalculateLink(nextState)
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
        val mgrs8 = GeodesyEngine.latLonToMgrs(fix.lat, fix.lon).formatted8
        val latStr = String.format(Locale.US, "%.6f", fix.lat)
        val lonStr = String.format(Locale.US, "%.6f", fix.lon)
        return "My Current Position: $label | GR: $mgrs8 | Lat/Lon: $latStr, $lonStr | Google Maps: https://maps.google.com/?q=$latStr,$lonStr"
    }

    // ==================== Tab 3: Converter ====================

    fun setConverterFormat(format: ConverterInputFormat) {
        _uiState.update { state ->
            val currentPt = state.converterResult?.latLon
            val updated = when (format) {
                ConverterInputFormat.MGRS_GR -> {
                    if (currentPt != null) {
                        val mgrs = GeodesyEngine.latLonToMgrs(currentPt.lat, currentPt.lon)
                        val parts = mgrs.formatted8.split(" ")
                        state.copy(
                            converterFormat = format,
                            converterZone = parts.getOrElse(0) { "46Q" },
                            converterSquareId = parts.getOrElse(1) { "" },
                            converterGridDigits = "${parts.getOrElse(2) { "" }} ${parts.getOrElse(3) { "" }}".trim(),
                            converterRawInput = mgrs.formatted8
                        )
                    } else {
                        state.copy(converterFormat = format, converterError = null)
                    }
                }
                ConverterInputFormat.BTM_GR -> {
                    val raw = currentPt?.let { GeodesyEngine.latLonToBtm(it.lat, it.lon).formatted10 } ?: ""
                    state.copy(converterFormat = format, converterRawInput = raw, converterError = null)
                }
                ConverterInputFormat.DECIMAL_DD -> {
                    val raw = currentPt?.let { String.format(Locale.US, "%.6f, %.6f", it.lat, it.lon) } ?: ""
                    state.copy(converterFormat = format, converterRawInput = raw, converterError = null)
                }
                ConverterInputFormat.DMS -> {
                    val raw = currentPt?.let { GeodesyEngine.formatDmsPair(it.lat, it.lon) } ?: ""
                    state.copy(converterFormat = format, converterRawInput = raw, converterError = null)
                }
            }
            recomputeConverter(updated)
        }
    }

    fun updateMgrsFields(zone: String? = null, squareId: String? = null, gridDigits: String? = null) {
        _uiState.update { state ->
            val next = state.copy(
                converterZone = zone ?: state.converterZone,
                converterSquareId = squareId ?: state.converterSquareId,
                converterGridDigits = gridDigits ?: state.converterGridDigits
            )
            recomputeConverter(next)
        }
    }

    fun updateConverterRawInput(raw: String) {
        _uiState.update { state ->
            recomputeConverter(state.copy(converterRawInput = raw))
        }
    }

    fun populateConverterFromGps() {
        val fix = _uiState.value.locationFixState as? LocationFixState.Fix ?: return
        val latLon = LatLon(fix.lat, fix.lon)
        _uiState.update { state ->
            val mgrs = GeodesyEngine.latLonToMgrs(latLon.lat, latLon.lon)
            val parts = mgrs.formatted8.split(" ")
            val next = when (state.converterFormat) {
                ConverterInputFormat.MGRS_GR -> state.copy(
                    converterZone = parts.getOrElse(0) { "46Q" },
                    converterSquareId = parts.getOrElse(1) { "" },
                    converterGridDigits = "${parts.getOrElse(2) { "" }} ${parts.getOrElse(3) { "" }}".trim(),
                    converterRawInput = mgrs.formatted8
                )
                ConverterInputFormat.BTM_GR -> state.copy(
                    converterRawInput = GeodesyEngine.latLonToBtm(latLon.lat, latLon.lon).formatted10
                )
                ConverterInputFormat.DECIMAL_DD -> state.copy(
                    converterRawInput = String.format(Locale.US, "%.6f, %.6f", latLon.lat, latLon.lon)
                )
                ConverterInputFormat.DMS -> state.copy(
                    converterRawInput = GeodesyEngine.formatDmsPair(latLon.lat, latLon.lon)
                )
            }
            recomputeConverter(next)
        }
    }

    private fun recomputeConverter(state: TacticalUiState): TacticalUiState {
        val parsed: LatLon?
        val errMsg: String?

        when (state.converterFormat) {
            ConverterInputFormat.MGRS_GR -> {
                val combined = "${state.converterZone} ${state.converterSquareId} ${state.converterGridDigits}".trim()
                if (state.converterSquareId.isBlank() && state.converterGridDigits.isBlank()) {
                    return state.copy(converterResult = null, converterError = null)
                }
                parsed = GeodesyEngine.mgrsToLatLon(combined)
                errMsg = if (parsed == null) "Invalid MGRS. Example: Zone 46Q, Square BM, Grid 3648 3466" else null
            }
            ConverterInputFormat.BTM_GR -> {
                if (state.converterRawInput.isBlank()) {
                    return state.copy(converterResult = null, converterError = null)
                }
                parsed = GeodesyEngine.btmToLatLon(state.converterRawInput)
                errMsg = if (parsed == null) "Invalid BTM. Example: E 542031 N 633452 or BTM-56 4203 3345" else null
            }
            ConverterInputFormat.DECIMAL_DD -> {
                if (state.converterRawInput.isBlank()) {
                    return state.copy(converterResult = null, converterError = null)
                }
                parsed = GeodesyEngine.parseDecimalPair(state.converterRawInput)
                errMsg = if (parsed == null) "Invalid Decimal. Example: 23.810331, 90.412518" else null
            }
            ConverterInputFormat.DMS -> {
                if (state.converterRawInput.isBlank()) {
                    return state.copy(converterResult = null, converterError = null)
                }
                parsed = GeodesyEngine.parseDms(state.converterRawInput)
                errMsg = if (parsed == null) "Invalid DMS. Example: 23°48'37.2\"N, 90°24'45.1\"E" else null
            }
        }

        if (parsed == null) {
            return state.copy(converterResult = null, converterError = errMsg)
        }

        val result = ConverterResultUi(
            latLon = parsed,
            decimalStr = String.format(Locale.US, "%.6f, %.6f", parsed.lat, parsed.lon),
            dmsStr = GeodesyEngine.formatDmsPair(parsed.lat, parsed.lon),
            utm = GeodesyEngine.latLonToUtm(parsed.lat, parsed.lon),
            mgrs = GeodesyEngine.latLonToMgrs(parsed.lat, parsed.lon),
            btm = GeodesyEngine.latLonToBtm(parsed.lat, parsed.lon),
            isOutsideBangladesh = !BangladeshBounds.isWithinBangladesh(parsed.lat, parsed.lon)
        )
        return state.copy(converterResult = result, converterError = null)
    }

    // ==================== Tab 4: Compass & Spirit Level ====================

    private fun startCompassObserver() {
        compassJob?.cancel()
        compassJob = viewModelScope.launch {
            compassManager.observeCompass().collect { reading ->
                var shouldTriggerFeedback = false
                var soundEnabled = true

                _uiState.update { state ->
                    val target = state.lockedTargetBearingDeg
                    val aligned = if (target != null && reading.hasHardwareCompass) {
                        abs(CompassSensorManager.shortestAngleDiff(reading.azimuthDeg.toDouble(), target)) <= 2.5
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

                    state.copy(
                        compassReading = reading,
                        isTargetAligned = aligned
                    )
                }

                if (shouldTriggerFeedback) {
                    compassManager.triggerTargetLockFeedback(soundEnabled)
                }
            }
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
        compassJob?.cancel()
        compassManager.release()
    }
}
