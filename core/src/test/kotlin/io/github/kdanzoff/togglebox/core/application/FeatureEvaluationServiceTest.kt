package io.github.kdanzoff.togglebox.core.application

import io.github.kdanzoff.togglebox.core.application.service.FeatureEvaluationService
import io.github.kdanzoff.togglebox.core.domain.exception.FeatureProviderException
import io.github.kdanzoff.togglebox.core.domain.exception.FeatureToggleStateException
import io.github.kdanzoff.togglebox.core.domain.model.FeatureContext
import io.github.kdanzoff.togglebox.core.domain.model.FeatureKey
import io.github.kdanzoff.togglebox.core.domain.value.FeatureValue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

class FeatureEvaluationServiceTest {
    private val key = FeatureKey("flag")
    private val port = FakePort()

    @Test
    fun `delegates every type to the port and returns resolved values`() {
        port.overrides =
            mapOf(
                "boolean" to true,
                "string" to "s",
                "int" to 7,
                "long" to 8L,
                "double" to 9.5,
                "object" to FeatureValue.StringValue("o"),
            )
        val svc = FeatureEvaluationService(port)
        assertEquals(true, svc.isEnabled(key))
        assertEquals("s", svc.getString(key))
        assertEquals(7, svc.getInt(key))
        assertEquals(8L, svc.getLong(key))
        assertEquals(9.5, svc.getDouble(key))
        assertEquals(FeatureValue.StringValue("o"), svc.getObject(key, FeatureValue.NullValue))
        assertEquals(listOf("boolean", "string", "int", "long", "double", "object"), port.calls.map { it.method })
        assertEquals(setOf(key), port.calls.map { it.key }.toSet())
    }

    @Test
    fun `propagates caller defaults to the port`() {
        val svc = FeatureEvaluationService(port)
        assertEquals(true, svc.isEnabled(key, true))
        assertEquals("d", svc.getString(key, "d"))
        assertEquals(3, svc.getInt(key, 3))
        assertEquals(4L, svc.getLong(key, 4L))
        assertEquals(5.5, svc.getDouble(key, 5.5))
        assertEquals(FeatureValue.NullValue, svc.getObject(key, FeatureValue.NullValue))
        assertEquals(listOf<Any?>(true, "d", 3, 4L, 5.5, FeatureValue.NullValue), port.calls.map { it.defaultValue })
    }

    @Test
    fun `kotlin defaults are false empty and zero`() {
        val svc = FeatureEvaluationService(port)
        assertEquals(false, svc.isEnabled(key))
        assertEquals("", svc.getString(key))
        assertEquals(0, svc.getInt(key))
        assertEquals(0L, svc.getLong(key))
        assertEquals(0.0, svc.getDouble(key))
    }

    @Test
    fun `invocation context wins over default context`() {
        val svc = FeatureEvaluationService(port, FeatureContext("base", mapOf("a" to 1, "b" to 2)))
        svc.isEnabled(key, false, FeatureContext("inv", mapOf("b" to 3)))
        assertEquals(FeatureContext("inv", mapOf("a" to 1, "b" to 3)), port.calls.single().context)
    }

    @Test
    fun `default context is used when no invocation context and empty by default`() {
        FeatureEvaluationService(port, FeatureContext("base")).getString(key)
        FeatureEvaluationService(port).getString(key)
        assertEquals("base", port.calls[0].context.targetingKey)
        assertSame(FeatureContext.EMPTY, port.calls[1].context)
    }

    @Test
    fun `provider exception yields caller default for every type`() {
        port.failure = FeatureProviderException("boom", RuntimeException("cause"))
        val svc = FeatureEvaluationService(port)
        assertEquals(true, svc.isEnabled(key, true))
        assertEquals("d", svc.getString(key, "d"))
        assertEquals(3, svc.getInt(key, 3))
        assertEquals(4L, svc.getLong(key, 4L))
        assertEquals(5.5, svc.getDouble(key, 5.5))
        val dv = FeatureValue.BooleanValue(true)
        assertSame(dv, svc.getObject(key, dv))
    }

    @Test
    fun `other exceptions propagate`() {
        port.failure = IllegalStateException("bug")
        val svc = FeatureEvaluationService(port)
        assertFailsWith<IllegalStateException> { svc.isEnabled(key) }
        port.failure = FeatureToggleStateException("x")
        assertFailsWith<FeatureToggleStateException> { svc.getString(key) }
    }
}
