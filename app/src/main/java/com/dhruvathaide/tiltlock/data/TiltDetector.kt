package com.dhruvathaide.tiltlock.data

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sqrt

/** Angle away from the resting pose that counts as a move, at sensitivity 1. */
private const val TRIGGER_DEG: Float = 25f

/** Angle the device must come back within before the next move, at sensitivity 1. */
private const val REARM_DEG: Float = 10f
private const val MIN_REARM_DEG: Float = 8f

/** Drift below which the device counts as held still. */
private const val STILL_DEG: Float = 3f

/** Stillness needed to take the first resting pose. */
private const val SETTLE_MS: Long = 300L

/** Stillness after which the resting pose follows the way the device is now held. */
private const val REST_MS: Long = 600L

/** A tilt held this long becomes the new resting pose, so an odd grip cannot get stuck. */
private const val HELD_MS: Long = 4_000L

data class Quaternion(val w: Float, val x: Float, val y: Float, val z: Float)

/** Signed rotation away from a pose, with the same axis signs as the gyroscope. */
data class DeviceRotation(val aboutXDeg: Float, val aboutYDeg: Float) {
    val strongestDeg: Float get() = maxOf(abs(aboutXDeg), abs(aboutYDeg))
}

/**
 * [baseline] is the resting pose moves are measured from, and [armed] whether the next tilt
 * counts. The device has stayed close to [anchor] since [anchorSinceMs].
 */
data class DetectorState(
    val baseline: Quaternion?,
    val armed: Boolean,
    val anchor: Quaternion?,
    val anchorSinceMs: Long
)

data class DetectorStep(val state: DetectorState, val direction: TiltDirection?)

val INITIAL_DETECTOR_STATE: DetectorState =
    DetectorState(baseline = null, armed = true, anchor = null, anchorSinceMs = 0L)

fun rotationSince(baseline: Quaternion, current: Quaternion): DeviceRotation {
    val w = baseline.w * current.w + baseline.x * current.x + baseline.y * current.y + baseline.z * current.z
    val x = baseline.w * current.x - baseline.x * current.w - baseline.y * current.z + baseline.z * current.y
    val y = baseline.w * current.y + baseline.x * current.z - baseline.y * current.w - baseline.z * current.x
    val z = baseline.w * current.z - baseline.x * current.y + baseline.y * current.x - baseline.z * current.w
    val sign = if (w < 0f) -1f else 1f
    val norm = sqrt(x * x + y * y + z * z)
    val scale = if (norm < 1e-6f) 2f * sign else sign * 2f * atan2(norm, abs(w)) / norm
    return DeviceRotation(
        aboutXDeg = Math.toDegrees((x * scale).toDouble()).toFloat(),
        aboutYDeg = Math.toDegrees((y * scale).toDouble()).toFloat()
    )
}

/**
 * Emits one move when the device leaves the resting pose and nothing more until it returns,
 * so the return movement can never register as the opposite direction.
 */
fun detectTilt(
    state: DetectorState,
    sample: Quaternion,
    timestampMs: Long,
    sensitivity: Float
): DetectorStep {
    val tracked = trackStillness(state, sample, timestampMs)
    val stillMs = timestampMs - tracked.anchorSinceMs
    val rested = DetectorStep(tracked.copy(baseline = sample, armed = true), null)
    val baseline = tracked.baseline
        ?: return if (stillMs >= SETTLE_MS) rested else DetectorStep(tracked, null)
    if (stillMs >= if (tracked.armed) REST_MS else HELD_MS) return rested

    val rotation = rotationSince(baseline, sample)
    if (!tracked.armed) {
        val rearm = maxOf(REARM_DEG / sensitivity, MIN_REARM_DEG)
        return DetectorStep(tracked.copy(armed = rotation.strongestDeg < rearm), null)
    }
    if (rotation.strongestDeg < TRIGGER_DEG / sensitivity) return DetectorStep(tracked, null)
    return DetectorStep(tracked.copy(armed = false), dominantDirection(rotation))
}

private fun trackStillness(state: DetectorState, sample: Quaternion, timestampMs: Long): DetectorState {
    val anchor = state.anchor
    val still = anchor != null && rotationSince(anchor, sample).strongestDeg < STILL_DEG
    return if (still) state else state.copy(anchor = sample, anchorSinceMs = timestampMs)
}

private fun dominantDirection(rotation: DeviceRotation): TiltDirection =
    if (abs(rotation.aboutYDeg) >= abs(rotation.aboutXDeg)) {
        if (rotation.aboutYDeg > 0f) TiltDirection.RIGHT else TiltDirection.LEFT
    } else {
        if (rotation.aboutXDeg > 0f) TiltDirection.DOWN else TiltDirection.UP
    }
