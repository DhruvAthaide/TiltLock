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
            // The providing app may fail in any of these ways.
            try {
                repository.importFile(uri)
            } catch (e: IOException) {
                reportImportFailure(e)
            } catch (e: GeneralSecurityException) {
                reportImportFailure(e)
            } catch (e: SecurityException) {
                reportImportFailure(e)
            } catch (e: ProviderException) {
                reportImportFailure(e)
            }
            loadFiles()
        }
    }

    private suspend fun reportImportFailure(cause: Exception) {
        Log.e(LOG_TAG, "Cannot import a file", cause)
        eventChannel.send(VaultEvent.Message(R.string.msg_import_failed))
    }

    fun deleteFile(file: SecureFile) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                repository.deleteFile(file)
                eventChannel.send(VaultEvent.Message(R.string.msg_file_deleted))
            } catch (e: IOException) {
                Log.e(LOG_TAG, "Cannot delete a vault file", e)
                eventChannel.send(VaultEvent.Message(R.string.msg_delete_failed))
            }
            loadFiles()
        }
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
