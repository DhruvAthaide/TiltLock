package com.dhruvathaide.tiltlock.security

import com.dhruvathaide.tiltlock.data.TiltDirection

enum class EnrolmentResult { TOO_SHORT, NEEDS_CONFIRMATION, MISMATCH, CONFIRMED }

/** [first] is null until one recording of sufficient length exists. */
fun checkEnrolment(first: List<TiltDirection>?, current: List<TiltDirection>): EnrolmentResult =
    when {
        current.size < MIN_GESTURE_LENGTH -> EnrolmentResult.TOO_SHORT
        first == null -> EnrolmentResult.NEEDS_CONFIRMATION
        first != current -> EnrolmentResult.MISMATCH
        else -> EnrolmentResult.CONFIRMED
    }
