package com.dhruvathaide.tiltlock.ui

import android.animation.ObjectAnimator
import android.content.Intent
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.View
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.cardview.widget.CardView
import androidx.core.content.ContextCompat
import com.dhruvathaide.tiltlock.R
import com.dhruvathaide.tiltlock.data.GestureFormat
import com.dhruvathaide.tiltlock.data.GestureRepository
import com.dhruvathaide.tiltlock.data.OrientationTiltSource
import com.dhruvathaide.tiltlock.data.TiltDirection
import com.dhruvathaide.tiltlock.data.TiltSource
import com.dhruvathaide.tiltlock.security.MIN_GESTURE_LENGTH
import com.dhruvathaide.tiltlock.security.UnlockSession

/** Set when a gesture from the old detector has to be recorded again. */
const val EXTRA_UPGRADE: String = "com.dhruvathaide.tiltlock.extra.UPGRADE"

class GestureSetupActivity : AppCompatActivity() {

    private lateinit var tiltSource: TiltSource
    private lateinit var repository: GestureRepository
    
    private lateinit var tvSequence: TextView
    private lateinit var btnRecord: Button
    private lateinit var btnSave: Button
    private lateinit var btnClear: TextView // Changed to TextView in XML if using TextButton style or just findViewById works
    private lateinit var visualizerCard: CardView
    
    private var isRecording = false
    private val recordedSequence = mutableListOf<TiltDirection>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.blockScreenshots()
        setContentView(R.layout.activity_gesture_setup)

        tvSequence = findViewById(R.id.gestureSequence)
        btnRecord = findViewById(R.id.btnRecord)
        btnSave = findViewById(R.id.btnSave)
        btnClear = findViewById(R.id.btnClear)
        visualizerCard = findViewById(R.id.visualizerCard)
        val steps = getString(R.string.instruction_setup, MIN_GESTURE_LENGTH)
        findViewById<TextView>(R.id.instructions).text =
            if (intent.getBooleanExtra(EXTRA_UPGRADE, false)) {
                getString(R.string.msg_gesture_upgrade) + "\n\n" + steps
            } else {
                steps
            }

        tiltSource = OrientationTiltSource(this)
        repository = GestureRepository(this)

        setupListeners()
        setupSensor()
        updateUIState()
    }

    private fun setupListeners() {
        btnRecord.setOnClickListener {
            toggleRecording()
        }

        btnSave.setOnClickListener {
            if (recordedSequence.size < MIN_GESTURE_LENGTH) {
                val message = getString(R.string.msg_gesture_too_short, MIN_GESTURE_LENGTH)
                Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            repository.saveGesture(recordedSequence, GestureFormat.ORIENTATION)
            // Haptic Success
            val v = getSystemService(Vibrator::class.java)
            v?.vibrate(VibrationEffect.createOneShot(300, 255))
            // On first run nothing is underneath this screen, so finishing would close the app.
            if (isTaskRoot) {
                UnlockSession.unlock()
                startActivity(Intent(this, SecureFolderActivity::class.java))
            }
            finish()
        }

        btnClear.setOnClickListener {
            recordedSequence.clear()
            // Shake visualizer
            val shake = ObjectAnimator.ofFloat(visualizerCard, "translationX", 0f, 20f, -20f, 0f)
            shake.duration = 300
            shake.start()
            
            updateSequenceText()
        }
    }

    private fun toggleRecording() {
        isRecording = !isRecording
        if (isRecording) {
            btnRecord.text = getString(R.string.btn_record_stop)
            btnRecord.setTextColor(ContextCompat.getColor(this, R.color.error_red))
            recordedSequence.clear()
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
                recordedSequence.add(direction)
                updateSequenceText()
                performHaptic()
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
        if (recordedSequence.isEmpty()) {
            tvSequence.text = getString(R.string.msg_waiting)
            tvSequence.alpha = 0.5f
        } else {
            tvSequence.text = describeMoves(recordedSequence)
            tvSequence.alpha = 1f
        }
    }
    
    private fun updateUIState() {
        tvSequence.text = getString(R.string.msg_waiting)
    }

    private fun performHaptic() {
        val vibrator = getSystemService(Vibrator::class.java)
        vibrator?.vibrate(VibrationEffect.createOneShot(40, 150))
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
