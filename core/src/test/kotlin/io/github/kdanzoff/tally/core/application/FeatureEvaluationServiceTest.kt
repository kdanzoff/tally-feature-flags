package io.github.kdanzoff.tally.core.application

import io.github.kdanzoff.tally.core.application.service.FeatureEvaluationService
import io.github.kdanzoff.tally.core.domain.exception.FeatureProviderException
import io.github.kdanzoff.tally.core.domain.exception.FeatureToggleStateException
import io.github.kdanzoff.tally.core.domain.model.FeatureContext
import io.github.kdanzoff.tally.core.domain.model.FeatureKey
import io.github.kdanzoff.tally.core.domain.value.FeatureValue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

class FeatureEvaluationServiceTest {
    private val key = FeatureKey("flag")
    private val evaluation = FakeFeatureEvaluation()

    @Test
    fun `delegates every type to the evaluation and returns resolved values`() {
        evaluation.overrides =
            mapOf(
                "boolean" to true,
                "string" to "s",
                "int" to 7,
                "long" to 8L,
                "double" to 9.5,
                "object" to FeatureValue.StringValue("o"),
            )
        val svc = FeatureEvaluationService(evaluation)
        assertEquals(true, svc.isEnabled(key))
        assertEquals("s", svc.getString(key))
        assertEquals(7, svc.getInt(key))
        assertEquals(8L, svc.getLong(key))
        assertEquals(9.5, svc.getDouble(key))
        assertEquals(FeatureValue.StringValue("o"), svc.getObject(key, FeatureValue.NullValue))
        assertEquals(listOf("boolean", "string", "int", "long", "double", "object"), evaluation.calls.map { it.method })
        assertEquals(setOf(key), evaluation.calls.map { it.key }.toSet())
    }

    @Test
    fun `propagates caller defaults to the evaluation`() {
        val svc = FeatureEvaluationService(evaluation)
        assertEquals(true, svc.isEnabled(key, true))
        assertEquals("d", svc.getString(key, "d"))
        assertEquals(3, svc.getInt(key, 3))
        assertEquals(4L, svc.getLong(key, 4L))
        assertEquals(5.5, svc.getDouble(key, 5.5))
        assertEquals(FeatureValue.NullValue, svc.getObject(key, FeatureValue.NullValue))
        assertEquals(listOf<Any?>(true, "d", 3, 4L, 5.5, FeatureValue.NullValue), evaluation.calls.map { it.defaultValue })
    }

    @Test
    fun `kotlin defaults are false empty and zero`() {
        val svc = FeatureEvaluationService(evaluation)
        assertEquals(false, svc.isEnabled(key))
        assertEquals("", svc.getString(key))
        assertEquals(0, svc.getInt(key))
        assertEquals(0L, svc.getLong(key))
        assertEquals(0.0, svc.getDouble(key))
    }

    @Test
    fun `invocation context wins over default context`() {
        val svc = FeatureEvaluationService(evaluation, FeatureContext("base", mapOf("a" to 1, "b" to 2)))
        svc.isEnabled(key, false, FeatureContext("inv", mapOf("b" to 3)))
        assertEquals(FeatureContext("inv", mapOf("a" to 1, "b" to 3)), evaluation.calls.single().context)
    }

    @Test
    fun `default context is used when no invocation context and empty by default`() {
        FeatureEvaluationService(evaluation, FeatureContext("base")).getString(key)
        FeatureEvaluationService(evaluation).getString(key)
        assertEquals("base", evaluation.calls[0].context.targetingKey)
        assertSame(FeatureContext.EMPTY, evaluation.calls[1].context)
    }

    @Test
    fun `provider exception yields caller default for every type`() {
        evaluation.failure = FeatureProviderException("boom", RuntimeException("cause"))
        val svc = FeatureEvaluationService(evaluation)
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
        evaluation.failure = IllegalStateException("bug")
        val svc = FeatureEvaluationService(evaluation)
        assertFailsWith<IllegalStateException> { svc.isEnabled(key) }
        evaluation.failure = FeatureToggleStateException("x")
        assertFailsWith<FeatureToggleStateException> { svc.getString(key) }
    }
}
