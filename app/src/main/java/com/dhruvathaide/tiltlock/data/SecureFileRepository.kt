package com.dhruvathaide.tiltlock.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.dhruvathaide.tiltlock.util.CryptoManager
import java.io.File
import java.io.IOException
import java.util.UUID

data class SecureFile(
    val name: String,
    val file: File,
    val isImage: Boolean
)

private val VAULT_LOCK: Any = Any()

class SecureFileRepository(private val context: Context) {

    private val crypto = CryptoManager()
    private val metadata = MetadataStore(context.filesDir)

    /** Brings storage up to date. Call before the first listing. */
    fun prepareVault() {
        // The lock keeps a running import's partial file from being removed.
        synchronized(VAULT_LOCK) {
            migrateLegacyVault(context.filesDir)
            clearPartialImports(context.filesDir)
        }
    }

    fun getFiles(): List<SecureFile> = listVaultFiles(metadata.read())

    /** For damaged metadata, on the user's request: lists files under their storage names. */
    fun getFilesWithoutNames(): List<SecureFile> = listVaultFiles(emptyMap())

    private fun listVaultFiles(names: Map<String, String>): List<SecureFile> =
        listStoredFiles(context.filesDir)
            .map { file ->
                val originalName = names[file.name] ?: file.name
                SecureFile(
                    name = originalName,
                    file = file,
                    isImage = isImageFile(originalName)
                )
            }.sortedByDescending { it.file.lastModified() }

    /** Encrypts into a partial file first, so that a failed import never appears in the vault. */
    fun importFile(uri: Uri) {
        synchronized(VAULT_LOCK) {
            val originalName = displayName(uri)
            val storageName = UUID.randomUUID().toString()
            val directory = ensureDirectory(vaultDir(context.filesDir))
            val partial = partialFile(context.filesDir, storageName)
            val source = context.contentResolver.openInputStream(uri)
                ?: throw IOException("Cannot open the file to import: $uri")
            var completed = false
            try {
                source.use { input -> partial.outputStream().use { crypto.encrypt(input, it) } }
                metadata.update { it + (storageName to originalName) }
                if (!partial.renameTo(File(directory, storageName))) {
                    throw IOException("Cannot finish the import: ${partial.path}")
                }
                completed = true
            } finally {
                if (!completed) partial.delete()
            }
        }
    }

    /** Writes a plaintext copy for another app to open. [clearViewingCopies] removes it. */
    fun decryptForViewing(secureFile: SecureFile): File {
        // Keep the extension so that viewers can tell what kind of file it is. It comes from
        // the providing app, so only letters and digits are allowed into the path.
        val extension = secureFile.name.substringAfterLast('.', "").filter { it.isLetterOrDigit() }
        val suffix = if (extension.isEmpty()) ".bin" else ".$extension"
        val target = File.createTempFile("view_", suffix, ensureDirectory(viewerDir(context.cacheDir)))
        var completed = false
        try {
            secureFile.file.inputStream().use { input ->
                target.outputStream().use { crypto.decrypt(input, it) }
            }
            completed = true
            return target
        } finally {
            // A failed authentication still leaves unverified plaintext behind.
            if (!completed) target.delete()
        }
    }

    /** Writes the plaintext to a document the user chose. A failed export removes it again. */
    fun exportFile(encrypted: File, destination: Uri) {
        try {
            val sink = context.contentResolver.openOutputStream(destination, "wt")
                ?: throw IOException("Cannot open the export destination: $destination")
            sink.use { output -> encrypted.inputStream().use { crypto.decrypt(it, output) } }
        } catch (failure: Exception) {
            // Catches everything only to remove the half written document, then rethrows.
            try {
                DocumentsContract.deleteDocument(context.contentResolver, destination)
            } catch (cleanup: Exception) {
                failure.addSuppressed(cleanup)
            }
            throw failure
        }
    }

    fun clearViewingCopies() {
        clearDecryptedFiles(context.cacheDir)
    }

    private fun displayName(uri: Uri): String {
        val columns = arrayOf(OpenableColumns.DISPLAY_NAME)
        val cursor = context.contentResolver.query(uri, columns, null, null, null)
            ?: throw IOException("No file information for: $uri")
        return cursor.use {
            if (!it.moveToFirst()) throw IOException("Empty file information for: $uri")
            it.getString(0) ?: throw IOException("The file has no name: $uri")
        }
    }

    private fun isImageFile(name: String): Boolean {
        val lower = name.lowercase()
        return lower.endsWith(".jpg") || lower.endsWith(".png") || lower.endsWith(".jpeg") || lower.endsWith(".webp")
    }

    fun deleteFile(secureFile: SecureFile) {
        // Read first: if the names are unreadable the record cannot be removed either.
        metadata.read()
        if (secureFile.file.exists() && !secureFile.file.delete()) {
            throw IOException("Cannot delete vault file: ${secureFile.file.path}")
        }
        metadata.update { it - secureFile.file.name }
    }
}
