package com.dhruvathaide.tiltlock.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.dhruvathaide.tiltlock.data.GestureRepository

class LockViewModelFactory(
    private val repository: GestureRepository
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(LockViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return LockViewModel(repository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
