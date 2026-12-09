package io.github.kdanzoff.tally.openfeature.testing

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.classic.spi.IThrowableProxy
import ch.qos.logback.core.read.ListAppender
import org.slf4j.LoggerFactory

/**
 * Captures the log events of the Tally loggers (and everything below `io.github.kdanzoff.tally`) for the duration of a test.
 * Test-only: needs Logback on the test classpath. Restores the logger's level and appenders on [close].
 */
class LogCapture(
    loggerName: String = "io.github.kdanzoff.tally",
    level: Level = Level.DEBUG,
) : AutoCloseable {
    private val logger = LoggerFactory.getLogger(loggerName) as Logger
    private val previousLevel: Level? = logger.level
    private val appender = ListAppender<ILoggingEvent>().also { it.start() }

    init {
        logger.level = level
        logger.addAppender(appender)
    }

    /** Snapshot of the captured events. */
    val events: List<ILoggingEvent> get() = synchronized(appender.list) { appender.list.toList() }

    fun at(level: Level): List<ILoggingEvent> = events.filter { it.level == level }

    /** Every captured message, its throwable chain (class, message, causes, suppressed) and its arguments, as one string. */
    fun everything(): String =
        events.joinToString("\n") { e ->
            buildString {
                append(e.formattedMessage)
                e.argumentArray?.forEach { append(' ').append(it) }
                e.throwableProxy?.let { append(' ').append(describe(it)) }
            }
        }

    private fun describe(proxy: IThrowableProxy): String =
        buildString {
            append(proxy.className).append(": ").append(proxy.message)
            proxy.cause?.let { append(" <- ").append(describe(it)) }
            proxy.suppressed?.forEach { append(" [suppressed ").append(describe(it)).append(']') }
        }

    override fun close() {
        logger.detachAppender(appender)
        logger.level = previousLevel
        appender.stop()
    }
}
