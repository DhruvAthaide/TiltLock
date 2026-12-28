package com.dhruvathaide.tiltlock.data

import android.content.Context
import androidx.lifecycle.LiveData

/** Turns device movement into discrete moves. */
interface TiltSource {
    val tiltEvent: LiveData<TiltDirection>

    /** Rotation about x and y in degrees to show on screen as feedback for the movement. */
    val parallax: LiveData<Pair<Float, Float>>

    val isAvailable: Boolean

    fun start()

    fun stop()
}

/** A gesture only replays on the kind of detector that recorded it. */
fun tiltSourceFor(context: Context, format: GestureFormat): TiltSource = when (format) {
    GestureFormat.GYRO_RATE -> TiltSensorManager(context)
    GestureFormat.ORIENTATION -> OrientationTiltSource(context)
}
