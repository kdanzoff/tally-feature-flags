package io.github.kdanzoff.tally.core

import io.github.kdanzoff.tally.core.FeatureContext
import io.github.kdanzoff.tally.core.FeatureToggleConfiguration
import io.github.kdanzoff.tally.core.FeatureToggleInitializationException
import java.time.Duration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class FeatureToggleConfigurationTest {
    @Test
    fun `defaults`() {
        val c = FeatureToggleConfiguration("my-name_1.x")
        assertEquals(FeatureContext.EMPTY, c.defaultContext)
        assertTrue(c.initialization.failFast)
        assertEquals(Duration.ofSeconds(10), c.initialization.timeout)
    }

    @Test
    fun `accepts boundary name`() {
        FeatureToggleConfiguration("a".repeat(128))
    }

    @Test
    fun `rejects invalid names`() {
        listOf("", " ", "a b", "a/b", "ä", "a:b", "a".repeat(129)).forEach {
            assertFailsWith<FeatureToggleInitializationException>("name <$it>") { FeatureToggleConfiguration(it) }
        }
    }

    @Test
    fun `rejects non positive timeout`() {
        assertFailsWith<FeatureToggleInitializationException> {
            FeatureToggleConfiguration.builder("n").initializationTimeout(Duration.ZERO).build()
        }
        assertFailsWith<FeatureToggleInitializationException> {
            FeatureToggleConfiguration.builder("n").initializationTimeout(Duration.ofSeconds(-1)).build()
        }
        val c =
            FeatureToggleConfiguration
                .builder("n")
                .failFast(false)
                .initializationTimeout(Duration.ofMillis(1))
                .build()
        assertEquals(Duration.ofMillis(1), c.initialization.timeout)
        assertFalse(c.initialization.failFast)
    }

    @Test
    fun `evaluation timeout is optional and must be positive`() {
        assertEquals(null, FeatureToggleConfiguration("n").evaluation.timeout)
        assertEquals(
            Duration.ofMillis(250),
            FeatureToggleConfiguration
                .builder("n")
                .evaluationTimeout(Duration.ofMillis(250))
                .build()
                .evaluation.timeout,
        )
        assertFailsWith<FeatureToggleInitializationException> {
            FeatureToggleConfiguration
                .builder(
                    "n",
                ).evaluationTimeout(Duration.ZERO)
                .build()
        }
        assertFailsWith<FeatureToggleInitializationException> {
            FeatureToggleConfiguration.builder("n").evaluationTimeout(Duration.ofSeconds(-1)).build()
        }
    }

    @Test
    fun `value semantics and toBuilder round trip`() {
        val a =
            FeatureToggleConfiguration
                .builder("n")
                .failFast(false)
                .evaluationTimeout(Duration.ofSeconds(1))
                .build()
        val b = a.toBuilder().build()
        assertEquals(a, b)
        assertEquals(a.hashCode(), b.hashCode())
        assertNotEquals(a, a.toBuilder().failFast(true).build())
        assertEquals(FeatureToggleConfiguration("n"), FeatureToggleConfiguration.builder("n").build())
    }
}
