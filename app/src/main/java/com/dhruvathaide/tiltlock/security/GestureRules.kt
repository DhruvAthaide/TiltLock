package com.dhruvathaide.tiltlock.security

import com.dhruvathaide.tiltlock.data.TiltDirection

/** Fewest moves a new gesture may have. Gestures saved earlier with fewer moves still unlock. */
const val MIN_GESTURE_LENGTH: Int = 4
private const val FREE_ATTEMPTS: Int = 5
private const val BASE_DELAY_MS: Long = 30_000L
private const val MAX_DELAY_MS: Long = 30 * 60_000L
private const val MAX_DOUBLINGS: Int = 6

enum class MatchResult { INCOMPLETE, MATCH, MISMATCH }

data class LockoutState(val consecutiveFailures: Int, val lockedAtElapsedMs: Long)

/** Judges only a full-length input, so a wrong move is never revealed early. */
fun matchGesture(input: List<TiltDirection>, target: List<TiltDirection>): MatchResult {
    require(target.isNotEmpty()) { "Stored gesture is empty" }
    return when {
        input.size < target.size -> MatchResult.INCOMPLETE
        input == target -> MatchResult.MATCH
        else -> MatchResult.MISMATCH
    }
}

/** Nothing for the first few failures, then a delay that doubles up to a cap. */
fun lockoutDelayMs(consecutiveFailures: Int): Long {
    if (consecutiveFailures < FREE_ATTEMPTS) return 0L
    val doublings = minOf(consecutiveFailures - FREE_ATTEMPTS, MAX_DOUBLINGS)
    return minOf(BASE_DELAY_MS shl doublings, MAX_DELAY_MS)
}

/**
 * A clock that went backwards means a reboot. The delay restarts from now, and the result
 * must be persisted, otherwise the lock lasts until uptime passes the old value.
 */
fun rebaseAfterReboot(state: LockoutState, nowElapsedMs: Long): LockoutState =
    if (nowElapsedMs < state.lockedAtElapsedMs) state.copy(lockedAtElapsedMs = nowElapsedMs) else state

fun remainingLockoutMs(state: LockoutState, nowElapsedMs: Long): Long {
    val waited = nowElapsedMs - state.lockedAtElapsedMs
    require(waited >= 0L) { "Lockout state was not rebased, waited=$waited" }
    return maxOf(lockoutDelayMs(state.consecutiveFailures) - waited, 0L)
}
