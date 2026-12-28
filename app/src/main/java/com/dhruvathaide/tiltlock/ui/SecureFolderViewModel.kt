package com.dhruvathaide.tiltlock.ui

import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import android.util.LruCache
import androidx.annotation.StringRes
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.asLiveData
import androidx.lifecycle.viewModelScope
import com.dhruvathaide.tiltlock.R
import com.dhruvathaide.tiltlock.data.ImportedFile
import com.dhruvathaide.tiltlock.data.SecureFile
import com.dhruvathaide.tiltlock.data.SecureFileRepository
import com.dhruvathaide.tiltlock.data.SizeCheck
import com.dhruvathaide.tiltlock.util.DamagedDataException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.ProviderException

private const val LOG_TAG: String = "SecureFolder"
private const val THUMBNAIL_CACHE_BYTES: Int = 8 * 1024 * 1024

/** Each thumbnail being made holds a whole file in memory. */
private const val THUMBNAILS_AT_ONCE: Int = 1

/** Something the screen has to show once. */
sealed interface VaultEvent {
    data object NamesUnreadable : VaultEvent
    data class Message(@param:StringRes val textId: Int) : VaultEvent
    data class OfferDeleteOriginal(val original: Uri, val name: String) : VaultEvent
}

class SecureFolderViewModel(
    private val repository: SecureFileRepository
) : ViewModel() {

    private val _files = MutableLiveData<List<SecureFile>>()
    val files: LiveData<List<SecureFile>> = _files

    // A channel holds events until the screen is unlocked and listening again.
    private val eventChannel = Channel<VaultEvent>(Channel.BUFFERED)
    val events: Flow<VaultEvent> = eventChannel.receiveAsFlow()

    private val runningActions = MutableStateFlow(0)
    private var loading: Job? = null

    /** True while a file is being imported, opened or exported. */
    val isBusy: LiveData<Boolean> = runningActions.map { it > 0 }.asLiveData()

    private val thumbnails = object : LruCache<String, Bitmap>(THUMBNAIL_CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    private val thumbnailDispatcher = Dispatchers.IO.limitedParallelism(THUMBNAILS_AT_ONCE)

    /** Null when there is no picture to show, and the file type icon should stay. */
    suspend fun thumbnail(file: SecureFile, targetPx: Int): Bitmap? {
        thumbnails.get(file.file.path)?.let { return it }
        val made = withContext(thumbnailDispatcher) { makeThumbnail(file, targetPx) }
        return made?.also { thumbnails.put(file.file.path, it) }
    }

    private fun makeThumbnail(file: SecureFile, targetPx: Int): Bitmap? {
        val failure: Exception = try {
            return repository.readThumbnail(file, targetPx)
        } catch (e: IOException) {
            e
        } catch (e: GeneralSecurityException) {
            e
        } catch (e: ProviderException) {
            e
        }
        Log.e(LOG_TAG, "Cannot make a thumbnail", failure)
        return null
    }

    /**
     * Call once unlocked, as listing the files decrypts their names. Does nothing if they are
     * already listed or being listed, so a failed attempt is retried.
     */
    fun loadFilesIfNeeded() {
        if (_files.value == null && loading?.isActive != true) loadFiles()
    }

    private fun loadFiles() {
        loading = viewModelScope.launch(Dispatchers.IO) {
            try {
                repository.prepareVault()
            } catch (e: IOException) {
                Log.e(LOG_TAG, "Cannot prepare the vault", e)
                eventChannel.send(VaultEvent.Message(R.string.msg_vault_unavailable))
                return@launch
            }
            try {
                _files.postValue(repository.getFiles())
            } catch (e: DamagedDataException) {
                Log.e(LOG_TAG, "The file names are damaged", e)
                eventChannel.send(VaultEvent.NamesUnreadable)
            } catch (e: IOException) {
                Log.e(LOG_TAG, "Cannot read the vault", e)
                eventChannel.send(VaultEvent.Message(R.string.msg_vault_unavailable))
            }
        }
    }

    /** Gives up on unreadable names, so that the files can be listed and managed again. */
    fun continueWithoutNames() {
        viewModelScope.launch(Dispatchers.IO) {
            runFileAction(R.string.msg_vault_unavailable) { repository.setAsideDamagedNames() }
                ?: return@launch
            loadFiles()
        }
    }

    fun importFile(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val imported = whileBusy {
                runFileAction(R.string.msg_import_failed) { repository.importFile(uri) }
            }
            loadFiles()
            if (imported != null) reportImport(uri, imported)
        }
    }

    /** Deleting the original is offered only when the copy is known to be all of it. */
    private suspend fun reportImport(original: Uri, imported: ImportedFile) {
        when (imported.sizeCheck) {
            SizeCheck.MATCHES -> offerToDeleteOriginal(original, imported.name)
            SizeCheck.UNKNOWN ->
                eventChannel.send(VaultEvent.Message(R.string.msg_imported_original_kept))
            SizeCheck.DIFFERS ->
                eventChannel.send(VaultEvent.Message(R.string.msg_imported_size_differs))
        }
    }

    private suspend fun offerToDeleteOriginal(original: Uri, name: String) {
        val canDelete = runFileAction(R.string.msg_imported_original_kept) {
            repository.supportsDelete(original)
        } ?: return
        val event = if (canDelete) {
            VaultEvent.OfferDeleteOriginal(original, name)
        } else {
            VaultEvent.Message(R.string.msg_imported_original_kept)
        }
        eventChannel.send(event)
    }

    fun deleteOriginal(original: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            runFileAction(R.string.msg_original_delete_failed) { repository.deleteOriginal(original) }
                ?: return@launch
            eventChannel.send(VaultEvent.Message(R.string.msg_original_deleted))
        }
    }

    fun deleteFile(file: SecureFile) {
        viewModelScope.launch(Dispatchers.IO) {
            val deleted = runFileAction(R.string.msg_delete_failed) { repository.deleteFile(file) }
            if (deleted != null) eventChannel.send(VaultEvent.Message(R.string.msg_file_deleted))
            loadFiles()
        }
    }

    fun exportFile(encrypted: File, destination: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            whileBusy {
                runFileAction(R.string.msg_export_failed) {
                    repository.exportFile(encrypted, destination)
                }
            } ?: return@launch
            eventChannel.send(VaultEvent.Message(R.string.msg_exported))
        }
    }

    /** The picker has already created the file, which would pass for a finished export. */
    fun discardExportDestination(destination: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            runFileAction(R.string.msg_empty_file_left) { repository.deleteIfEmpty(destination) }
        }
    }

    private suspend fun <T> whileBusy(action: suspend () -> T): T {
        runningActions.update { it + 1 }
        try {
            return action()
        } finally {
            runningActions.update { it - 1 }
        }
    }

    /**
     * Runs an operation that can fail in the storage, the other app or the Keystore. Returns its
     * result, or tells the user and returns null if it failed.
     */
    private suspend fun <T : Any> runFileAction(@StringRes failureTextId: Int, action: () -> T): T? {
        val failure: Exception = try {
            return action()
        } catch (e: IOException) {
            e
        } catch (e: GeneralSecurityException) {
            e
        } catch (e: SecurityException) {
            e
        } catch (e: ProviderException) {
            e
        } catch (e: IllegalArgumentException) {
            e
        } catch (e: UnsupportedOperationException) {
            e
        }
        Log.e(LOG_TAG, "A vault file operation failed", failure)
        eventChannel.send(VaultEvent.Message(failureTextId))
        return null
    }

    /** The copy is deleted here if the caller is gone by the time it is ready. */
    suspend fun decryptFile(file: SecureFile): File {
        var copy: File? = null
        var delivered = false
        try {
            whileBusy {
                withContext(Dispatchers.IO) {
                    copy = repository.decryptForViewing(file) { ensureActive() }
                }
            }
            delivered = true
            return checkNotNull(copy) { "No copy was made of ${file.file.path}" }
        } finally {
            if (!delivered) copy?.delete()
        }
    }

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
