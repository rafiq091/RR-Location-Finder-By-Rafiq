package com.example.hardware

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.os.CancellationSignal
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

sealed class LocationFixState {
    data object Idle : LocationFixState()
    data object Acquiring : LocationFixState()
    data object PermissionRequired : LocationFixState()
    data object GpsDisabled : LocationFixState()
    data class Fix(
        val lat: Double,
        val lon: Double,
        val accuracyMeters: Float?,
        val altitudeMeters: Double?,
        val provider: String,
        val timestampMillis: Long,
        val speedMps: Float? = null,
        val bearingDeg: Float? = null
    ) : LocationFixState()
    data class Error(val message: String) : LocationFixState()
}

class LocationTracker(private val context: Context) {

    fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    fun isLocationEnabled(): Boolean {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return false
        return LocationManagerCompat.isLocationEnabled(lm)
    }

    private fun isPlayServicesAvailable(): Boolean {
        return runCatching {
            GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS
        }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    fun observeLocationFixes(): Flow<LocationFixState> = callbackFlow {
        if (!hasLocationPermission()) {
            trySend(LocationFixState.PermissionRequired)
            close()
            return@callbackFlow
        }

        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        if (lm == null) {
            trySend(LocationFixState.Error("Location service unavailable on this device"))
            close()
            return@callbackFlow
        }

        if (!isLocationEnabled()) {
            trySend(LocationFixState.GpsDisabled)
            close()
            return@callbackFlow
        }

        trySend(LocationFixState.Acquiring)

        var currentBest: Location? = null
        val cts = CancellationTokenSource()
        val lmCancellation = CancellationSignal()

        var fusedCallback: LocationCallback? = null
        val fusedClient = if (isPlayServicesAvailable()) {
            runCatching { LocationServices.getFusedLocationProviderClient(context) }.getOrNull()
        } else {
            null
        }

        if (fusedClient != null) {
            // Request an immediate high-accuracy fix (same engine as Google Maps)
            runCatching {
                fusedClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.token)
                    .addOnSuccessListener { loc ->
                        if (loc != null) {
                            currentBest = chooseBetterLocation(loc, currentBest)
                            trySend((currentBest ?: loc).toFixState("fused"))
                        }
                    }
            }

            val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1500L)
                .setMinUpdateIntervalMillis(800L)
                .setWaitForAccurateLocation(false)
                .build()

            val cb = object : LocationCallback() {
                override fun onLocationResult(result: LocationResult) {
                    val loc = result.lastLocation ?: return
                    currentBest = chooseBetterLocation(loc, currentBest)
                    trySend((currentBest ?: loc).toFixState("fused"))
                }
            }
            fusedCallback = cb
            runCatching {
                fusedClient.requestLocationUpdates(req, cb, Looper.getMainLooper())
            }
        }

        // Also run native Android LocationManager (works 100% offline without Google Play Services)
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                currentBest = chooseBetterLocation(location, currentBest)
                val emitLoc = if (location.provider == LocationManager.GPS_PROVIDER) location else (currentBest ?: location)
                trySend(emitLoc.toFixState(emitLoc.provider ?: "gps"))
            }

            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}

            override fun onProviderDisabled(provider: String) {
                if (!isLocationEnabled()) {
                    trySend(LocationFixState.GpsDisabled)
                }
            }

            override fun onProviderEnabled(provider: String) {}
        }

        val activeProviders = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                runCatching { lm.isProviderEnabled(LocationManager.FUSED_PROVIDER) }.getOrDefault(false)
            ) {
                add(LocationManager.FUSED_PROVIDER)
            }
            if (runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)) {
                add(LocationManager.GPS_PROVIDER)
            }
            if (runCatching { lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false)) {
                add(LocationManager.NETWORK_PROVIDER)
            }
        }

        if (activeProviders.isNotEmpty()) {
            // Check recent cached locations (only if <= 2 minutes old so stale mock/old fixes don't stick)
            val nowMs = System.currentTimeMillis()
            activeProviders.forEach { p ->
                val last = runCatching { lm.getLastKnownLocation(p) }.getOrNull()
                if (last != null && (nowMs - last.time) <= 120_000L) {
                    currentBest = chooseBetterLocation(last, currentBest)
                }
            }
            currentBest?.let { trySend(it.toFixState(it.provider ?: "gps")) }

            runCatching {
                LocationManagerCompat.getCurrentLocation(
                    lm,
                    activeProviders.first(),
                    lmCancellation,
                    ContextCompat.getMainExecutor(context)
                ) { loc ->
                    if (loc != null) {
                        currentBest = chooseBetterLocation(loc, currentBest)
                        trySend((currentBest ?: loc).toFixState(loc.provider ?: "gps"))
                    }
                }
            }

            activeProviders.forEach { provider ->
                runCatching {
                    lm.requestLocationUpdates(provider, 1000L, 0f, listener, Looper.getMainLooper())
                }
            }
        }

        awaitClose {
            cts.cancel()
            lmCancellation.cancel()
            fusedCallback?.let { cb ->
                runCatching { fusedClient?.removeLocationUpdates(cb) }
            }
            runCatching { lm.removeUpdates(listener) }
        }
    }

    private fun Location.toFixState(defaultProvider: String): LocationFixState.Fix = LocationFixState.Fix(
        lat = latitude,
        lon = longitude,
        accuracyMeters = if (hasAccuracy()) accuracy else null,
        altitudeMeters = if (hasAltitude()) altitude else null,
        provider = provider ?: defaultProvider,
        timestampMillis = time,
        speedMps = if (hasSpeed()) speed else null,
        bearingDeg = if (hasBearing()) bearing else null
    )

    private fun chooseBetterLocation(newLoc: Location?, currentBest: Location?): Location? {
        if (newLoc == null) return currentBest
        if (currentBest == null) return newLoc
        val timeDelta = newLoc.time - currentBest.time
        val isMuchNewer = timeDelta > 30_000L
        val isMuchOlder = timeDelta < -30_000L
        if (isMuchNewer) return newLoc
        if (isMuchOlder) return currentBest
        val accDelta = (newLoc.accuracy - currentBest.accuracy).toInt()
        val isMoreAccurate = accDelta < 0
        val isSignificantlyLessAccurate = accDelta > 50
        return when {
            isMoreAccurate -> newLoc
            timeDelta > 0 && !isSignificantlyLessAccurate -> newLoc
            else -> currentBest
        }
    }
}
