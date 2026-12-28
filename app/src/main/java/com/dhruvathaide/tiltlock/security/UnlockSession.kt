package com.dhruvathaide.tiltlock.security

/**
 * Whether the user has unlocked the vault since the app was last in front.
 * Held in memory only, so a restarted process always starts locked.
 */
object UnlockSession {

    var isUnlocked: Boolean = false
        private set

    fun unlock() {
        isUnlocked = true
    }

    fun lock() {
        isUnlocked = false
    }
}
