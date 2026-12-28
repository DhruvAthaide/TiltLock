package com.dhruvathaide.tiltlock.security

import com.dhruvathaide.tiltlock.data.TiltDirection

/** Fewest moves a new gesture may have. Gestures saved earlier with fewer moves still unlock. */
const val MIN_GESTURE_LENGTH: Int = 4

enum class MatchResult { INCOMPLETE, MATCH, MISMATCH }

/** Judges only a full-length input, so a wrong move is never revealed early. */
fun matchGesture(input: List<TiltDirection>, target: List<TiltDirection>): MatchResult {
    require(target.isNotEmpty()) { "Stored gesture is empty" }
    return when {
        input.size < target.size -> MatchResult.INCOMPLETE
        input == target -> MatchResult.MATCH
        else -> MatchResult.MISMATCH
    }
}
