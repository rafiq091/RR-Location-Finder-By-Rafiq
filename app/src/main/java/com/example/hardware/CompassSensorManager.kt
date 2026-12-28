package com.example.hardware

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

enum class CompassAccuracyStatus(val label: String, val needsCalibration: Boolean) {
    HIGH("HIGH PRECISION", false),
    MEDIUM("MEDIUM PRECISION", false),
    LOW("LOW ACCURACY — CALIBRATE", true),
    UNRELIABLE("INTERFERENCE DETECTED — GYRO HOLD", true),
    UNAVAILABLE("COMPASS SENSOR UNAVAILABLE", true)
}

enum class CompassSource(val badge: String) {
    MAG("MAGNETIC"),
    GYRO_HOLD("GYRO HOLD"),
    GYRO("GYRO IRON-SAFE"),
    GPS("GPS COURSE")
}

data class CompassReading(
    val azimuthDeg: Float = 0f,
    val pitchDeg: Float = 0f,
    val rollDeg: Float = 0f,
    val magneticFieldMicroTesla: Float = 0f,
    val accuracyStatus: CompassAccuracyStatus = CompassAccuracyStatus.HIGH,
    val hasHardwareCompass: Boolean = true,
    val magneticInterference: Boolean = false,
    val hasGyroStabilizer: Boolean = false,
    val activeSource: CompassSource = CompassSource.MAG,
    val rawMagneticAzimuthDeg: Float = 0f,
    val rawGyroYawDeg: Float = 0f
)

class CompassSensorManager(private val context: Context) {

    private val audioExecutor = Executors.newSingleThreadExecutor()
    private val toneLock = Any()
    private var toneGenerator: ToneGenerator? = null

    fun observeCompass(): Flow<CompassReading> = callbackFlow {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        if (sm == null) {
            trySend(CompassReading(hasHardwareCompass = false, accuracyStatus = CompassAccuracyStatus.UNAVAILABLE))
            close()
            return@callbackFlow
        }

        val rotationSensor = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val gameRotationSensor = sm.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
        val gyroSensor = if (gameRotationSensor == null) sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE) else null
        val accelSensor = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val magSensor = sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)

        val hasGyroStabilizer = gameRotationSensor != null || gyroSensor != null
        val hasMagCompass = rotationSensor != null || (accelSensor != null && magSensor != null)

        if (!hasMagCompass && !hasGyroStabilizer) {
            trySend(CompassReading(hasHardwareCompass = false, accuracyStatus = CompassAccuracyStatus.UNAVAILABLE))
            close()
            return@callbackFlow
        }

        val gravity = FloatArray(3)
        val geomagnetic = FloatArray(3)
        var hasGravity = false
        var hasMag = false

        val rotMatrix = FloatArray(9)
        val gameRotMatrix = FloatArray(9)
        val orientation = FloatArray(3)

        // Smoothed magnetic azimuth
        var magSin = 0.0
        var magCos = 1.0
        var hasMagAzimuth = false
        var rawMagAzDeg = 0f

        // Magnet-free gyro yaw (immune to iron/steel/cars)
        var hasGyroYaw = false
        var rawGyroYawDeg = 0f
        var lastGyroTimestampNs = 0L
        var gyroToMagOffsetDeg = 0.0
        var hasOffsetLock = false

        // Tilt angles for corner bubble level
        var smoothPitch = 0f
        var smoothRoll = 0f

        // Magnetic interference detector
        var magMicroTesla = 0f
        var smoothMagMicroTesla = 0f
        var sensorAccuracyStatus = CompassAccuracyStatus.HIGH
        var interferenceActive = false
        var lastDisturbanceMs = 0L
        var cleanSinceMs = 0L

        fun updateInterference(rawMagUt: Float) {
            val nowMs = System.currentTimeMillis()
            val prevMag = smoothMagMicroTesla
            magMicroTesla = rawMagUt
            smoothMagMicroTesla = if (prevMag == 0f) rawMagUt else prevMag * 0.85f + rawMagUt * 0.15f

            val outOfEarthRange = rawMagUt < MIN_NORMAL_FIELD_UT || rawMagUt > MAX_NORMAL_FIELD_UT
            val suddenSpike = prevMag > 0f && abs(rawMagUt - prevMag) > SPIKE_THRESHOLD_UT
            val badSensorAccuracy = sensorAccuracyStatus == CompassAccuracyStatus.LOW ||
                sensorAccuracyStatus == CompassAccuracyStatus.UNRELIABLE

            if (outOfEarthRange || suddenSpike || badSensorAccuracy) {
                interferenceActive = true
                lastDisturbanceMs = nowMs
                cleanSinceMs = 0L
            } else if (interferenceActive) {
                if (cleanSinceMs == 0L) cleanSinceMs = nowMs
                // Require 2s of steady clean field before returning from Gyro Hold to magnetic lock
                if (nowMs - cleanSinceMs >= CLEAN_RECOVERY_MS && nowMs - lastDisturbanceMs >= CLEAN_RECOVERY_MS) {
                    interferenceActive = false
                }
            }
        }

        fun updateOffsetCalibration() {
            if (!hasMagAzimuth || !hasGyroYaw || interferenceActive) return
            val measuredOffset = wrap360(rawMagAzDeg.toDouble() - rawGyroYawDeg.toDouble())
            if (!hasOffsetLock) {
                gyroToMagOffsetDeg = measuredOffset
                hasOffsetLock = true
            } else {
                val delta = shortestAngleDiff(gyroToMagOffsetDeg, measuredOffset)
                // Blend slowly so brief magnetic bumps inside metal never drag the heading off-course
                gyroToMagOffsetDeg = wrap360(gyroToMagOffsetDeg + delta * 0.04)
            }
        }

        fun emitReading() {
            val useGyroHold = hasGyroStabilizer && hasGyroYaw && (
                !hasMagCompass || (interferenceActive && hasOffsetLock)
                )
            val effectiveAz = when {
                useGyroHold -> wrap360(rawGyroYawDeg.toDouble() + gyroToMagOffsetDeg).toFloat()
                hasMagAzimuth -> rawMagAzDeg
                hasGyroYaw -> wrap360(rawGyroYawDeg.toDouble() + gyroToMagOffsetDeg).toFloat()
                else -> 0f
            }
            val source = when {
                !hasMagCompass -> CompassSource.GYRO
                useGyroHold -> CompassSource.GYRO_HOLD
                else -> CompassSource.MAG
            }
            val status = when {
                !hasMagCompass && hasGyroStabilizer -> CompassAccuracyStatus.MEDIUM
                interferenceActive -> CompassAccuracyStatus.UNRELIABLE
                else -> sensorAccuracyStatus
            }

            trySend(
                CompassReading(
                    azimuthDeg = effectiveAz,
                    pitchDeg = smoothPitch,
                    rollDeg = smoothRoll,
                    magneticFieldMicroTesla = magMicroTesla,
                    accuracyStatus = status,
                    hasHardwareCompass = hasMagCompass || hasGyroStabilizer,
                    magneticInterference = interferenceActive,
                    hasGyroStabilizer = hasGyroStabilizer,
                    activeSource = source,
                    rawMagneticAzimuthDeg = rawMagAzDeg,
                    rawGyroYawDeg = rawGyroYawDeg
                )
            )
        }

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                when (event.sensor.type) {
                    Sensor.TYPE_GAME_ROTATION_VECTOR -> {
                        SensorManager.getRotationMatrixFromVector(gameRotMatrix, event.values)
                        SensorManager.getOrientation(gameRotMatrix, orientation)
                        val yawDeg = wrap360(Math.toDegrees(orientation[0].toDouble())).toFloat()
                        rawGyroYawDeg = yawDeg
                        hasGyroYaw = true
                        updateOffsetCalibration()
                        // Drive smooth high-rate updates while holding heading in iron/vehicles
                        if (!hasMagCompass || interferenceActive) {
                            emitReading()
                        }
                    }
                    Sensor.TYPE_GYROSCOPE -> {
                        if (lastGyroTimestampNs != 0L) {
                            val dt = (event.timestamp - lastGyroTimestampNs) * 1e-9
                            if (dt in 0.0..0.2) {
                                // Android Z-axis rotation is CCW-positive; compass azimuth is CW-positive
                                val deltaAzDeg = -Math.toDegrees(event.values[2].toDouble() * dt)
                                rawGyroYawDeg = wrap360(rawGyroYawDeg.toDouble() + deltaAzDeg).toFloat()
                                hasGyroYaw = true
                                updateOffsetCalibration()
                                if (!hasMagCompass || interferenceActive) {
                                    emitReading()
                                }
                            }
                        }
                        lastGyroTimestampNs = event.timestamp
                    }
                    Sensor.TYPE_ROTATION_VECTOR -> {
                        SensorManager.getRotationMatrixFromVector(rotMatrix, event.values)
                        SensorManager.getOrientation(rotMatrix, orientation)
                        val rawAzRad = orientation[0].toDouble()
                        val rawPitchDeg = Math.toDegrees(orientation[1].toDouble()).toFloat()
                        val rawRollDeg = Math.toDegrees(orientation[2].toDouble()).toFloat()

                        val alpha = 0.18
                        if (!hasMagAzimuth) {
                            magSin = sin(rawAzRad)
                            magCos = cos(rawAzRad)
                            smoothPitch = rawPitchDeg
                            smoothRoll = rawRollDeg
                            hasMagAzimuth = true
                        } else {
                            magSin = magSin * (1.0 - alpha) + sin(rawAzRad) * alpha
                            magCos = magCos * (1.0 - alpha) + cos(rawAzRad) * alpha
                            smoothPitch = smoothPitch * 0.82f + rawPitchDeg * 0.18f
                            smoothRoll = smoothRoll * 0.82f + rawRollDeg * 0.18f
                        }
                        rawMagAzDeg = wrap360(Math.toDegrees(atan2(magSin, magCos))).toFloat()
                        updateOffsetCalibration()
                        emitReading()
                    }
                    Sensor.TYPE_ACCELEROMETER -> {
                        val a = 0.15f
                        for (i in 0..2) {
                            gravity[i] = if (hasGravity) gravity[i] * (1f - a) + event.values[i] * a else event.values[i]
                        }
                        hasGravity = true
                        if (rotationSensor == null && hasMag) {
                            computeFromAccelMag()
                        } else if (rotationSensor != null || gameRotationSensor != null) {
                            val norm = sqrt(gravity[0] * gravity[0] + gravity[1] * gravity[1] + gravity[2] * gravity[2]).coerceAtLeast(0.01f)
                            val gx = gravity[0] / norm
                            val gy = gravity[1] / norm
                            val gz = gravity[2] / norm
                            smoothPitch = Math.toDegrees(atan2(gy.toDouble(), gz.toDouble())).toFloat()
                            smoothRoll = Math.toDegrees(atan2(-gx.toDouble(), sqrt((gy * gy + gz * gz).toDouble()))).toFloat()
                        }
                    }
                    Sensor.TYPE_MAGNETIC_FIELD -> {
                        val a = 0.2f
                        for (i in 0..2) {
                            geomagnetic[i] = if (hasMag) geomagnetic[i] * (1f - a) + event.values[i] * a else event.values[i]
                        }
                        hasMag = true
                        val fieldUt = sqrt(
                            event.values[0] * event.values[0] +
                                event.values[1] * event.values[1] +
                                event.values[2] * event.values[2]
                        )
                        updateInterference(fieldUt)
                        if (rotationSensor == null && hasGravity) {
                            computeFromAccelMag()
                        }
                    }
                }
            }

            private fun computeFromAccelMag() {
                if (SensorManager.getRotationMatrix(rotMatrix, null, gravity, geomagnetic)) {
                    SensorManager.getOrientation(rotMatrix, orientation)
                    val rawAzRad = orientation[0].toDouble()
                    val rawPitchDeg = Math.toDegrees(orientation[1].toDouble()).toFloat()
                    val rawRollDeg = Math.toDegrees(orientation[2].toDouble()).toFloat()
                    val alpha = 0.18
                    if (!hasMagAzimuth) {
                        magSin = sin(rawAzRad)
                        magCos = cos(rawAzRad)
                        smoothPitch = rawPitchDeg
                        smoothRoll = rawRollDeg
                        hasMagAzimuth = true
                    } else {
                        magSin = magSin * (1.0 - alpha) + sin(rawAzRad) * alpha
                        magCos = magCos * (1.0 - alpha) + cos(rawAzRad) * alpha
                        smoothPitch = smoothPitch * 0.82f + rawPitchDeg * 0.18f
                        smoothRoll = smoothRoll * 0.82f + rawRollDeg * 0.18f
                    }
                    rawMagAzDeg = wrap360(Math.toDegrees(atan2(magSin, magCos))).toFloat()
                    updateOffsetCalibration()
                    emitReading()
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
                if (sensor?.type == Sensor.TYPE_MAGNETIC_FIELD || sensor?.type == Sensor.TYPE_ROTATION_VECTOR) {
                    sensorAccuracyStatus = when (accuracy) {
                        SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> CompassAccuracyStatus.HIGH
                        SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> CompassAccuracyStatus.MEDIUM
                        SensorManager.SENSOR_STATUS_ACCURACY_LOW -> CompassAccuracyStatus.LOW
                        else -> CompassAccuracyStatus.UNRELIABLE
                    }
                    if (sensorAccuracyStatus == CompassAccuracyStatus.UNRELIABLE) {
                        interferenceActive = true
                        lastDisturbanceMs = System.currentTimeMillis()
                        cleanSinceMs = 0L
                    }
                }
            }
        }

        if (gameRotationSensor != null) {
            sm.registerListener(listener, gameRotationSensor, SensorManager.SENSOR_DELAY_GAME)
        } else if (gyroSensor != null) {
            sm.registerListener(listener, gyroSensor, SensorManager.SENSOR_DELAY_GAME)
        }
        if (rotationSensor != null) {
            sm.registerListener(listener, rotationSensor, SensorManager.SENSOR_DELAY_GAME)
        }
        if (accelSensor != null) {
            sm.registerListener(listener, accelSensor, SensorManager.SENSOR_DELAY_GAME)
        }
        if (magSensor != null) {
            sm.registerListener(listener, magSensor, SensorManager.SENSOR_DELAY_GAME)
        }

        awaitClose {
            sm.unregisterListener(listener)
        }
    }

    fun triggerTargetLockFeedback(playSound: Boolean) {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator != null && vibrator.hasVibrator()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createOneShot(45L, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(45L)
                }
            }
        }
        if (playSound) {
            runCatching {
                audioExecutor.execute {
                    runCatching {
                        synchronized(toneLock) {
                            if (toneGenerator == null) {
                                toneGenerator = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 75)
                            }
                            toneGenerator?.startTone(ToneGenerator.TONE_PROP_BEEP, 90)
                        }
                    }
                }
            }
        }
    }

    fun release() {
        runCatching {
            audioExecutor.execute {
                synchronized(toneLock) {
                    runCatching { toneGenerator?.release() }
                    toneGenerator = null
                }
            }
            audioExecutor.shutdown()
        }
    }

    companion object {
        // Earth's normal total geomagnetic field ranges ~25–65 µT globally (~40–50 µT in Bangladesh)
        private const val MIN_NORMAL_FIELD_UT = 22f
        private const val MAX_NORMAL_FIELD_UT = 65f
        private const val SPIKE_THRESHOLD_UT = 7.5f
        private const val CLEAN_RECOVERY_MS = 2000L

        fun wrap360(deg: Double): Double {
            val m = deg % 360.0
            return if (m < 0.0) m + 360.0 else m
        }

        fun shortestAngleDiff(currentDeg: Double, targetDeg: Double): Double {
            var diff = (targetDeg - currentDeg + 540.0) % 360.0 - 180.0
            if (diff < -180.0) diff += 360.0
            return diff
        }
    }
}
