package com.dhruvathaide.tiltlock.data

import android.content.Context
import android.content.SharedPreferences

private const val KEY_GESTURE: String = "saved_gesture"
private const val KEY_FORMAT: String = "saved_gesture_format"

/** GYRO_RATE is the version 1.0 detector, which stored no format. */
enum class GestureFormat { GYRO_RATE, ORIENTATION }

data class StoredGesture(val moves: List<TiltDirection>, val format: GestureFormat)

class GestureRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("tilt_lock_prefs", Context.MODE_PRIVATE)

    fun hasGesture(): Boolean = prefs.contains(KEY_GESTURE)

    /** Throws IllegalStateException or IllegalArgumentException if there is no readable gesture. */
    fun read(): StoredGesture {
        val moves = checkNotNull(prefs.getString(KEY_GESTURE, null)) { "No gesture is stored" }
        val format = prefs.getString(KEY_FORMAT, null)
        return StoredGesture(
            moves = moves.split(",").map(TiltDirection::valueOf),
            format = if (format == null) GestureFormat.GYRO_RATE else GestureFormat.valueOf(format)
        )
    }

    fun saveGesture(moves: List<TiltDirection>, format: GestureFormat) {
        require(moves.isNotEmpty()) { "Cannot save an empty gesture" }
        prefs.edit()
            .putString(KEY_GESTURE, moves.joinToString(",") { it.name })
            .putString(KEY_FORMAT, format.name)
            .apply()
    }
}
