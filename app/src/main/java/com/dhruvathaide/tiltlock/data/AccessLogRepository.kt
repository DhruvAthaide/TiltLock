package com.dhruvathaide.tiltlock.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.google.gson.Gson
import com.google.gson.JsonParseException
import com.google.gson.reflect.TypeToken
import java.lang.reflect.Type

private const val LOG_TAG: String = "AccessLog"
private const val KEY_LOGS: String = "logs"

/** Where an unreadable log is kept, so that evidence in it is not lost. */
private const val KEY_DAMAGED_LOGS: String = "damaged_logs"
private const val KEY_UNSEEN_FAILURES: String = "unseen_failures"

class AccessLogRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("access_logs", Context.MODE_PRIVATE)
    private val gson: Gson = Gson()
    private val entriesType: Type = object : TypeToken<List<LogEntry>>() {}.type

    fun logEvent(type: LogType) {
        val entry = LogEntry(type, System.currentTimeMillis())
        saveLogs(appendLogEntry(getLogs(), entry))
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
     * Newest first. A damaged log is set aside and reported as empty: it is written while
     * unlocking, which must not fail because of it.
     */
    fun getLogs(): List<LogEntry> {
        val json = prefs.getString(KEY_LOGS, null) ?: return emptyList()
        val entries: List<LogEntry>? = try {
            gson.fromJson(json, entriesType)
        } catch (e: JsonParseException) {
            Log.e(LOG_TAG, "The access log is damaged", e)
            null
        }
        if (entries != null) return entries
        prefs.edit().putString(KEY_DAMAGED_LOGS, json).remove(KEY_LOGS).apply()
        return emptyList()
    }

    private fun saveLogs(logs: List<LogEntry>) {
        prefs.edit().putString(KEY_LOGS, gson.toJson(logs)).apply()
    }
}
