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
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

enum class CompassAccuracyStatus(val label: String, val needsCalibration: Boolean) {
    HIGH("HIGH PRECISION", false),
    MEDIUM("MEDIUM PRECISION", false),
    LOW("LOW ACCURACY — CALIBRATE", true),
    UNRELIABLE("INTERFERENCE DETECTED — WAVE FIGURE-8", true),
    UNAVAILABLE("COMPASS SENSOR UNAVAILABLE", true)
}

data class CompassReading(
    val azimuthDeg: Float = 0f,
    val pitchDeg: Float = 0f,
    val rollDeg: Float = 0f,
    val magneticFieldMicroTesla: Float = 0f,
    val accuracyStatus: CompassAccuracyStatus = CompassAccuracyStatus.HIGH,
    val hasHardwareCompass: Boolean = true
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
        val accelSensor = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val magSensor = sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)

        if (rotationSensor == null && (accelSensor == null || magSensor == null)) {
            trySend(CompassReading(hasHardwareCompass = false, accuracyStatus = CompassAccuracyStatus.UNAVAILABLE))
            close()
            return@callbackFlow
        }

        val gravity = FloatArray(3)
        val geomagnetic = FloatArray(3)
        var hasGravity = false
        var hasMag = false

        val rotMatrix = FloatArray(9)
        val orientation = FloatArray(3)

        var sinSmooth = 0.0
        var cosSmooth = 1.0
        var hasInitialAzimuth = false
        var smoothPitch = 0f
        var smoothRoll = 0f
        var magMicroTesla = 45f
        var currentStatus = CompassAccuracyStatus.HIGH

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                when (event.sensor.type) {
                    Sensor.TYPE_ROTATION_VECTOR -> {
                        SensorManager.getRotationMatrixFromVector(rotMatrix, event.values)
                        SensorManager.getOrientation(rotMatrix, orientation)
                        val rawAzimuthRad = orientation[0].toDouble()
                        val rawPitchDeg = Math.toDegrees(orientation[1].toDouble()).toFloat()
                        val rawRollDeg = Math.toDegrees(orientation[2].toDouble()).toFloat()

                        val alpha = 0.18
                        if (!hasInitialAzimuth) {
                            sinSmooth = sin(rawAzimuthRad)
                            cosSmooth = cos(rawAzimuthRad)
                            smoothPitch = rawPitchDeg
                            smoothRoll = rawRollDeg
                            hasInitialAzimuth = true
                        } else {
                            sinSmooth = sinSmooth * (1.0 - alpha) + sin(rawAzimuthRad) * alpha
                            cosSmooth = cosSmooth * (1.0 - alpha) + cos(rawAzimuthRad) * alpha
                            smoothPitch = smoothPitch * 0.82f + rawPitchDeg * 0.18f
                            smoothRoll = smoothRoll * 0.82f + rawRollDeg * 0.18f
                        }
                        val azDeg = ((Math.toDegrees(atan2(sinSmooth, cosSmooth)) + 360.0) % 360.0).toFloat()
                        trySend(
                            CompassReading(
                                azimuthDeg = azDeg,
                                pitchDeg = smoothPitch,
                                rollDeg = smoothRoll,
                                magneticFieldMicroTesla = magMicroTesla,
                                accuracyStatus = currentStatus,
                                hasHardwareCompass = true
                            )
                        )
                    }
                    Sensor.TYPE_ACCELEROMETER -> {
                        val a = 0.15f
                        for (i in 0..2) {
                            gravity[i] = if (hasGravity) gravity[i] * (1f - a) + event.values[i] * a else event.values[i]
                        }
                        hasGravity = true
                        if (rotationSensor == null && hasMag) {
                            emitFromAccelMag()
                        } else if (rotationSensor != null) {
                            // Also compute cleaner tilt angles from gravity if needed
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
                        magMicroTesla = sqrt(
                            event.values[0] * event.values[0] +
                                event.values[1] * event.values[1] +
                                event.values[2] * event.values[2]
                        )
                        if (rotationSensor == null && hasGravity) {
                            emitFromAccelMag()
                        }
                    }
                }
            }

            private fun emitFromAccelMag() {
                if (SensorManager.getRotationMatrix(rotMatrix, null, gravity, geomagnetic)) {
                    SensorManager.getOrientation(rotMatrix, orientation)
                    val rawAzimuthRad = orientation[0].toDouble()
                    val rawPitchDeg = Math.toDegrees(orientation[1].toDouble()).toFloat()
                    val rawRollDeg = Math.toDegrees(orientation[2].toDouble()).toFloat()
                    val alpha = 0.18
                    if (!hasInitialAzimuth) {
                        sinSmooth = sin(rawAzimuthRad)
                        cosSmooth = cos(rawAzimuthRad)
                        smoothPitch = rawPitchDeg
                        smoothRoll = rawRollDeg
                        hasInitialAzimuth = true
                    } else {
                        sinSmooth = sinSmooth * (1.0 - alpha) + sin(rawAzimuthRad) * alpha
                        cosSmooth = cosSmooth * (1.0 - alpha) + cos(rawAzimuthRad) * alpha
                        smoothPitch = smoothPitch * 0.82f + rawPitchDeg * 0.18f
                        smoothRoll = smoothRoll * 0.82f + rawRollDeg * 0.18f
                    }
                    val azDeg = ((Math.toDegrees(atan2(sinSmooth, cosSmooth)) + 360.0) % 360.0).toFloat()
                    trySend(
                        CompassReading(
                            azimuthDeg = azDeg,
                            pitchDeg = smoothPitch,
                            rollDeg = smoothRoll,
                            magneticFieldMicroTesla = magMicroTesla,
                            accuracyStatus = currentStatus,
                            hasHardwareCompass = true
                        )
                    )
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
                if (sensor?.type == Sensor.TYPE_MAGNETIC_FIELD || sensor?.type == Sensor.TYPE_ROTATION_VECTOR) {
                    currentStatus = when (accuracy) {
                        SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> CompassAccuracyStatus.HIGH
                        SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> CompassAccuracyStatus.MEDIUM
                        SensorManager.SENSOR_STATUS_ACCURACY_LOW -> CompassAccuracyStatus.LOW
                        else -> CompassAccuracyStatus.UNRELIABLE
                    }
                }
            }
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
        fun shortestAngleDiff(currentDeg: Double, targetDeg: Double): Double {
            var diff = (targetDeg - currentDeg + 540.0) % 360.0 - 180.0
            if (diff < -180.0) diff += 360.0
            return diff
        }
    }
}
