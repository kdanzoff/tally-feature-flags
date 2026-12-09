package io.github.kdanzoff.tally.quality.fixtures

import ch.qos.logback.classic.Level

/** Deliberately rule-breaking: depends on a logging IMPLEMENTATION (Logback), which no library module may do. */
class LoggingImpl {
    fun level(): Level = Level.DEBUG
}
