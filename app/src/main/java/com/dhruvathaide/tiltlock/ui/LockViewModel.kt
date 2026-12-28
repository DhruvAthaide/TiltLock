package com.dhruvathaide.tiltlock.ui

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dhruvathaide.tiltlock.data.GestureRepository
import com.dhruvathaide.tiltlock.data.TiltDirection
import com.dhruvathaide.tiltlock.security.MatchResult
import com.dhruvathaide.tiltlock.security.matchGesture
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A partly entered gesture is dropped after this long without a move. */
private const val INPUT_IDLE_MS: Long = 5_000L

enum class LockState {
    LOCKED,
    SUCCESS,
    ERROR
}

class LockViewModel(
    private val repository: GestureRepository
) : ViewModel() {

    private val _lockState = MutableLiveData<LockState>(LockState.LOCKED)
    val lockState: LiveData<LockState> = _lockState

    private val _currentInput = MutableLiveData<List<TiltDirection>>(emptyList())
    val currentInput: LiveData<List<TiltDirection>> = _currentInput

    private var targetGesture: List<TiltDirection> = emptyList()
    private var idleTimer: Job? = null

    init {
        reloadGesture()
    }

    fun reloadGesture() {
        targetGesture = repository.getGesture()
        reset()
    }

    fun onTilt(direction: TiltDirection) {
        if (_lockState.value != LockState.LOCKED) return
        idleTimer?.cancel()

        val input = _currentInput.value.orEmpty() + direction
        _currentInput.value = input

        when (matchGesture(input, targetGesture)) {
            MatchResult.INCOMPLETE -> idleTimer = startIdleTimer()
            MatchResult.MATCH -> _lockState.value = LockState.SUCCESS
            // The view shows the error and then calls reset().
            MatchResult.MISMATCH -> _lockState.value = LockState.ERROR
        }
    }

    fun reset() {
        idleTimer?.cancel()
        _currentInput.value = emptyList()
        _lockState.value = LockState.LOCKED
    }

    private fun startIdleTimer(): Job = viewModelScope.launch {
        delay(INPUT_IDLE_MS)
        reset()
    }
}
