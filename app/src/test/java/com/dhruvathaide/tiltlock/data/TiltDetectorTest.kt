package com.dhruvathaide.tiltlock.data

import com.dhruvathaide.tiltlock.data.TiltDirection.DOWN
import com.dhruvathaide.tiltlock.data.TiltDirection.LEFT
import com.dhruvathaide.tiltlock.data.TiltDirection.RIGHT
import com.dhruvathaide.tiltlock.data.TiltDirection.UP
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

private const val SAMPLE_MS: Long = 20L

/** How long a pose is held, in order. */
private data class Held(val pose: Quaternion, val millis: Long)

class TiltDetectorTest {

    @Test
    fun tiltAndReturnIsOneMove() {
        val moves = movesFor(rest(aboutY(0f)), passing(aboutY(30f)), passing(aboutY(0f)))
        assertEquals(listOf(RIGHT), moves)
    }

    @Test
    fun holdingATiltBrieflyThenReturningAddsNoMove() {
        val moves = movesFor(rest(aboutY(0f)), Held(aboutY(30f), 2_000L), rest(aboutY(0f)))
        assertEquals(listOf(RIGHT), moves)
    }

    @Test
    fun aTiltHeldForLongBecomesTheNewRestingPose() {
        val moves = movesFor(rest(aboutY(0f)), Held(aboutY(30f), 5_000L), passing(aboutY(0f)))
        assertEquals(listOf(RIGHT, LEFT), moves)
    }

    @Test
    fun movementBeforeTheDeviceSettlesRegistersNothing() {
        val moves = movesFor(passing(aboutY(0f)), passing(aboutY(20f)), passing(aboutY(40f)))
        assertEquals(emptyList<TiltDirection>(), moves)
    }

    @Test
    fun eachAxisSignMapsToTheDirectionTheGyroscopeGave() {
        assertEquals(listOf(LEFT), movesFor(rest(aboutY(0f)), passing(aboutY(-30f))))
        assertEquals(listOf(DOWN), movesFor(rest(aboutX(0f)), passing(aboutX(30f))))
        assertEquals(listOf(UP), movesFor(rest(aboutX(0f)), passing(aboutX(-30f))))
    }

    @Test
    fun directionIsRelativeToAnUprightRestingPose() {
        assertEquals(listOf(DOWN), movesFor(rest(aboutX(90f)), passing(aboutX(120f))))
    }

    private fun rest(pose: Quaternion): Held = Held(pose, 500L)

    private fun passing(pose: Quaternion): Held = Held(pose, SAMPLE_MS)

    private fun movesFor(vararg poses: Held): List<TiltDirection> {
        val samples = poses.flatMap { held -> List((held.millis / SAMPLE_MS).toInt()) { held.pose } }
        return samples
            .foldIndexed(listOf(DetectorStep(INITIAL_DETECTOR_STATE, null))) { index, steps, sample ->
                steps + detectTilt(steps.last().state, sample, index * SAMPLE_MS, 1.0f)
            }
            .mapNotNull { it.direction }
    }

    private fun aboutX(degrees: Float): Quaternion {
        val half = Math.toRadians(degrees / 2.0)
        return Quaternion(cos(half).toFloat(), sin(half).toFloat(), 0f, 0f)
    }

    private fun aboutY(degrees: Float): Quaternion {
        val half = Math.toRadians(degrees / 2.0)
        return Quaternion(cos(half).toFloat(), 0f, sin(half).toFloat(), 0f)
    }
}
