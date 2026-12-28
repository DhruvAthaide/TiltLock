package com.dhruvathaide.tiltlock.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.dhruvathaide.tiltlock.util.DamagedDataException
import com.dhruvathaide.tiltlock.util.DataCipher
import com.google.gson.Gson
import com.google.gson.JsonParseException
import com.google.gson.reflect.TypeToken
import java.io.IOException
import java.lang.reflect.Type

private const val LOG_TAG: String = "AccessLog"
private const val KEY_SEALED_LOGS: String = "sealed_logs"

/** Where an unreadable log is kept, so that evidence in it is not lost. */
private const val KEY_DAMAGED_LOGS: String = "sealed_damaged_logs"

/** Where version 1.0 kept the log, unencrypted. */
private const val KEY_PLAIN_LOGS: String = "logs"
private const val KEY_UNSEEN_FAILURES: String = "unseen_failures"
private const val LABEL: String = "access_log"

class AccessLogRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("access_logs", Context.MODE_PRIVATE)
    private val cipher: DataCipher = DataCipher()
    private val gson: Gson = Gson()
    private val entriesType: Type = object : TypeToken<List<LogEntry>>() {}.type

    /** Never throws: it runs while unlocking, which must not fail because of the log. */
    fun logEvent(type: LogType) {
        val entry = LogEntry(type, System.currentTimeMillis())
        try {
            saveLogs(appendLogEntry(getLogs(), entry))
        } catch (e: IOException) {
            Log.e(LOG_TAG, "Cannot record an unlock attempt", e)
        }
        if (type == LogType.FAILURE) {
            val unseen = prefs.getInt(KEY_UNSEEN_FAILURES, 0) + 1
            prefs.edit().putInt(KEY_UNSEEN_FAILURES, unseen).apply()
        }
    }

    /** How many attempts have failed since this was last asked, and starts counting again. */
    fun takeUnseenFailures(): Int {
        val unseen = prefs.getInt(KEY_UNSEEN_FAILURES, 0)
        prefs.edit().remove(KEY_UNSEEN_FAILURES).apply()
        return unseen
    }

    /** Removes every entry, including a damaged log that was set aside. */
    fun clear() {
        prefs.edit().clear().apply()
    }

    /**
     * Newest first. A damaged log is set aside and reported as empty. Throws IOException if the
     * log cannot be decrypted or encrypted just now, leaving it as it is.
     */
    fun getLogs(): List<LogEntry> {
        val sealed = prefs.getString(KEY_SEALED_LOGS, null) ?: return readPlainLogs()
        return try {
            parse(cipher.openText(sealed, LABEL))
        } catch (e: DamagedDataException) {
            Log.e(LOG_TAG, "The access log is damaged", e)
            setAside(sealed)
            emptyList()
        }
    }

    private fun readPlainLogs(): List<LogEntry> {
        val json = prefs.getString(KEY_PLAIN_LOGS, null) ?: return emptyList()
        val entries = try {
            parse(json)
        } catch (e: DamagedDataException) {
            Log.e(LOG_TAG, "The unencrypted access log is damaged", e)
            setAside(cipher.sealText(json, LABEL))
            return emptyList()
        }
        saveLogs(entries)
        return entries
    }

    private fun parse(json: String): List<LogEntry> {
        val entries: List<LogEntry>? = try {
            gson.fromJson(json, entriesType)
        } catch (e: JsonParseException) {
            throw DamagedDataException("The access log is not valid JSON", e)
        }
        return entries ?: throw DamagedDataException("The access log is empty", null)
    }

    // One edit each, so that a plain copy is only removed once the sealed one is stored.
    private fun saveLogs(logs: List<LogEntry>) {
        prefs.edit()
            .putString(KEY_SEALED_LOGS, cipher.sealText(gson.toJson(logs), LABEL))
            .remove(KEY_PLAIN_LOGS)
            .apply()
    }

    private fun setAside(sealed: String) {
        prefs.edit()
            .putString(KEY_DAMAGED_LOGS, sealed)
            .remove(KEY_SEALED_LOGS)
            .remove(KEY_PLAIN_LOGS)
            .apply()
    }
}
