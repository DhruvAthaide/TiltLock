package com.dhruvathaide.tiltlock

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.media.ExifInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.dhruvathaide.tiltlock.data.NAMES_LABEL
import com.dhruvathaide.tiltlock.data.SecureFileRepository
import com.dhruvathaide.tiltlock.data.decodeThumbnail
import com.dhruvathaide.tiltlock.data.vaultDir
import com.dhruvathaide.tiltlock.util.CryptoManager
import com.dhruvathaide.tiltlock.util.DataCipher
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.security.DigestOutputStream
import java.security.KeyStore
import java.security.MessageDigest
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.SecretKey
import kotlin.random.Random

private const val MEGABYTE: Int = 1024 * 1024

/** Bytes before the segments: format byte, IV, and the encrypted file key with its tag. */
private const val FILE_KEY_HEADER_BYTES: Long = 1L + 12 + 48

/** Gives out [size] bytes without holding them. Each depends only on its position. */
private class GeneratedStream(private val size: Long) : InputStream() {
    private var produced: Long = 0L

    private fun byteAt(position: Long): Byte = (position * 131 + (position ushr 10)).toByte()

    override fun read(): Int = if (produced == size) -1 else byteAt(produced++).toInt() and 0xff

    override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
        if (produced == size) return -1
        val count = minOf(length.toLong(), size - produced).toInt()
        for (index in 0 until count) bytes[offset + index] = byteAt(produced + index)
        produced += count
        return count
    }
}

private class DiscardingStream : OutputStream() {
    override fun write(byte: Int) = Unit
    override fun write(bytes: ByteArray, offset: Int, length: Int) = Unit
}

/** Gives the repository folders of its own, so that a test run never touches a real vault. */
private class SandboxContext(base: Context, private val root: File) : ContextWrapper(base) {
    override fun getFilesDir(): File = File(root, "files").apply { mkdirs() }
    override fun getCacheDir(): File = File(root, "cache").apply { mkdirs() }
}

/** Runs against the real Android Keystore, with files in a scratch folder. */
@RunWith(AndroidJUnit4::class)
class VaultInstrumentedTest {

    private val appContext: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val scratch = File(appContext.cacheDir, "vault-test")
    private val context: Context = SandboxContext(appContext, scratch)
    private val crypto = CryptoManager()

    @After
    fun removeTestFiles() {
        scratch.deleteRecursively()
    }

    private fun scratchFile(name: String): File {
        scratch.mkdirs()
        return File(scratch, name)
    }

    private fun encryptGenerated(size: Long): File {
        val encrypted = scratchFile("encrypted-$size")
        encrypted.outputStream().use { crypto.encrypt(GeneratedStream(size), it) }
        return encrypted
    }

    private fun digestOf(write: (OutputStream) -> Unit): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        DigestOutputStream(DiscardingStream(), digest).use(write)
        return digest.digest()
    }

    @Test
    fun aFileLargerThanTheHeapComesBackUnchanged() {
        val size = Runtime.getRuntime().maxMemory() + 16L * MEGABYTE
        val encrypted = encryptGenerated(size)

        val expected = digestOf { GeneratedStream(size).copyTo(it) }
        val actual = digestOf { output -> encrypted.inputStream().use { crypto.decrypt(it, output) } }

        assertArrayEquals(expected, actual)
    }

    @Test
    fun anEmptyFileComesBackEmpty() {
        val encrypted = encryptGenerated(0L)
        val plaintext = ByteArrayOutputStream()

        encrypted.inputStream().use { crypto.decrypt(it, plaintext) }

        assertEquals(0, plaintext.size())
    }

    @Test
    fun aFileCutAtASegmentBoundaryIsRejected() {
        val encrypted = encryptGenerated(3L * MEGABYTE)
        RandomAccessFile(encrypted, "rw").use { it.setLength(FILE_KEY_HEADER_BYTES + MEGABYTE) }

        assertThrows(IOException::class.java) {
            encrypted.inputStream().use { crypto.decrypt(it, DiscardingStream()) }
        }
    }

    @Test
    fun aVersionOneFileIsStillReadable() {
        val content = Random(1).nextBytes(3 * MEGABYTE)

        val plaintext = ByteArrayOutputStream()
        crypto.decrypt(ByteArrayInputStream(versionOneFile(content)), plaintext)

        assertArrayEquals(content, plaintext.toByteArray())
    }

    @Test
    fun aVersionOneVaultIsMovedAndKeepsItsNames() {
        val storageName = UUID.randomUUID().toString()
        val content = "saved by version 1.0".encodeToByteArray()
        val legacy = File(context.filesDir, storageName).apply { writeBytes(versionOneFile(content)) }
        val moved = File(vaultDir(context.filesDir), storageName)
        val metadata = File(context.filesDir, "metadata.json")
        metadata.writeText("""{"$storageName":"note.txt"}""")
        val repository = SecureFileRepository(context)

        repository.prepareVault()
        val stored = repository.getFiles().single { it.file.name == storageName }
        val copy = repository.decryptForViewing(stored) {}

        assertEquals("note.txt", stored.name)
        assertFalse("note.txt" in metadata.readBytes().decodeToString())
        assertEquals(moved, stored.file)
        assertArrayEquals(content, copy.readBytes())
    }

    @Test
    fun aDamagedNameListIsSetAsideAndKept() {
        val metadata = File(context.filesDir, "metadata.json")
        metadata.writeText("{\"cut off")
        val repository = SecureFileRepository(context)
        repository.prepareVault()
        assertThrows(IOException::class.java) { repository.getFiles() }

        repository.setAsideDamagedNames()
        repository.getFiles()

        val kept = context.filesDir.listFiles().orEmpty()
            .single { it.name.startsWith("metadata.json.damaged-") }
        val keptText = DataCipher().open(kept.readBytes(), NAMES_LABEL).decodeToString()
        assertEquals("{\"cut off", keptText)
    }

    @Test
    fun aSidewaysPhotoGetsAnUprightSmallThumbnail() {
        val photo = scratchFile("sideways.jpg")
        photo.outputStream().use {
            Bitmap.createBitmap(1600, 800, Bitmap.Config.ARGB_8888)
                .compress(Bitmap.CompressFormat.JPEG, 90, it)
        }
        ExifInterface(photo.path).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            saveAttributes()
        }

        val thumbnail = checkNotNull(decodeThumbnail(photo.readBytes(), 100))

        assertEquals(100, thumbnail.width)
        assertEquals(200, thumbnail.height)
        assertTrue(decodeThumbnail("not an image".encodeToByteArray(), 100) == null)
    }

    /** Writes the layout version 1.0 used: IV length, IV, then ciphertext from the vault key. */
    private fun versionOneFile(content: ByteArray): ByteArray {
        // Encrypting once makes sure that the vault key exists.
        crypto.encrypt(ByteArrayInputStream(ByteArray(0)), DiscardingStream())
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val key = (keyStore.getEntry("secret_tilt_key", null) as KeyStore.SecretKeyEntry).secretKey
        val cipher = encryptingCipher(key)
        return byteArrayOf(cipher.iv.size.toByte()) + cipher.iv + cipher.doFinal(content)
    }

    private fun encryptingCipher(key: SecretKey): Cipher =
        Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key) }
}
