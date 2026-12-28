package com.dhruvathaide.tiltlock.ui

import android.os.SystemClock
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dhruvathaide.tiltlock.data.AccessLogRepository
import com.dhruvathaide.tiltlock.data.GestureRepository
import com.dhruvathaide.tiltlock.data.LogType
import com.dhruvathaide.tiltlock.data.TiltDirection
import com.dhruvathaide.tiltlock.security.LockoutRepository
import com.dhruvathaide.tiltlock.security.MatchResult
import com.dhruvathaide.tiltlock.security.UnlockSession
import com.dhruvathaide.tiltlock.security.matchGesture
import com.dhruvathaide.tiltlock.security.remainingLockoutMs
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A partly entered gesture is dropped after this long without a move. */
private const val INPUT_IDLE_MS: Long = 5_000L
private const val SECOND_MS: Long = 1_000L

enum class LockState {
    LOCKED,
    SUCCESS,
    ERROR
}

class LockViewModel(
    private val repository: GestureRepository,
    private val lockouts: LockoutRepository,
    private val accessLog: AccessLogRepository
) : ViewModel() {

    private val _lockState = MutableLiveData<LockState>(LockState.LOCKED)
    val lockState: LiveData<LockState> = _lockState

    private val _currentInput = MutableLiveData<List<TiltDirection>>(emptyList())
    val currentInput: LiveData<List<TiltDirection>> = _currentInput

    private val _lockoutSeconds = MutableLiveData<Long>(0L)

    /** Whole seconds left before moves are accepted again, zero when not locked out. */
    val lockoutSeconds: LiveData<Long> = _lockoutSeconds

    private var targetGesture: List<TiltDirection> = emptyList()
    private var idleTimer: Job? = null
    private var lockoutCountdown: Job? = null

    init {
        reloadGesture()
    }

    fun reloadGesture() {
        targetGesture = repository.getGesture()
        reset()
        startLockoutCountdown()
    }

    fun onTilt(direction: TiltDirection) {
        if (_lockState.value != LockState.LOCKED || lockoutRemainingMs() > 0L) return
        idleTimer?.cancel()

        val input = _currentInput.value.orEmpty() + direction
        _currentInput.value = input

        when (matchGesture(input, targetGesture)) {
            MatchResult.INCOMPLETE -> idleTimer = startIdleTimer()
            MatchResult.MATCH -> unlockVault()
            // The view shows the error and then calls reset().
            MatchResult.MISMATCH -> onMismatch()
        }
    }

    // Recording the outcome here, not in the view, means a recreated activity that receives
    // the same state again does not log or unlock a second time.
    private fun unlockVault() {
        lockouts.clear()
        accessLog.logEvent(LogType.SUCCESS)
        UnlockSession.unlock()
        _lockState.value = LockState.SUCCESS
        startLockoutCountdown()
    }

    private fun onMismatch() {
        lockouts.recordFailure(SystemClock.elapsedRealtime())
        accessLog.logEvent(LogType.FAILURE)
        _lockState.value = LockState.ERROR
        startLockoutCountdown()
    }

    /** The device verified the owner with a fingerprint, face or screen lock. */
    fun onAuthenticated() {
        idleTimer?.cancel()
        unlockVault()
    }

    fun reset() {
        // A finished unlock stays finished while the lock screen is still animating away.
        if (_lockState.value == LockState.SUCCESS && UnlockSession.isUnlocked) return
        idleTimer?.cancel()
        _currentInput.value = emptyList()
        _lockState.value = LockState.LOCKED
    }

    private fun startIdleTimer(): Job = viewModelScope.launch {
        delay(INPUT_IDLE_MS)
        reset()
    }

    private fun startLockoutCountdown() {
        lockoutCountdown?.cancel()
        lockoutCountdown = viewModelScope.launch {
            var remaining = lockoutRemainingMs()
            while (remaining > 0L) {
                _lockoutSeconds.value = (remaining + SECOND_MS - 1) / SECOND_MS
                delay((remaining - 1) % SECOND_MS + 1)
                remaining = lockoutRemainingMs()
            }
            _lockoutSeconds.value = 0L
        }
    }

    private fun lockoutRemainingMs(): Long {
        val now = SystemClock.elapsedRealtime()
        return remainingLockoutMs(lockouts.current(now), now)
    }
}
