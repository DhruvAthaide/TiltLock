package com.dhruvathaide.tiltlock.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** A line of the access log screen. */
sealed interface LogRow {
    data class Day(val date: LocalDate) : LogRow
    data class Attempt(val entry: LogEntry) : LogRow
}

/** Puts a heading before the first entry of each day, keeping the entries in their order. */
fun toLogRows(entries: List<LogEntry>, zone: ZoneId): List<LogRow> {
    val dates = entries.map { Instant.ofEpochMilli(it.timestamp).atZone(zone).toLocalDate() }
    return entries.indices.flatMap { index ->
        val attempt = LogRow.Attempt(entries[index])
        if (index > 0 && dates[index] == dates[index - 1]) {
            listOf(attempt)
        } else {
            listOf(LogRow.Day(dates[index]), attempt)
        }
    }
}
