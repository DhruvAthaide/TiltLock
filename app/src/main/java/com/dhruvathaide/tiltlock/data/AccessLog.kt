package com.dhruvathaide.tiltlock.data

const val MAX_LOG_ENTRIES_PER_TYPE: Int = 50

enum class LogType {
    SUCCESS, FAILURE
}

data class LogEntry(
    val type: LogType,
    val timestamp: Long
)

/**
 * Adds [entry] to a log kept newest first. Each type has its own limit, so that routine unlocks
 * cannot push failed attempts out.
 */
fun appendLogEntry(entries: List<LogEntry>, entry: LogEntry): List<LogEntry> {
    val updated = listOf(entry) + entries
    return updated.filterIndexed { index, candidate ->
        updated.take(index).count { it.type == candidate.type } < MAX_LOG_ENTRIES_PER_TYPE
    }
}
