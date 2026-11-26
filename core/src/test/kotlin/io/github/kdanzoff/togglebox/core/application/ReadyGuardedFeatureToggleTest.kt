package io.github.kdanzoff.togglebox.core.application

import io.github.kdanzoff.togglebox.core.application.service.FeatureEvaluationService
import io.github.kdanzoff.togglebox.core.application.service.ReadyGuardedFeatureToggle
import io.github.kdanzoff.togglebox.core.application.service.RuntimeLifecycle
import io.github.kdanzoff.togglebox.core.domain.model.FeatureKey
import io.github.kdanzoff.togglebox.core.domain.value.FeatureValue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ReadyGuardedFeatureToggleTest {
    private val key = FeatureKey("flag")
    private val port =
        FakePort().apply {
            overrides =
                mapOf(
                    "boolean" to true,
                    "string" to "s",
                    "int" to 7,
                    "long" to 8L,
                    "double" to 9.5,
                    "object" to FeatureValue.StringValue("o"),
                )
        }
    private val lifecycle = RuntimeLifecycle()
    private val toggle = ReadyGuardedFeatureToggle(FeatureEvaluationService(port), lifecycle)

    private fun assertDefaults() {
        assertEquals(false, toggle.isEnabled(key, false))
        assertEquals("d", toggle.getString(key, "d"))
        assertEquals(1, toggle.getInt(key, 1))
        assertEquals(2L, toggle.getLong(key, 2L))
        assertEquals(3.5, toggle.getDouble(key, 3.5))
        assertEquals(FeatureValue.NullValue, toggle.getObject(key, FeatureValue.NullValue))
    }

    @Test
    fun `returns defaults without touching the port before ready, while closing and after close`() {
        assertDefaults()
        lifecycle.beginInitialize()
        assertDefaults()
        lifecycle.markReady()
        assertEquals(true, toggle.isEnabled(key, false))
        lifecycle.beginClose()
        assertDefaults()
        lifecycle.markClosed()
        assertDefaults()
        assertEquals(1, port.calls.size)
    }

    @Test
    fun `delegates every type when ready`() {
        lifecycle.beginInitialize()
        lifecycle.markReady()
        assertEquals("s", toggle.getString(key))
        assertEquals(7, toggle.getInt(key))
        assertEquals(8L, toggle.getLong(key))
        assertEquals(9.5, toggle.getDouble(key))
        assertEquals(FeatureValue.StringValue("o"), toggle.getObject(key, FeatureValue.NullValue))
        assertTrue(toggle.isEnabled(key))
    }
}
