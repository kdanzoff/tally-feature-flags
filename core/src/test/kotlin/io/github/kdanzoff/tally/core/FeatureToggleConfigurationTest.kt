package io.github.kdanzoff.tally.core

import io.github.kdanzoff.tally.core.EvaluationSettings
import io.github.kdanzoff.tally.core.FeatureContext
import io.github.kdanzoff.tally.core.FeatureToggleConfiguration
import io.github.kdanzoff.tally.core.FeatureToggleInitializationException
import io.github.kdanzoff.tally.core.InitializationSettings
import java.time.Duration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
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
        assertFailsWith<FeatureToggleInitializationException> { InitializationSettings(timeout = Duration.ZERO) }
        assertFailsWith<FeatureToggleInitializationException> { InitializationSettings(timeout = Duration.ofSeconds(-1)) }
        assertEquals(Duration.ofMillis(1), InitializationSettings(false, Duration.ofMillis(1)).timeout)
    }

    @Test
    fun `evaluation timeout is optional and must be positive`() {
        assertEquals(null, FeatureToggleConfiguration("n").evaluation.timeout)
        assertEquals(Duration.ofMillis(250), EvaluationSettings(Duration.ofMillis(250)).timeout)
        assertFailsWith<FeatureToggleInitializationException> { EvaluationSettings(Duration.ZERO) }
        assertFailsWith<FeatureToggleInitializationException> { EvaluationSettings(Duration.ofSeconds(-1)) }
    }
}
