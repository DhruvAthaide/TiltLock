package com.dhruvathaide.tiltlock.ui

import android.animation.ObjectAnimator
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.text.format.DateUtils
import android.util.Log
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.addCallback
import androidx.annotation.ColorRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.splashscreen.SplashScreen
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.ViewModelProvider
import com.dhruvathaide.tiltlock.R
import com.dhruvathaide.tiltlock.data.AccessLogRepository
import com.dhruvathaide.tiltlock.data.GestureFormat
import com.dhruvathaide.tiltlock.data.GestureRepository
import com.dhruvathaide.tiltlock.data.OrientationTiltSource
import com.dhruvathaide.tiltlock.data.SettingsRepository
import com.dhruvathaide.tiltlock.data.TiltSource
import com.dhruvathaide.tiltlock.data.clearDecryptedFiles
import com.dhruvathaide.tiltlock.data.tiltSourceFor
import com.dhruvathaide.tiltlock.security.LockoutRepository
import com.dhruvathaide.tiltlock.security.UnlockSession
import com.dhruvathaide.tiltlock.utils.HapticManager
import com.dhruvathaide.tiltlock.utils.Sound
import com.dhruvathaide.tiltlock.utils.SoundManager
import java.io.IOException

private const val LOG_TAG: String = "LockActivity"
private const val PROGRESS_DOT: String = "●"
private const val STATUS_FILL_ALPHA: Int = 0x26
private const val SPLASH_FADE_MS: Long = 250
private const val SPLASH_ZOOM: Float = 1.2f

class LockActivity : AppCompatActivity() {

    private lateinit var viewModel: LockViewModel
    private var tiltSource: TiltSource? = null
    private lateinit var vaultCard: View
    private lateinit var iris: ImageView
    private lateinit var statusHeader: TextView
    private lateinit var progressDots: TextView
    private lateinit var promptText: TextView
    private lateinit var btnDeviceUnlock: Button

    private lateinit var soundManager: SoundManager
    private lateinit var hapticManager: HapticManager
    private lateinit var settings: SettingsRepository

    private val isGate: Boolean
        get() = intent.getBooleanExtra(EXTRA_GATE, false)

    override fun onCreate(savedInstanceState: Bundle?) {
        // Also moves this activity to the app theme, so it must come first.
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        // Before Android 12 the library draws a splash for any activity that asks to fade one.
        if (!isGate) fadeOut(splash)
        window.blockScreenshots()
        setContentViewEdgeToEdge(R.layout.activity_lock)

        vaultCard = findViewById(R.id.vaultCard)
        iris = findViewById(R.id.iris)
        statusHeader = findViewById(R.id.statusHeader)
        progressDots = findViewById(R.id.progressDots)
        promptText = findViewById(R.id.promptText)
        btnDeviceUnlock = findViewById(R.id.btnDeviceUnlock)

        // Setup Dependencies
        val repository = GestureRepository(this)
        val factory = LockViewModelFactory(repository, LockoutRepository(this), AccessLogRepository(this))
        viewModel = ViewModelProvider(this, factory)[LockViewModel::class.java]
        
        soundManager = SoundManager()
        hapticManager = HapticManager(this)
        settings = SettingsRepository(this)

        if (isGate) {
            // Back on a gate must not reveal the protected screen underneath.
            onBackPressedDispatcher.addCallback(this) { moveTaskToBack(true) }
        } else {
            // Opened from the app icon, so no copy made earlier is still needed. A gate is
            // left out because the vault under it may still be writing one.
            removeViewingCopies()
        }

        if (!repository.hasGesture()) {
            // Returns to a setup screen that is already open instead of covering it.
            startActivity(
                Intent(this, GestureSetupActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            )
            finish()
            return
        }

        tiltSource = viewModel.gestureFormat?.let { tiltSourceFor(this, it) }

        setupDeviceUnlock()
        setupObservers()
    }

    private fun fadeOut(splash: SplashScreen) {
        splash.setOnExitAnimationListener { provider ->
            provider.iconView.animate().scaleX(SPLASH_ZOOM).scaleY(SPLASH_ZOOM)
                .setDuration(SPLASH_FADE_MS).start()
            provider.view.animate().alpha(0f).setDuration(SPLASH_FADE_MS)
                .withEndAction { provider.remove() }.start()
        }
    }

    private fun removeViewingCopies() {
        try {
            clearDecryptedFiles(cacheDir)
        } catch (e: IOException) {
            Log.e(LOG_TAG, "Cannot remove decrypted copies", e)
        }
    }

    private fun setupDeviceUnlock() {
        val prompt = deviceUnlockPrompt { viewModel.onAuthenticated() }
        btnDeviceUnlock.setOnClickListener { prompt.authenticate(deviceUnlockPromptInfo()) }
    }

    private fun unlockSuccess() {
        paintIris(R.color.neon_cyan, R.color.iris_resting)

        if (settings.soundEnabled) soundManager.play(Sound.ACCESS_GRANTED)
        if (settings.hapticsEnabled) hapticManager.playSuccess()

        iris.animate().alpha(0f).scaleX(3f).scaleY(3f).setDuration(500).withEndAction {
            leaveLockScreen()
        }.start()
    }

    private fun leaveLockScreen() {
        // The app may have been sent to the background while the animation ran.
        if (!UnlockSession.isUnlocked || isDestroyed) return
        if (!isGate) openVault()
        finish()
    }

    private fun openVault() {
        // Tapping the app icon puts a lock screen above a vault that is already open. Return
        // to that one rather than replace it, or what it was waiting to do is lost.
        val vault = Intent(this, SecureFolderActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        // A gesture from the old detector is recorded again, with the vault underneath so
        // that backing out of setup still works.
        val needsNewGesture = viewModel.gestureFormat != GestureFormat.ORIENTATION &&
            OrientationTiltSource(this).isAvailable
        if (needsNewGesture) {
            val setup = Intent(this, GestureSetupActivity::class.java).putExtra(EXTRA_UPGRADE, true)
            startActivities(arrayOf(vault, setup))
        } else {
            startActivity(vault)
        }
    }

    private fun unlockError() {
        // Red Pulse
        paintIris(R.color.error_red, R.color.white)

        // Sound/Haptic
        if (settings.soundEnabled) {
            soundManager.play(Sound.ACCESS_DENIED)
            if (settings.glitchEnabled) soundManager.play(Sound.GLITCH)
        }
        if (settings.hapticsEnabled) hapticManager.playError()

        // Glitch Shake
        if (settings.glitchEnabled) {
            val shake = ObjectAnimator.ofFloat(vaultCard, "translationX", 0f, 25f, -25f, 25f, -25f, 15f, -15f, 6f, -6f, 0f)
            shake.duration = 500
            shake.start()
            
            // Glitch RGB Split Simulation
            iris.postDelayed({ iris.setColorFilter(Color.CYAN) }, 100)
            iris.postDelayed({ iris.setColorFilter(Color.MAGENTA) }, 200)
            iris.postDelayed({ iris.setColorFilter(Color.WHITE) }, 300)
        }

        // Reset after animation
        vaultCard.postDelayed({
            viewModel.reset()
        }, 600)
    }

    private fun setupObservers() {
        // Feed detected tilts to the view model. The activity owns the sensor, so a
        // recreated activity must connect its own sensor to the retained view model.
        tiltSource?.tiltEvent?.observe(this) { direction ->
            // Moving the phone to reach the fingerprint prompt must not count as an attempt.
            if (hasWindowFocus()) viewModel.onTilt(direction)
        }

        tiltSource?.parallax?.observe(this) { (x, y) ->
            applyParallax(x, y)
        }

        // Observe Lock State
        viewModel.lockState.observe(this) { state ->
            renderStatus(state)
            when (state) {
                LockState.LOCKED -> resetIris()
                LockState.SUCCESS -> unlockSuccess()
                LockState.ERROR -> unlockError()
            }
        }

        // Observe Input for visual feedback (Iris Glow)
        viewModel.currentInput.observe(this) { sequence ->
            if (sequence.isNotEmpty()) {
                pulseIris()
            }
            renderProgress(sequence.size)
            renderPrompt()
        }

        viewModel.lockoutSeconds.observe(this) { renderPrompt() }
    }

    private fun renderStatus(state: LockState) {
        val (textId, colorId) = when (state) {
            LockState.LOCKED -> R.string.status_locked to R.color.error_red
            LockState.ERROR -> R.string.status_wrong_gesture to R.color.error_red
            LockState.SUCCESS -> R.string.status_unlocked to R.color.success_green
        }
        val color = ContextCompat.getColor(this, colorId)
        statusHeader.setText(textId)
        statusHeader.setTextColor(color)
        statusHeader.setBackgroundColor(ColorUtils.setAlphaComponent(color, STATUS_FILL_ALPHA))
    }

    /** One dot per move entered. The stored gesture's length is never shown. */
    private fun renderProgress(moveCount: Int) {
        progressDots.text = PROGRESS_DOT.repeat(moveCount)
        progressDots.contentDescription =
            resources.getQuantityString(R.plurals.desc_moves_entered, moveCount, moveCount)
    }

    private fun renderPrompt() {
        val lockoutSeconds = viewModel.lockoutSeconds.value ?: 0L
        val moves = viewModel.currentInput.value.orEmpty()
        promptText.text = when {
            lockoutSeconds > 0L -> {
                val wait = DateUtils.formatElapsedTime(lockoutSeconds)
                getString(R.string.msg_locked_out, wait)
            }
            viewModel.gestureFormat == null -> getString(R.string.msg_gesture_unreadable)
            tiltSource?.isAvailable == false -> getString(R.string.msg_no_sensor)
            settings.showPattern && moves.isNotEmpty() -> describeMoves(moves)
            else -> getString(R.string.msg_authenticate)
        }
    }

    private fun applyParallax(x: Float, y: Float) {
        vaultCard.rotationX = x
        vaultCard.rotationY = y
    }

    private fun pulseIris() {
        iris.animate()
            .scaleX(1.2f).scaleY(1.2f)
            .setDuration(100)
            .withEndAction {
                iris.animate().scaleX(1.0f).scaleY(1.0f).setDuration(100).start()
            }
            .start()

        // Feedback
        if (settings.soundEnabled) soundManager.play(Sound.MOVE)
        if (settings.hapticsEnabled) hapticManager.playTick()
    }

    private fun resetIris() {
        paintIris(R.color.iris_resting, R.color.neon_cyan)
        iris.clearAnimation()
        iris.alpha = 1f
        iris.scaleX = 1f
        iris.scaleY = 1f
    }

    private fun paintIris(@ColorRes fill: Int, @ColorRes icon: Int) {
        iris.backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(this, fill))
        iris.setColorFilter(ContextCompat.getColor(this, icon))
    }

    override fun onResume() {
        super.onResume()
        tiltSource?.start()
        viewModel.reset() // Always relock on resume
        viewModel.reloadGesture()
        // The gesture could not be read when this screen was made, so no sensor was set up.
        if (tiltSource == null && viewModel.gestureFormat != null) {
            recreate()
            return
        }
        btnDeviceUnlock.visibility = if (canUseDeviceUnlock()) View.VISIBLE else View.GONE
    }

    override fun onPause() {
        super.onPause()
        tiltSource?.stop()
    }
    
    override fun onDestroy() {
        super.onDestroy()
        soundManager.release()
    }
}
