package com.dhruvathaide.tiltlock.ui

import android.content.Context
import com.dhruvathaide.tiltlock.R
import com.dhruvathaide.tiltlock.data.TiltDirection

/** Readable form of a move sequence, for example "Left → Up → Right". */
fun Context.describeMoves(moves: List<TiltDirection>): String =
    moves.joinToString(" → ") { getString(labelFor(it)) }

private fun labelFor(direction: TiltDirection): Int = when (direction) {
    TiltDirection.LEFT -> R.string.direction_left
    TiltDirection.RIGHT -> R.string.direction_right
    TiltDirection.UP -> R.string.direction_up
    TiltDirection.DOWN -> R.string.direction_down
}
