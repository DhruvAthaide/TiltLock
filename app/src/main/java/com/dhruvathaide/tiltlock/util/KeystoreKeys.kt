package com.dhruvathaide.tiltlock.util

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

private const val KEYSTORE_PROVIDER: String = "AndroidKeyStore"
private const val KEY_BITS: Int = 256

private val KEY_CREATION_LOCK: Any = Any()

/** AES-GCM keys that are generated inside the Android Keystore and never leave it. */
fun androidKeyStore(): KeyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }

fun KeyStore.aesKey(alias: String): SecretKey? =
    (getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.secretKey

/** Locked, because a second key under the same alias would orphan data using the first. */
fun KeyStore.aesKeyOrCreate(alias: String): SecretKey =
    synchronized(KEY_CREATION_LOCK) { aesKey(alias) ?: createAesKey(alias) }

private fun createAesKey(alias: String): SecretKey {
    val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
    val spec = KeyGenParameterSpec.Builder(
        alias,
        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
    )
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setKeySize(KEY_BITS)
        .build()
    generator.init(spec)
    return generator.generateKey()
}
