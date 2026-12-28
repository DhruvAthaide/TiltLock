package com.dhruvathaide.tiltlock.data

import android.util.AtomicFile
import com.google.gson.Gson
import com.google.gson.JsonParseException
import com.google.gson.reflect.TypeToken
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.lang.reflect.Type

const val METADATA_FILE_NAME: String = "metadata.json"

private val METADATA_LOCK: Any = Any()

/** Maps storage name to original name. Writes are atomic and serialised across instances. */
class MetadataStore(filesDir: File) {

    private val file: AtomicFile = AtomicFile(File(filesDir, METADATA_FILE_NAME))
    private val gson: Gson = Gson()
    private val mapType: Type = object : TypeToken<Map<String, String>>() {}.type

    /** Throws IOException if the names exist but cannot be read, rather than reporting none. */
    fun read(): Map<String, String> = synchronized(METADATA_LOCK) { readUnlocked() }

    fun update(transform: (Map<String, String>) -> Map<String, String>) {
        synchronized(METADATA_LOCK) { write(transform(readUnlocked())) }
    }

    /**
     * Moves an unreadable file out of the way so that a new list can be started. The file is
     * kept, and a readable one is left alone.
     */
    fun setAsideIfDamaged() {
        synchronized(METADATA_LOCK) {
            try {
                readUnlocked()
            } catch (damage: IOException) {
                val kept = File("${file.baseFile.path}.damaged-${System.currentTimeMillis()}")
                if (!file.baseFile.renameTo(kept)) {
                    throw IOException("Cannot set aside: ${file.baseFile.path}", damage)
                }
            }
        }
    }

    private fun readUnlocked(): Map<String, String> {
        val bytes = try {
            file.readFully()
        } catch (e: FileNotFoundException) {
            return emptyMap()
        }
        val parsed: Map<String, String>? = try {
            gson.fromJson(bytes.decodeToString(), mapType)
        } catch (e: JsonParseException) {
            throw IOException("Vault metadata is damaged: ${file.baseFile.path}", e)
        }
        return parsed ?: throw IOException("Vault metadata is empty: ${file.baseFile.path}")
    }

    private fun write(entries: Map<String, String>) {
        val stream = file.startWrite()
        try {
            stream.write(gson.toJson(entries).encodeToByteArray())
            file.finishWrite(stream)
        } catch (e: IOException) {
            file.failWrite(stream)
            throw e
        }
    }
}
