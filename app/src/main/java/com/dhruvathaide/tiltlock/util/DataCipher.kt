package com.dhruvathaide.tiltlock.util

import android.util.Base64
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec

/** Separate from the vault key, so that nothing done to records can affect the files. */
private const val DATA_KEY_ALIAS: String = "tiltlock_data_key"
private const val TRANSFORMATION: String = "AES/GCM/NoPadding"
private const val VERSION: Byte = 1
private const val IV_BYTES: Int = 12
private const val TAG_BITS: Int = 128

/** A stored record is not one this app can ever read again. */
class DamagedDataException(message: String, cause: Throwable?) : IOException(message, cause)

/**
 * Encrypts the small records the app stores about its user. [label] names the record and is
 * authenticated, so one sealed record cannot be passed off as another.
 *
 * Every failure is an IOException. [DamagedDataException] means the record is lost; any other
 * one comes from the Keystore and may succeed when tried again.
 *
 * Layout: [version byte][IV][ciphertext and tag]
 */
class DataCipher {

    private val keyStore: KeyStore by lazy { androidKeyStore() }

    fun seal(plaintext: ByteArray, label: String): ByteArray = withKeystore(label) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, keyStore.aesKeyOrCreate(DATA_KEY_ALIAS))
        cipher.updateAAD(label.encodeToByteArray())
        val encrypted = cipher.doFinal(plaintext)
        check(cipher.iv.size == IV_BYTES) { "Unexpected IV length=${cipher.iv.size}" }
        byteArrayOf(VERSION) + cipher.iv + encrypted
    }

    fun open(sealed: ByteArray, label: String): ByteArray {
        if (sealed.size <= 1 + IV_BYTES || sealed[0] != VERSION) {
            throw DamagedDataException("Not a sealed record: $label, size=${sealed.size}", null)
        }
        return withKeystore(label) {
            val key = keyStore.aesKey(DATA_KEY_ALIAS)
                ?: throw DamagedDataException("The key for $label is missing", null)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, sealed, 1, IV_BYTES))
            cipher.updateAAD(label.encodeToByteArray())
            try {
                cipher.doFinal(sealed, 1 + IV_BYTES, sealed.size - 1 - IV_BYTES)
            } catch (e: AEADBadTagException) {
                throw DamagedDataException("The record has been altered: $label", e)
            }
        }
    }

    /** [seal] as text, for storage in preferences. */
    fun sealText(text: String, label: String): String =
        Base64.encodeToString(seal(text.encodeToByteArray(), label), Base64.NO_WRAP)

    fun openText(sealed: String, label: String): String {
        val bytes = try {
            Base64.decode(sealed, Base64.NO_WRAP)
        } catch (e: IllegalArgumentException) {
            throw DamagedDataException("Not a sealed record: $label", e)
        }
        return open(bytes, label).decodeToString()
    }

    private fun <T> withKeystore(label: String, action: () -> T): T {
        val failure: Exception = try {
            return action()
        } catch (e: GeneralSecurityException) {
            e
        } catch (e: ProviderException) {
            e
        }
        throw IOException("The Keystore failed for $label", failure)
    }
}
