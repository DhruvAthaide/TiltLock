package com.dhruvathaide.tiltlock.data

import org.junit.Assert.assertEquals
import org.junit.Test

class AccessLogTest {

    @Test
    fun successesDoNotPushOutFailures() {
        val failure = LogEntry(LogType.FAILURE, 0L)
        val successes = (1..MAX_LOG_ENTRIES_PER_TYPE + 5).map { LogEntry(LogType.SUCCESS, it.toLong()) }

        val log = successes.fold(listOf(failure), ::appendLogEntry)

        assertEquals(MAX_LOG_ENTRIES_PER_TYPE + 1, log.size)
        assertEquals(successes.last(), log.first())
        assertEquals(failure, log.last())
    }

    @Test
    fun theOldestOfAFullTypeIsDropped() {
        val failures = (0..MAX_LOG_ENTRIES_PER_TYPE).map { LogEntry(LogType.FAILURE, it.toLong()) }

        val log = failures.fold(emptyList(), ::appendLogEntry)

        assertEquals(failures.drop(1).reversed(), log)
    }
}
