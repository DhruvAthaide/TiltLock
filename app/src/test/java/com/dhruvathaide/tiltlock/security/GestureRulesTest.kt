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
}
