package com.dhruvathaide.tiltlock.ui

import android.animation.ObjectAnimator
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.cardview.widget.CardView
import androidx.core.content.ContextCompat
import com.dhruvathaide.tiltlock.R
import com.dhruvathaide.tiltlock.data.GestureFormat
import com.dhruvathaide.tiltlock.data.GestureRepository
import com.dhruvathaide.tiltlock.data.OrientationTiltSource
import com.dhruvathaide.tiltlock.data.SettingsRepository
import com.dhruvathaide.tiltlock.data.TiltDirection
import com.dhruvathaide.tiltlock.data.TiltSource
import com.dhruvathaide.tiltlock.security.EnrolmentResult
import com.dhruvathaide.tiltlock.security.MIN_GESTURE_LENGTH
import com.dhruvathaide.tiltlock.security.UnlockSession
import com.dhruvathaide.tiltlock.security.checkEnrolment
import com.dhruvathaide.tiltlock.utils.HapticManager
import java.io.IOException

/** Set when a gesture from the old detector has to be recorded again. */
const val EXTRA_UPGRADE: String = "com.dhruvathaide.tiltlock.extra.UPGRADE"

private const val LOG_TAG: String = "GestureSetup"

class GestureSetupActivity : AppCompatActivity() {

    private lateinit var tiltSource: TiltSource
    private lateinit var repository: GestureRepository
    private lateinit var settings: SettingsRepository
    private lateinit var hapticManager: HapticManager
    
    private lateinit var tvSequence: TextView
    private lateinit var btnRecord: Button
    private lateinit var btnSave: Button
    private lateinit var btnClear: TextView
    private lateinit var visualizerCard: CardView
    
    private var isRecording = false
    private val enrolment: GestureSetupViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.blockScreenshots()
        setContentViewEdgeToEdge(R.layout.activity_gesture_setup)

        tvSequence = findViewById(R.id.gestureSequence)
        btnRecord = findViewById(R.id.btnRecord)
        btnSave = findViewById(R.id.btnSave)
        btnClear = findViewById(R.id.btnClear)
        visualizerCard = findViewById(R.id.visualizerCard)

        tiltSource = OrientationTiltSource(this)
        repository = GestureRepository(this)
        settings = SettingsRepository(this)
        hapticManager = HapticManager(this)

        setupListeners()
        setupSensor()
        showStep()
        if (enrolment.recording.isNotEmpty()) updateSequenceText()
    }

    /** The instructions and button for the first recording or for the one that confirms it. */
    private fun showStep() {
        val instructions = findViewById<TextView>(R.id.instructions)
        if (!tiltSource.isAvailable) {
            instructions.text = getString(R.string.msg_no_sensor_setup)
            listOf(btnRecord, btnSave).forEach { button ->
                button.isEnabled = false
                button.alpha = 0.4f
            }
            return
        }
        if (enrolment.firstRecording != null) {
            instructions.text = getString(R.string.msg_repeat_gesture)
            btnSave.text = getString(R.string.btn_save_gesture)
            return
        }
        val steps = getString(R.string.instruction_setup, MIN_GESTURE_LENGTH)
        instructions.text = if (intent.getBooleanExtra(EXTRA_UPGRADE, false)) {
            getString(R.string.msg_gesture_upgrade) + "\n\n" + steps
        } else {
            steps
        }
        btnSave.text = getString(R.string.btn_next)
    }

    private fun restartEnrolment() {
        enrolment.firstRecording = null
        enrolment.recording = emptyList()
        updateSequenceText()
        showStep()
    }

    private fun submitRecording() {
        if (isRecording) toggleRecording()
        val current = enrolment.recording
        when (checkEnrolment(enrolment.firstRecording, current)) {
            EnrolmentResult.TOO_SHORT ->
                showMessage(getString(R.string.msg_gesture_too_short, MIN_GESTURE_LENGTH))
            EnrolmentResult.NEEDS_CONFIRMATION -> {
                enrolment.firstRecording = current
                enrolment.recording = emptyList()
                updateSequenceText()
                showStep()
            }
            EnrolmentResult.MISMATCH -> {
                restartEnrolment()
                showMessage(getString(R.string.msg_gesture_mismatch))
            }
            EnrolmentResult.CONFIRMED -> saveAndLeave(current)
        }
    }

    private fun showMessage(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun saveAndLeave(moves: List<TiltDirection>) {
        try {
            repository.saveGesture(moves, GestureFormat.ORIENTATION)
        } catch (e: IOException) {
            Log.e(LOG_TAG, "Cannot save the gesture", e)
            restartEnrolment()
            showMessage(getString(R.string.msg_gesture_save_failed))
            return
        }
        if (settings.hapticsEnabled) hapticManager.playSuccess()
        // On first run nothing is underneath this screen, so finishing would close the app.
        if (isTaskRoot) {
            UnlockSession.unlock()
            startActivity(Intent(this, SecureFolderActivity::class.java))
        }
        finish()
    }

    private fun setupListeners() {
        btnRecord.setOnClickListener {
            toggleRecording()
        }

        btnSave.setOnClickListener { submitRecording() }

        btnClear.setOnClickListener {
            // Shake visualizer
            val shake = ObjectAnimator.ofFloat(visualizerCard, "translationX", 0f, 20f, -20f, 0f)
            shake.duration = 300
            shake.start()

            restartEnrolment()
        }
    }

    private fun toggleRecording() {
        isRecording = !isRecording
        if (isRecording) {
            btnRecord.text = getString(R.string.btn_record_stop)
            btnRecord.setTextColor(ContextCompat.getColor(this, R.color.error_red))
            enrolment.recording = emptyList()
            updateSequenceText()
            tiltSource.start()
            
            // Pulse visualizer
            visualizerCard.animate().alpha(1f).scaleX(1.02f).scaleY(1.02f).setDuration(200).start()
        } else {
            btnRecord.text = getString(R.string.btn_record_start)
            btnRecord.setTextColor(ContextCompat.getColor(this, R.color.neon_cyan))
            tiltSource.stop()
            visualizerCard.animate().scaleX(1f).scaleY(1f).setDuration(200).start()
        }
    }

    private fun setupSensor() {
        tiltSource.tiltEvent.observe(this) { direction ->
            if (isRecording) {
                enrolment.recording = enrolment.recording + direction
                updateSequenceText()
                if (settings.hapticsEnabled) hapticManager.playHeavyClick()
                animateTilt(direction)
            }
        }
    }

    private fun animateTilt(direction: TiltDirection) {
        val rotX = when(direction) {
            TiltDirection.UP -> -10f
            TiltDirection.DOWN -> 10f
            else -> 0f
        }
        val rotY = when(direction) {
            TiltDirection.LEFT -> -10f
            TiltDirection.RIGHT -> 10f
            else -> 0f
        }
        
        visualizerCard.animate()
            .rotationX(rotX)
            .rotationY(rotY)
            .setDuration(150)
            .withEndAction {
                visualizerCard.animate().rotationX(0f).rotationY(0f).setDuration(150).start()
            }
            .start()
    }

    private fun updateSequenceText() {
        if (enrolment.recording.isEmpty()) {
            tvSequence.text = getString(R.string.msg_waiting)
            tvSequence.alpha = 0.5f
        } else {
            tvSequence.text = describeMoves(enrolment.recording)
            tvSequence.alpha = 1f
        }
    }

    override fun onResume() {
        super.onResume()
        // Replacing an existing gesture needs an unlock. The first setup has nothing to protect.
        if (repository.hasGesture()) enforceUnlocked()
    }

    override fun onPause() {
        super.onPause()
        tiltSource.stop()
        if (isRecording) toggleRecording()
    }
}
