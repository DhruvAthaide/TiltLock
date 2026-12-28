package com.dhruvathaide.tiltlock.ui

import androidx.lifecycle.ViewModel
import com.dhruvathaide.tiltlock.data.TiltDirection

/** Keeps a half finished enrolment while the screen is recreated. Never written to disk. */
class GestureSetupViewModel : ViewModel() {

    /** The first recording, kept until a second one confirms it. */
    var firstRecording: List<TiltDirection>? = null

    /** The moves recorded so far. */
    var recording: List<TiltDirection> = emptyList()
}
