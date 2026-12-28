package com.dhruvathaide.tiltlock.util

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val KEY_ALIAS: String = "secret_tilt_key"
private const val KEYSTORE_PROVIDER: String = "AndroidKeyStore"
private const val TRANSFORMATION: String = "AES/GCM/NoPadding"
private const val IV_BYTES: Int = 12
private const val TAG_BITS: Int = 128
private const val BUFFER_BYTES: Int = 64 * 1024

private val KEY_CREATION_LOCK: Any = Any()

/** File layout: [1 byte IV length][IV][ciphertext and tag]. */
class CryptoManager {

    private val keyStore: KeyStore =
        KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }

    fun encrypt(input: InputStream, output: OutputStream) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, keyForEncryption())
        output.write(cipher.iv.size)
        output.write(cipher.iv)
        transform(cipher, input, output)
    }

    /** Never creates a key: without the original one the file cannot be recovered. */
    fun decrypt(input: InputStream, output: OutputStream) {
        val ivSize = input.read()
        if (ivSize != IV_BYTES) throw IOException("Not a vault file, IV length=$ivSize")
        val iv = ByteArray(IV_BYTES)
        DataInputStream(input).readFully(iv)
        val key = existingKey() ?: throw IOException("Vault key is missing: $KEY_ALIAS")
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        transform(cipher, input, output)
    }

    private fun transform(cipher: Cipher, input: InputStream, output: OutputStream) {
        val buffer = ByteArray(BUFFER_BYTES)
        var bytesRead = input.read(buffer)
        while (bytesRead != -1) {
            cipher.update(buffer, 0, bytesRead)?.let(output::write)
            bytesRead = input.read(buffer)
        }
        cipher.doFinal()?.let(output::write)
    }

    private fun existingKey(): SecretKey? =
        (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey

    /** Locked, because a second key under the same alias would orphan files using the first. */
    private fun keyForEncryption(): SecretKey =
        synchronized(KEY_CREATION_LOCK) { existingKey() ?: createKey() }

    private fun createKey(): SecretKey {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }
}
