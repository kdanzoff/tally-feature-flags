package io.github.kdanzoff.tally.openfeature.adapter

import dev.openfeature.sdk.Client
import dev.openfeature.sdk.ErrorCode
import dev.openfeature.sdk.OpenFeatureAPI
import dev.openfeature.sdk.Value
import dev.openfeature.sdk.exceptions.FatalError
import dev.openfeature.sdk.providers.memory.Flag
import dev.openfeature.sdk.providers.memory.InMemoryProvider
import io.github.kdanzoff.tally.core.application.spi.EvaluationErrorCode
import io.github.kdanzoff.tally.core.application.spi.EvaluationReason
import io.github.kdanzoff.tally.core.application.spi.EvaluationRequest
import io.github.kdanzoff.tally.core.application.spi.FeatureType
import io.github.kdanzoff.tally.core.application.spi.evaluate
import io.github.kdanzoff.tally.core.domain.exception.FeatureProviderException
import io.github.kdanzoff.tally.core.domain.model.FeatureContext
import io.github.kdanzoff.tally.core.domain.model.FeatureKey
import io.github.kdanzoff.tally.core.domain.value.FeatureValue
import io.github.kdanzoff.tally.openfeature.ScriptedProvider
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class OpenFeatureEvaluationAdapterTest {
    private val api = OpenFeatureAPI.createIsolated()
    private val ctx = FeatureContext("u1")

    private fun key(name: String) = FeatureKey(name)

    private fun adapterFor(provider: dev.openfeature.sdk.FeatureProvider): OpenFeatureEvaluationAdapter {
        api.setProviderAndWait("t", provider)
        return OpenFeatureEvaluationAdapter(api.getClient("t"))
    }

    private fun <T> flag(value: Any): Flag<T> =
        Flag
            .builder<T>()
            .variant("v", value)
            .defaultVariant("v")
            .build()

    private fun memory(): OpenFeatureEvaluationAdapter =
        adapterFor(
            InMemoryProvider(
                mapOf(
                    "bool" to flag<Boolean>(true),
                    "str" to flag<String>("hello"),
                    "int" to flag<Int>(42),
                    "dbl" to flag<Double>(2.5),
                    "obj" to flag<Value>(Value(dev.openfeature.sdk.ImmutableStructure(mapOf("a" to Value(1.0))))),
                ),
            ),
        )

    @Test
    fun `resolves every type from the in-memory provider`() {
        val a = memory()
        assertEquals(true, a.evaluate(key("bool"), false, ctx).value)
        assertEquals("hello", a.evaluate(key("str"), "d", ctx).value)
        assertEquals(42, a.evaluate(key("int"), 0, ctx).value)
        assertEquals(2.5, a.evaluate(key("dbl"), 0.0, ctx).value)
        assertEquals(
            FeatureValue.ObjectValue(mapOf("a" to FeatureValue.NumberValue(1.0))),
            a.evaluate<FeatureValue>(key("obj"), FeatureValue.NullValue, ctx).value,
        )
        assertEquals(EvaluationReason.RESOLVED, a.evaluate(key("bool"), false, ctx).reason)
    }

    @Test
    fun `missing flag yields caller default with FLAG_NOT_FOUND`() {
        val r = memory().evaluate(key("nope"), "dflt", ctx)
        assertEquals("dflt", r.value)
        assertEquals(EvaluationReason.ERROR, r.reason)
        assertEquals(EvaluationErrorCode.FLAG_NOT_FOUND, r.errorCode)
    }

    @Test
    fun `type mismatch yields caller default with TYPE_MISMATCH`() {
        val r = memory().evaluate(key("str"), 7, ctx)
        assertEquals(7, r.value)
        assertEquals(EvaluationErrorCode.TYPE_MISMATCH, r.errorCode)
    }

    @Test
    fun `every OpenFeature error code maps and keeps the default`() {
        val expected =
            mapOf(
                ErrorCode.FLAG_NOT_FOUND to EvaluationErrorCode.FLAG_NOT_FOUND,
                ErrorCode.TYPE_MISMATCH to EvaluationErrorCode.TYPE_MISMATCH,
                ErrorCode.PARSE_ERROR to EvaluationErrorCode.PARSE_ERROR,
                ErrorCode.TARGETING_KEY_MISSING to EvaluationErrorCode.TARGETING_KEY_MISSING,
                ErrorCode.PROVIDER_NOT_READY to EvaluationErrorCode.PROVIDER_NOT_READY,
                ErrorCode.PROVIDER_FATAL to EvaluationErrorCode.GENERAL,
                ErrorCode.INVALID_CONTEXT to EvaluationErrorCode.GENERAL,
                ErrorCode.GENERAL to EvaluationErrorCode.GENERAL,
            )
        assertEquals(ErrorCode.entries.toSet(), expected.keys)
        for ((of, tally) in expected) {
            val client = scriptedClient(of)
            val a = OpenFeatureEvaluationAdapter(client)
            val b = a.evaluate(key("k"), true, ctx)
            assertEquals(true, b.value, "default kept for $of")
            assertEquals(EvaluationReason.ERROR, b.reason)
            assertEquals(tally, b.errorCode, "mapping of $of")
            assertFalse(b.errorMessage!!.contains("secret-provider-text"))
            assertEquals(5, a.evaluate(key("k"), 5, ctx).value)
            assertEquals(5L, a.evaluate(key("k"), 5L, ctx).value)
            assertEquals(5.5, a.evaluate(key("k"), 5.5, ctx).value)
            assertEquals("d", a.evaluate(key("k"), "d", ctx).value)
            assertEquals(FeatureValue.NullValue, a.evaluate<FeatureValue>(key("k"), FeatureValue.NullValue, ctx).value)
        }
    }

    private fun scriptedClient(code: ErrorCode): Client {
        val iso = OpenFeatureAPI.createIsolated()
        iso.setProviderAndWait("e", ScriptedProvider(errorCode = code))
        return iso.getClient("e")
    }

    @Test
    fun `default reason without error is DEFAULTED`() {
        val r = adapterFor(ScriptedProvider()).evaluate(key("k"), "d", ctx)
        assertEquals("d", r.value)
        assertEquals(EvaluationReason.DEFAULTED, r.reason)
        assertNull(r.errorCode)
    }

    @Test
    fun `error messages never contain context values`() {
        val secret = FeatureContext("user-secret-key", mapOf("email" to "alice@example.com"))
        val r = adapterFor(ScriptedProvider(errorCode = ErrorCode.GENERAL)).evaluate(key("k"), "d", secret)
        val msg = assertNotNull(r.errorMessage)
        assertFalse(msg.contains("alice") || msg.contains("user-secret-key") || msg.contains("secret-provider-text"))
    }

    @Test
    fun `long converts exactly from double evaluations`() {
        val a = adapterFor(ScriptedProvider { k, _ -> mapOf("whole" to 3_000_000_000.0, "frac" to 1.5, "huge" to 1.0e19)[k] })
        assertEquals(3_000_000_000L, a.evaluate(key("whole"), 1L, ctx).value)
        assertEquals(EvaluationReason.RESOLVED, a.evaluate(key("whole"), 1L, ctx).reason)
        val frac = a.evaluate(key("frac"), 9L, ctx)
        assertEquals(9L, frac.value)
        assertEquals(EvaluationErrorCode.TYPE_MISMATCH, frac.errorCode)
        val huge = a.evaluate(key("huge"), 9L, ctx)
        assertEquals(9L, huge.value)
        assertEquals(EvaluationErrorCode.TYPE_MISMATCH, huge.errorCode)
    }

    @Test
    fun `escaping OpenFeatureError becomes FeatureProviderException with cause`() {
        val boom = FatalError("fatal")
        val client =
            Proxy.newProxyInstance(javaClass.classLoader, arrayOf(Client::class.java)) { _, _, _ -> throw boom } as Client
        val ex = assertFailsWith<FeatureProviderException> { OpenFeatureEvaluationAdapter(client).evaluate(key("k"), true, ctx) }
        assertSame(boom, ex.cause)
        assertTrue(ex.message!!.contains("'k'"))
    }

    @Test
    fun `context is passed as invocation context and attributes reach the provider`() {
        var seen: dev.openfeature.sdk.EvaluationContext? = null
        val a =
            adapterFor(
                ScriptedProvider { _, c ->
                    seen = c
                    true
                },
            )
        a.evaluate(key("k"), false, FeatureContext("u9", mapOf("plan" to "pro")))
        assertEquals("u9", seen?.targetingKey)
        assertEquals("pro", seen?.getValue("plan")?.asString())
    }

    @Test
    fun `dispatches an explicit request for each of the six types`() {
        val a = memory()

        fun <T : Any> req(
            name: String,
            default: T,
            type: FeatureType<T>,
        ) = EvaluationRequest(key(name), default, ctx, type)
        assertEquals(true, a.evaluate(req("bool", false, FeatureType.BooleanType)).value)
        assertEquals("hello", a.evaluate(req("str", "d", FeatureType.StringType)).value)
        assertEquals(42, a.evaluate(req("int", 0, FeatureType.IntType)).value)
        assertEquals(2.5, a.evaluate(req("dbl", 0.0, FeatureType.DoubleType)).value)
        assertEquals(
            FeatureValue.ObjectValue(mapOf("a" to FeatureValue.NumberValue(1.0))),
            a.evaluate(req("obj", FeatureValue.NullValue, FeatureType.ObjectType)).value,
        )
        // missing flag keeps the typed default
        assertEquals(7, a.evaluate(req("missing", 7, FeatureType.IntType)).value)
        val long = adapterFor(ScriptedProvider { _, _ -> 12.0 }).evaluate(req("l", 1L, FeatureType.LongType))
        assertEquals(12L, long.value)
        assertEquals(EvaluationReason.RESOLVED, long.reason)
    }
}
