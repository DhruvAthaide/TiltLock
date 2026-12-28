package com.dhruvathaide.tiltlock.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.dhruvathaide.tiltlock.util.DataCipher
import java.io.IOException

private const val LOG_TAG: String = "GestureRepository"

private const val KEY_SEALED: String = "sealed_gesture"

/** Where the gesture was kept unencrypted, by version 1.0 and early builds of 1.1. */
private const val KEY_PLAIN_GESTURE: String = "saved_gesture"
private const val KEY_PLAIN_FORMAT: String = "saved_gesture_format"

private const val LABEL: String = "gesture"
private const val FORMAT_SEPARATOR: Char = ':'

/** GYRO_RATE is the version 1.0 detector, which stored no format. */
enum class GestureFormat { GYRO_RATE, ORIENTATION }

data class StoredGesture(val moves: List<TiltDirection>, val format: GestureFormat)

class GestureRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("tilt_lock_prefs", Context.MODE_PRIVATE)
    private val cipher: DataCipher = DataCipher()

    /**
     * True even when the stored gesture cannot be decrypted. Reporting none would let anyone
     * record a new one without unlocking.
     */
    fun hasGesture(): Boolean = prefs.contains(KEY_SEALED) || prefs.contains(KEY_PLAIN_GESTURE)

    /**
     * Encrypts a gesture found unencrypted. Throws IOException, IllegalStateException or
     * IllegalArgumentException if there is no readable gesture.
     */
    fun read(): StoredGesture {
        val sealed = prefs.getString(KEY_SEALED, null)
        return if (sealed != null) decode(cipher.openText(sealed, LABEL)) else readPlain()
    }

    /** Throws IOException if the gesture cannot be encrypted, leaving the old one in place. */
    fun saveGesture(moves: List<TiltDirection>, format: GestureFormat) {
        require(moves.isNotEmpty()) { "Cannot save an empty gesture" }
        val record = format.name + FORMAT_SEPARATOR + moves.joinToString(",") { it.name }
        // One edit, so that the plain copy is only removed once the sealed one is stored.
        prefs.edit()
            .putString(KEY_SEALED, cipher.sealText(record, LABEL))
            .remove(KEY_PLAIN_GESTURE)
            .remove(KEY_PLAIN_FORMAT)
            .apply()
    }

    private fun readPlain(): StoredGesture {
        val moves = checkNotNull(prefs.getString(KEY_PLAIN_GESTURE, null)) { "No gesture is stored" }
        val format = prefs.getString(KEY_PLAIN_FORMAT, null)
        val stored = StoredGesture(
            moves = parseMoves(moves),
            format = if (format == null) GestureFormat.GYRO_RATE else GestureFormat.valueOf(format)
        )
        try {
            saveGesture(stored.moves, stored.format)
        } catch (e: IOException) {
            // The gesture itself was read. It is encrypted on a later visit.
            Log.e(LOG_TAG, "Cannot encrypt the stored gesture", e)
        }
        return stored
    }

    private fun decode(record: String): StoredGesture = StoredGesture(
        moves = parseMoves(record.substringAfter(FORMAT_SEPARATOR)),
        format = GestureFormat.valueOf(record.substringBefore(FORMAT_SEPARATOR))
    )

    private fun parseMoves(moves: String): List<TiltDirection> =
        moves.split(",").map(TiltDirection::valueOf)
}
