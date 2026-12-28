package com.dhruvathaide.tiltlock.data

import android.util.AtomicFile
import android.util.Log
import com.dhruvathaide.tiltlock.util.DamagedDataException
import com.dhruvathaide.tiltlock.util.DataCipher
import com.google.gson.Gson
import com.google.gson.JsonParseException
import com.google.gson.reflect.TypeToken
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.lang.reflect.Type

private const val LOG_TAG: String = "MetadataStore"

const val METADATA_FILE_NAME: String = "metadata.json"

/** Names the sealed record, see [DataCipher]. */
const val NAMES_LABEL: String = "names"

/** Version 1.0 wrote the names as a JSON object in the clear, which starts with this. */
private const val PLAIN_FIRST_BYTE: Byte = '{'.code.toByte()

private val METADATA_LOCK: Any = Any()

/**
 * Maps storage name to original name, encrypted on disk. Writes are atomic and serialised
 * across instances.
 */
class MetadataStore(filesDir: File, private val cipher: DataCipher) {

    private val file: AtomicFile = AtomicFile(File(filesDir, METADATA_FILE_NAME))
    private val gson: Gson = Gson()
    private val mapType: Type = object : TypeToken<Map<String, String>>() {}.type

    /** Throws IOException if the names exist but cannot be read, rather than reporting none. */
    fun read(): Map<String, String> = synchronized(METADATA_LOCK) { readUnlocked() }

    fun update(transform: (Map<String, String>) -> Map<String, String>) {
        synchronized(METADATA_LOCK) { write(transform(readUnlocked())) }
    }

    /** Encrypts a list found unencrypted. A damaged one is left for [read] to report. */
    fun encryptIfPlain() {
        synchronized(METADATA_LOCK) {
            val bytes = readStored() ?: return
            if (bytes.firstOrNull() != PLAIN_FIRST_BYTE) return
            val entries = try {
                parse(bytes)
            } catch (e: DamagedDataException) {
                Log.e(LOG_TAG, "The unencrypted name list is damaged", e)
                return
            }
            write(entries)
        }
    }

    /**
     * Moves a damaged list out of the way so that a new one can be started. The old one is
     * kept, encrypted, and a readable list is left alone.
     */
    fun setAsideIfDamaged() {
        synchronized(METADATA_LOCK) {
            try {
                readUnlocked()
            } catch (damage: DamagedDataException) {
                keepAside(damage)
            }
        }
    }

    private fun keepAside(damage: DamagedDataException) {
        val kept = File("${file.baseFile.path}.damaged-${System.currentTimeMillis()}")
        val bytes = checkNotNull(readStored()) { "No name list to set aside: ${file.baseFile.path}" }
        if (bytes.firstOrNull() == PLAIN_FIRST_BYTE) {
            // On disk before the only other copy of it is removed.
            FileOutputStream(kept).use { stream ->
                stream.write(cipher.seal(bytes, NAMES_LABEL))
                stream.fd.sync()
            }
            file.delete()
        } else if (!file.baseFile.renameTo(kept)) {
            throw IOException("Cannot set aside: ${file.baseFile.path}", damage)
        }
    }

    private fun readStored(): ByteArray? = try {
        file.readFully()
    } catch (e: FileNotFoundException) {
        null
    }

    private fun readUnlocked(): Map<String, String> {
        val bytes = readStored() ?: return emptyMap()
        val plain = bytes.firstOrNull() == PLAIN_FIRST_BYTE
        return parse(if (plain) bytes else cipher.open(bytes, NAMES_LABEL))
    }

    private fun parse(json: ByteArray): Map<String, String> {
        val parsed: Map<String, String>? = try {
            gson.fromJson(json.decodeToString(), mapType)
        } catch (e: JsonParseException) {
            throw DamagedDataException("Vault metadata is damaged: ${file.baseFile.path}", e)
        }
        return parsed
            ?: throw DamagedDataException("Vault metadata is empty: ${file.baseFile.path}", null)
    }

    private fun write(entries: Map<String, String>) {
        // Sealed before the file is opened, so that a Keystore failure changes nothing.
        val sealed = cipher.seal(gson.toJson(entries).encodeToByteArray(), NAMES_LABEL)
        val stream = file.startWrite()
        try {
            stream.write(sealed)
            file.finishWrite(stream)
        } catch (e: IOException) {
            file.failWrite(stream)
            throw e
        }
    }
}
