package com.dhruvathaide.tiltlock.security

import android.content.Context
import android.content.SharedPreferences

private const val KEY_FAILURES: String = "consecutive_failures"
private const val KEY_LOCKED_AT: String = "locked_at_elapsed_ms"

class LockoutRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("tilt_lock_lockout", Context.MODE_PRIVATE)

    /** Returns the stored state, saving the new start time if the device has rebooted. */
    fun current(nowElapsedMs: Long): LockoutState {
        val stored = read()
        val rebased = rebaseAfterReboot(stored, nowElapsedMs)
        if (rebased != stored) save(rebased)
        return rebased
    }

    fun recordFailure(nowElapsedMs: Long) {
        save(LockoutState(read().consecutiveFailures + 1, nowElapsedMs))
    }

    fun clear() {
        prefs.edit().clear().apply()
    }

    private fun read(): LockoutState =
        LockoutState(prefs.getInt(KEY_FAILURES, 0), prefs.getLong(KEY_LOCKED_AT, 0L))

    /** Uses commit() so that killing the app right after a failure cannot skip the penalty. */
    private fun save(state: LockoutState) {
        val saved = prefs.edit()
            .putInt(KEY_FAILURES, state.consecutiveFailures)
            .putLong(KEY_LOCKED_AT, state.lockedAtElapsedMs)
            .commit()
        check(saved) { "Cannot persist lockout state, failures=${state.consecutiveFailures}" }
    }
}
