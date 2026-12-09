package io.github.kdanzoff.tally.core

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import org.slf4j.LoggerFactory
import java.time.Duration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LoggingTest {
    private fun capture(block: () -> Unit): List<ILoggingEvent> {
        val logger = LoggerFactory.getLogger("io.github.kdanzoff.tally") as Logger
        val appender = ListAppender<ILoggingEvent>().also { it.start() }
        val previous = logger.level
        logger.level = Level.DEBUG
        logger.addAppender(appender)
        try {
            block()
        } finally {
            logger.detachAppender(appender)
            logger.level = previous
        }
        return appender.list.toList()
    }

    @Test
    fun `building a configuration logs DEBUG without the default context`() {
        val events =
            capture {
                FeatureToggleConfiguration
                    .builder("main")
                    .defaultContext(FeatureContext("secret-user", mapOf("a" to "secret-attr")))
                    .failFast(false)
                    .initializationTimeout(Duration.ofSeconds(3))
                    .build()
            }
        val line = events.single().formattedMessage
        assertEquals(Level.DEBUG, events.single().level)
        assertTrue("'main'" in line && "failFast=false" in line)
        assertFalse("secret-user" in line || "secret-attr" in line)
    }

    @Test
    fun `a rejected name logs the rule, never the value`() {
        val events = capture { assertFailsWith<FeatureToggleInitializationException> { FeatureToggleConfiguration("bad name!") } }
        assertTrue(events.single().formattedMessage.contains("[A-Za-z0-9._-]"))
        assertFalse("bad name!" in events.single().formattedMessage)
    }
}
