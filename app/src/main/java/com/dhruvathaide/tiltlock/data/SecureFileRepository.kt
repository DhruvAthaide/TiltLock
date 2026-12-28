package com.dhruvathaide.tiltlock.data

import android.content.Context
import android.net.Uri
import com.dhruvathaide.tiltlock.util.CryptoManager
import java.io.File
import java.io.FileOutputStream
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
        synchronized(VAULT_LOCK) { migrateLegacyVault(context.filesDir) }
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

    fun importFile(uri: Uri) {
        val returnCursor = context.contentResolver.query(uri, null, null, null, null)
        val nameIndex = returnCursor?.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
        returnCursor?.moveToFirst()
        val originalName = if (nameIndex != null && nameIndex >= 0) {
            returnCursor.getString(nameIndex)
        } else {
            "Unknown_File" + getExtension(uri)
        }
        returnCursor?.close()

        val inputStream = context.contentResolver.openInputStream(uri) ?: return
        // Use a random UUID for the storage filename to be safe/secure
        // But keep extension for some basic recovery if metadata is lost? 
        // Better to obfuscate.
        val storageName = UUID.randomUUID().toString()
        val file = File(ensureDirectory(vaultDir(context.filesDir)), storageName)
        
        try {
            val outputStream = FileOutputStream(file)
            crypto.encrypt(inputStream, outputStream)
            inputStream.close()
            outputStream.close()
            
            // Save metadata
            metadata.update { it + (storageName to originalName) }

        } catch (e: Exception) {
            e.printStackTrace()
            // Cleanup
            if (file.exists()) file.delete()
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

    fun clearViewingCopies() {
        clearDecryptedFiles(context.cacheDir)
    }

    private fun getExtension(uri: Uri): String {
        val mimeType = context.contentResolver.getType(uri)
        return if (mimeType != null) {
            val ext = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType)
            if (ext != null) ".$ext" else ""
        } else {
            ""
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
