package com.dhruvathaide.tiltlock.security

import com.dhruvathaide.tiltlock.data.TiltDirection.DOWN
import com.dhruvathaide.tiltlock.data.TiltDirection.LEFT
import com.dhruvathaide.tiltlock.data.TiltDirection.RIGHT
import com.dhruvathaide.tiltlock.data.TiltDirection.UP
import org.junit.Assert.assertEquals
import org.junit.Test

class GestureRulesTest {

    private val target = listOf(LEFT, RIGHT, UP, DOWN)

    @Test
    fun wrongMoveIsNotRevealedBeforeTheFullLength() {
        assertEquals(MatchResult.INCOMPLETE, matchGesture(listOf(UP), target))
    }

    @Test
    fun fullLengthInputIsJudged() {
        assertEquals(MatchResult.MATCH, matchGesture(target, target))
        assertEquals(MatchResult.MISMATCH, matchGesture(listOf(UP, RIGHT, UP, DOWN), target))
    }

    @Test
    fun aNewGestureIsSavedOnlyAfterItIsRepeated() {
        assertEquals(EnrolmentResult.TOO_SHORT, checkEnrolment(null, listOf(UP)))
        assertEquals(EnrolmentResult.NEEDS_CONFIRMATION, checkEnrolment(null, target))
        assertEquals(EnrolmentResult.MISMATCH, checkEnrolment(target, listOf(UP, RIGHT, UP, DOWN)))
        assertEquals(EnrolmentResult.CONFIRMED, checkEnrolment(target, target))
    }

    @Test
    fun delayStartsAtTheFifthFailureDoublesAndCaps() {
        assertEquals(0L, lockoutDelayMs(4))
        assertEquals(30_000L, lockoutDelayMs(5))
        assertEquals(60_000L, lockoutDelayMs(6))
        assertEquals(1_800_000L, lockoutDelayMs(50))
    }

    @Test
    fun rebootRestartsTheDelayOnceAndThenItExpires() {
        val rebased = rebaseAfterReboot(LockoutState(5, 500_000L), 10_000L)
        assertEquals(30_000L, remainingLockoutMs(rebased, 10_000L))
        assertEquals(0L, remainingLockoutMs(rebased, 40_000L))
    }
}
