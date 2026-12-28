package com.dhruvathaide.tiltlock.ui

import android.net.Uri
import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dhruvathaide.tiltlock.R
import com.dhruvathaide.tiltlock.data.SecureFile
import com.dhruvathaide.tiltlock.data.SecureFileRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.ProviderException

private const val LOG_TAG: String = "SecureFolder"

/** Something the screen has to show once. */
sealed interface VaultEvent {
    data object NamesUnreadable : VaultEvent
    data class Message(@param:StringRes val textId: Int) : VaultEvent
}

class SecureFolderViewModel(
    private val repository: SecureFileRepository
) : ViewModel() {

    private val _files = MutableLiveData<List<SecureFile>>()
    val files: LiveData<List<SecureFile>> = _files

    // A channel holds events until the screen is unlocked and listening again.
    private val eventChannel = Channel<VaultEvent>(Channel.BUFFERED)
    val events: Flow<VaultEvent> = eventChannel.receiveAsFlow()

    @Volatile
    private var showWithoutNames: Boolean = false

    fun loadFiles() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                repository.prepareVault()
            } catch (e: IOException) {
                Log.e(LOG_TAG, "Cannot prepare the vault", e)
                eventChannel.send(VaultEvent.Message(R.string.msg_vault_unavailable))
                return@launch
            }
            if (showWithoutNames) {
                _files.postValue(repository.getFilesWithoutNames())
                return@launch
            }
            try {
                _files.postValue(repository.getFiles())
            } catch (e: IOException) {
                Log.e(LOG_TAG, "Cannot read the vault", e)
                eventChannel.send(VaultEvent.NamesUnreadable)
            }
        }
    }

    /** Lists the files under their storage names so that they stay reachable. */
    fun loadFilesWithoutNames() {
        showWithoutNames = true
        loadFiles()
    }

    fun importFile(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            runFileAction(R.string.msg_import_failed) { repository.importFile(uri) }
            loadFiles()
        }
    }

    fun deleteFile(file: SecureFile) {
        viewModelScope.launch(Dispatchers.IO) {
            if (runFileAction(R.string.msg_delete_failed) { repository.deleteFile(file) }) {
                eventChannel.send(VaultEvent.Message(R.string.msg_file_deleted))
            }
            loadFiles()
        }
    }

    fun exportFile(encrypted: File, destination: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val exported = runFileAction(R.string.msg_export_failed) {
                repository.exportFile(encrypted, destination)
            }
            if (exported) eventChannel.send(VaultEvent.Message(R.string.msg_exported))
        }
    }

    /**
     * Runs an operation that can fail in the storage, the other app or the Keystore, and tells
     * the user if it did. Returns whether it succeeded.
     */
    private suspend fun runFileAction(@StringRes failureTextId: Int, action: () -> Unit): Boolean {
        val failure: Exception = try {
            action()
            return true
        } catch (e: IOException) {
            e
        } catch (e: GeneralSecurityException) {
            e
        } catch (e: SecurityException) {
            e
        } catch (e: ProviderException) {
            e
        }
        Log.e(LOG_TAG, "A vault file operation failed", failure)
        eventChannel.send(VaultEvent.Message(failureTextId))
        return false
    }

    suspend fun decryptFile(file: SecureFile): File =
        withContext(Dispatchers.IO) { repository.decryptForViewing(file) }

    /** Runs on the calling thread so that it finishes before another file can be opened. */
    fun removeViewingCopies() {
        try {
            repository.clearViewingCopies()
        } catch (e: IOException) {
            Log.e(LOG_TAG, "Cannot remove decrypted copies", e)
            eventChannel.trySend(VaultEvent.Message(R.string.msg_cleanup_failed))
        }
    }
}
