package com.dhruvathaide.tiltlock.data

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData

/** How far the card leans for each degree the device is tilted. */
private const val PARALLAX_PER_DEGREE: Float = 0.3f
private const val NANOS_PER_MILLI: Long = 1_000_000L

/** Connector for the game rotation vector sensor, which fuses gyroscope and accelerometer. */
class OrientationTiltSource(context: Context) : TiltSource, SensorEventListener {

    private val sensorManager: SensorManager =
        context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val sensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
    private val settings: SettingsRepository = SettingsRepository(context)
    private var state: DetectorState = INITIAL_DETECTOR_STATE

    private val _tiltEvent: MutableLiveData<TiltDirection> = MutableLiveData()
    override val tiltEvent: LiveData<TiltDirection> = _tiltEvent

    private val _parallax: MutableLiveData<Pair<Float, Float>> = MutableLiveData()
    override val parallax: LiveData<Pair<Float, Float>> = _parallax

    override val isAvailable: Boolean = sensor != null

    override fun start() {
        state = INITIAL_DETECTOR_STATE
        sensor?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
    }

    override fun stop() {
        sensorManager.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent) {
        val values = FloatArray(4)
        SensorManager.getQuaternionFromVector(values, event.values)
        val sample = Quaternion(values[0], values[1], values[2], values[3])
        val timestampMs = event.timestamp / NANOS_PER_MILLI
        val step = detectTilt(state, sample, timestampMs, settings.sensitivity)
        state = step.state
        step.direction?.let { _tiltEvent.value = it }

        state.baseline?.let { baseline ->
            val rotation = rotationSince(baseline, sample)
            _parallax.value = Pair(
                rotation.aboutXDeg * PARALLAX_PER_DEGREE,
                rotation.aboutYDeg * PARALLAX_PER_DEGREE
            )
        }
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
}
