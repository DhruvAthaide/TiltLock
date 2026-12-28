package com.dhruvathaide.tiltlock.data

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.dhruvathaide.tiltlock.util.CryptoManager
import com.dhruvathaide.tiltlock.util.DataCipher
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.io.RandomAccessFile
import java.util.UUID

data class SecureFile(
    val name: String,
    val file: File,
    val isImage: Boolean
)

/** How the size of the stored copy compares with what the source app reported. */
enum class SizeCheck {
    MATCHES, DIFFERS, UNKNOWN
}

data class ImportedFile(val name: String, val sizeCheck: SizeCheck)

private val VAULT_LOCK: Any = Any()

/** A thumbnail needs the whole file in memory, so larger ones keep the icon. */
private const val MAX_THUMBNAIL_SOURCE_BYTES: Long = 20L * 1024 * 1024

/** Guarded by [VAULT_LOCK]. Partial files made by this process belong to running imports. */
private var clearedOldPartialImports: Boolean = false

private class ByteCounter : OutputStream() {
    var count: Long = 0L
        private set

    override fun write(byte: Int) {
        count++
    }

    override fun write(bytes: ByteArray, offset: Int, length: Int) {
        count += length
    }
}

/** Passes writes on for as long as [check] allows, which is how a long decryption is stopped. */
private class CheckedOutputStream(
    private val sink: OutputStream,
    private val check: () -> Unit
) : OutputStream() {
    override fun write(byte: Int) {
        check()
        sink.write(byte)
    }

    override fun write(bytes: ByteArray, offset: Int, length: Int) {
        check()
        sink.write(bytes, offset, length)
    }
}

class SecureFileRepository(private val context: Context) {

    private val crypto = CryptoManager()
    private val metadata = MetadataStore(context.filesDir, DataCipher())

    /** Brings storage up to date. Call before the first listing. */
    fun prepareVault() {
        synchronized(VAULT_LOCK) {
            migrateLegacyVault(context.filesDir)
            metadata.encryptIfPlain()
            if (!clearedOldPartialImports) {
                clearPartialImports(context.filesDir)
                clearedOldPartialImports = true
            }
        }
    }

    /** Files whose name is not on record are listed under their storage names. */
    fun getFiles(): List<SecureFile> {
        val names = metadata.read()
        return listStoredFiles(context.filesDir)
            .map { file ->
                val originalName = names[file.name] ?: file.name
                SecureFile(
                    name = originalName,
                    file = file,
                    isImage = isImageFile(originalName)
                )
            }.sortedByDescending { it.file.lastModified() }
    }

    /** For damaged metadata, on the user's request. */
    fun setAsideDamagedNames() {
        metadata.setAsideIfDamaged()
    }

    /**
     * Encrypts into a partial file first, so that a failed import never appears in the vault.
     * The copy is decrypted once before it is listed, to prove that it can be read back.
     */
    fun importFile(uri: Uri): ImportedFile {
        // Before the partial file exists, so that the one-time cleanup cannot remove it.
        prepareVault()
        val originalName = displayName(uri)
        // Asked before copying: access to the source can end while a large file is copied.
        val reportedBytes = reportedSize(uri)
        val storageName = UUID.randomUUID().toString()
        val directory = ensureDirectory(vaultDir(context.filesDir))
        val partial = partialFile(context.filesDir, storageName)
        val source = context.contentResolver.openInputStream(uri)
            ?: throw IOException("Cannot open the file to import: ${uri.authority}")
        var completed = false
        try {
            source.use { input -> partial.outputStream().use { crypto.encrypt(input, it) } }
            // On disk before it is listed: the user may delete the original next.
            RandomAccessFile(partial, "rw").use { it.fd.sync() }
            val verifiedBytes = verify(partial)
            metadata.update { it + (storageName to originalName) }
            if (!partial.renameTo(File(directory, storageName))) {
                throw IOException("Cannot finish the import: ${partial.path}")
            }
            completed = true
            return ImportedFile(originalName, compareSizes(reportedBytes, verifiedBytes))
        } finally {
            if (!completed) partial.delete()
        }
    }

    private fun compareSizes(reportedBytes: Long?, storedBytes: Long): SizeCheck = when (reportedBytes) {
        null -> SizeCheck.UNKNOWN
        storedBytes -> SizeCheck.MATCHES
        else -> SizeCheck.DIFFERS
    }

    /** Decrypts the whole file, which checks its integrity, and returns the plaintext size. */
    private fun verify(encrypted: File): Long {
        val counter = ByteCounter()
        encrypted.inputStream().use { crypto.decrypt(it, counter) }
        return counter.count
    }

    private fun reportedSize(uri: Uri): Long? {
        val columns = arrayOf(OpenableColumns.SIZE)
        val cursor = context.contentResolver.query(uri, columns, null, null, null)
            ?: throw IOException("No file information for: ${uri.authority}")
        return cursor.use { if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else null }
    }

    fun supportsDelete(original: Uri): Boolean {
        if (!DocumentsContract.isDocumentUri(context, original)) return false
        val columns = arrayOf(DocumentsContract.Document.COLUMN_FLAGS)
        val cursor = context.contentResolver.query(original, columns, null, null, null)
            ?: throw IOException("No file information for: ${original.authority}")
        return cursor.use {
            it.moveToFirst() && it.getInt(0) and DocumentsContract.Document.FLAG_SUPPORTS_DELETE != 0
        }
    }

    fun deleteOriginal(original: Uri) {
        if (!DocumentsContract.deleteDocument(context.contentResolver, original)) {
            throw IOException("The provider did not delete: ${original.authority}")
        }
    }

    /**
     * Writes a plaintext copy for another app to open. [clearViewingCopies] removes it.
     * [checkStillWanted] runs before each write and throws to abandon the copy.
     */
    fun decryptForViewing(secureFile: SecureFile, checkStillWanted: () -> Unit): File {
        // Keep the extension so that viewers can tell what kind of file it is. It comes from
        // the providing app, so only letters and digits are allowed into the path.
        val extension = secureFile.name.substringAfterLast('.', "").filter { it.isLetterOrDigit() }
        val suffix = if (extension.isEmpty()) ".bin" else ".$extension"
        val target = File.createTempFile("view_", suffix, ensureDirectory(viewerDir(context.cacheDir)))
        var completed = false
        try {
            secureFile.file.inputStream().use { input ->
                target.outputStream().use {
                    crypto.decrypt(input, CheckedOutputStream(it, checkStillWanted))
                }
            }
            completed = true
            return target
        } finally {
            // A failed authentication still leaves unverified plaintext behind.
            if (!completed) target.delete()
        }
    }

    /** Decrypted in memory only. Null if the file is very large or is not a readable image. */
    fun readThumbnail(secureFile: SecureFile, targetPx: Int): Bitmap? {
        if (secureFile.file.length() > MAX_THUMBNAIL_SOURCE_BYTES) return null
        // Sized up front: growing by doubling would hold far more than the file at its peak.
        val plaintext = ByteArrayOutputStream(secureFile.file.length().toInt())
        secureFile.file.inputStream().use { crypto.decrypt(it, plaintext) }
        return decodeThumbnail(plaintext.toByteArray(), targetPx)
    }

    /** Writes the plaintext to a document the user chose. A failed export removes it again. */
    fun exportFile(encrypted: File, destination: Uri) {
        try {
            val sink = context.contentResolver.openOutputStream(destination, "wt")
                ?: throw IOException("Cannot open the export destination: ${destination.authority}")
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

    /** Removes a document only if it has no content, so an existing file is never lost. */
    fun deleteIfEmpty(document: Uri) {
        if (reportedSize(document) != 0L) return
        if (!DocumentsContract.deleteDocument(context.contentResolver, document)) {
            throw IOException("The provider did not delete the empty document: ${document.authority}")
        }
    }

    fun clearViewingCopies() {
        clearDecryptedFiles(context.cacheDir)
    }

    private fun displayName(uri: Uri): String {
        val columns = arrayOf(OpenableColumns.DISPLAY_NAME)
        val cursor = context.contentResolver.query(uri, columns, null, null, null)
            ?: throw IOException("No file information for: ${uri.authority}")
        return cursor.use {
            if (!it.moveToFirst()) throw IOException("Empty file information for: ${uri.authority}")
            it.getString(0) ?: throw IOException("The file has no name: ${uri.authority}")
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
