package com.dhruvathaide.tiltlock.utils

import android.media.AudioManager
import android.media.ToneGenerator
import android.util.Log

private const val LOG_TAG: String = "SoundManager"
private const val TONE_VOLUME: Int = 100

enum class Sound(val tone: Int, val durationMs: Int) {
    MOVE(ToneGenerator.TONE_PROP_BEEP, 50),
    ACCESS_GRANTED(ToneGenerator.TONE_PROP_PROMPT, 500),
    ACCESS_DENIED(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 500),
    GLITCH(ToneGenerator.TONE_CDMA_SOFT_ERROR_LITE, 150)
}

class SoundManager {

    // Created on the first sound, so no audio resource is held while sounds are off.
    private var toneGenerator: ToneGenerator? = null

    fun play(sound: Sound) {
        val generator = toneGenerator ?: createToneGenerator() ?: return
        toneGenerator = generator
        generator.startTone(sound.tone, sound.durationMs)
    }

    fun release() {
        toneGenerator?.release()
        toneGenerator = null
    }

    // The platform throws when it has no free audio track. Sounds are optional feedback, so
    // the lock screen carries on without them.
    private fun createToneGenerator(): ToneGenerator? = try {
        ToneGenerator(AudioManager.STREAM_MUSIC, TONE_VOLUME)
    } catch (e: RuntimeException) {
        Log.e(LOG_TAG, "Cannot create the tone generator", e)
        null
    }
}
