package com.dhruvathaide.tiltlock.util

import com.google.crypto.tink.subtle.AesGcmHkdfStreaming
import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val KEY_ALIAS: String = "secret_tilt_key"
private const val TRANSFORMATION: String = "AES/GCM/NoPadding"
private const val IV_BYTES: Int = 12
private const val TAG_BITS: Int = 128
private const val BUFFER_BYTES: Int = 64 * 1024

/** First byte of a segmented file. A version 1.0 file starts with its IV length, 12. */
private const val SEGMENTED_FORMAT: Int = 2
private const val FILE_KEY_BYTES: Int = 32
private const val WRAPPED_KEY_BYTES: Int = FILE_KEY_BYTES + TAG_BITS / 8
private const val SEGMENT_BYTES: Int = 1 shl 20
private const val HKDF_ALGORITHM: String = "HmacSha256"
private val NO_ASSOCIATED_DATA: ByteArray = ByteArray(0)

/**
 * Each file is encrypted in segments with a key of its own, and that key is encrypted with the
 * vault key in the Keystore. The Keystore holds everything it decrypts in memory until the end,
 * so it cannot decrypt a large file itself.
 *
 * File layout: [format byte][IV][encrypted file key and tag][segments]
 * Version 1.0 layout, which stays readable: [IV length][IV][ciphertext and tag]
 */
class CryptoManager {

    private val keyStore: KeyStore = androidKeyStore()

    fun encrypt(input: InputStream, output: OutputStream) {
        val fileKey = ByteArray(FILE_KEY_BYTES).also { SecureRandom().nextBytes(it) }
        val keyCipher = Cipher.getInstance(TRANSFORMATION)
        keyCipher.init(Cipher.ENCRYPT_MODE, keyStore.aesKeyOrCreate(KEY_ALIAS))
        check(keyCipher.iv.size == IV_BYTES) { "Unexpected IV length=${keyCipher.iv.size}" }
        output.write(SEGMENTED_FORMAT)
        output.write(keyCipher.iv)
        output.write(keyCipher.doFinal(fileKey))
        // Closing writes the final segment, which is how a truncated file is detected.
        segments(fileKey).newEncryptingStream(output, NO_ASSOCIATED_DATA).use { sink ->
            input.copyTo(sink, BUFFER_BYTES)
        }
    }

    /**
     * Never creates a key: without the original one the file cannot be recovered. Output written
     * before a failure is not to be trusted, and the caller has to discard it.
     */
    fun decrypt(input: InputStream, output: OutputStream) {
        when (val format = input.read()) {
            SEGMENTED_FORMAT -> decryptSegmented(input, output)
            IV_BYTES -> decryptWhole(input, output)
            else -> throw IOException("Not a vault file, first byte=$format")
        }
    }

    private fun decryptSegmented(input: InputStream, output: OutputStream) {
        val keyCipher = vaultKeyCipher(input)
        val wrappedKey = ByteArray(WRAPPED_KEY_BYTES)
        DataInputStream(input).readFully(wrappedKey)
        val fileKey = keyCipher.doFinal(wrappedKey)
        segments(fileKey).newDecryptingStream(input, NO_ASSOCIATED_DATA).use { plaintext ->
            plaintext.copyTo(output, BUFFER_BYTES)
        }
    }

    private fun decryptWhole(input: InputStream, output: OutputStream) {
        val cipher = vaultKeyCipher(input)
        try {
            val buffer = ByteArray(BUFFER_BYTES)
            var bytesRead = input.read(buffer)
            while (bytesRead != -1) {
                cipher.update(buffer, 0, bytesRead)?.let(output::write)
                bytesRead = input.read(buffer)
            }
            cipher.doFinal()?.let(output::write)
        } catch (e: OutOfMemoryError) {
            // The only large allocation here is the Keystore's buffer, which is freed with the
            // cipher, so this is safe to report as a failed read.
            throw IOException("The file is too large to decrypt on this device", e)
        }
    }

    /** Reads the IV that comes next and returns a cipher ready to decrypt with the vault key. */
    private fun vaultKeyCipher(input: InputStream): Cipher {
        val iv = ByteArray(IV_BYTES)
        DataInputStream(input).readFully(iv)
        val key = keyStore.aesKey(KEY_ALIAS) ?: throw IOException("Vault key is missing: $KEY_ALIAS")
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        return cipher
    }

    private fun segments(fileKey: ByteArray): AesGcmHkdfStreaming =
        AesGcmHkdfStreaming(fileKey, HKDF_ALGORITHM, FILE_KEY_BYTES, SEGMENT_BYTES, 0)
}
