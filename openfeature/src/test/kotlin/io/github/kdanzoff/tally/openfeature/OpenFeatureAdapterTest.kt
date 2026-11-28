package io.github.kdanzoff.tally.openfeature

import dev.openfeature.sdk.Client
import dev.openfeature.sdk.ErrorCode
import dev.openfeature.sdk.EvaluationContext
import dev.openfeature.sdk.ImmutableStructure
import dev.openfeature.sdk.OpenFeatureAPI
import dev.openfeature.sdk.Value
import dev.openfeature.sdk.exceptions.FatalError
import dev.openfeature.sdk.providers.memory.Flag
import dev.openfeature.sdk.providers.memory.InMemoryProvider
import io.github.kdanzoff.tally.core.FeatureContext
import io.github.kdanzoff.tally.core.FeatureKey
import io.github.kdanzoff.tally.core.FeatureValue
import java.lang.reflect.Proxy
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

class OpenFeatureAdapterTest {
    private val api = OpenFeatureAPI.createIsolated()
    private val ctx = FeatureContext("u1")

    private fun key(name: String) = FeatureKey(name)

    private fun readyLifecycle() =
        RuntimeLifecycle().also {
            it.beginInitialize()
            it.markReady()
        }

    private fun toggleFor(
        provider: dev.openfeature.sdk.FeatureProvider,
        defaultContext: FeatureContext = FeatureContext.EMPTY,
        lifecycle: RuntimeLifecycle = readyLifecycle(),
    ): OpenFeatureAdapter {
        api.setProviderAndWait("t", provider)
        return OpenFeatureAdapter(api.getClient("t"), defaultContext, lifecycle)
    }

    private fun <T> flag(value: Any): Flag<T> =
        Flag
            .builder<T>()
            .variant("v", value)
            .defaultVariant("v")
            .build()

    private fun memory(): OpenFeatureAdapter =
        toggleFor(
            InMemoryProvider(
                mapOf(
                    "bool" to flag<Boolean>(true),
                    "str" to flag<String>("hello"),
                    "int" to flag<Int>(42),
                    "dbl" to flag<Double>(2.5),
                    "obj" to flag<Value>(Value(ImmutableStructure(mapOf("a" to Value(1.0))))),
                ),
            ),
        )

    private fun scriptedClient(code: ErrorCode): Client {
        val iso = OpenFeatureAPI.createIsolated()
        iso.setProviderAndWait("e", ScriptedProvider(errorCode = code))
        return iso.getClient("e")
    }

    private fun throwingClient(error: Throwable): Client =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(Client::class.java)) { _, _, _ -> throw error } as Client

    @Test
    fun `resolves every type from the in-memory provider`() {
        val t = memory()
        assertEquals(true, t.isEnabled(key("bool"), false, ctx))
        assertEquals("hello", t.getString(key("str"), "d", ctx))
        assertEquals(42, t.getInt(key("int"), 0, ctx))
        assertEquals(2.5, t.getDouble(key("dbl"), 0.0, ctx))
        assertEquals(
            FeatureValue.ObjectValue(mapOf("a" to FeatureValue.NumberValue(1.0))),
            t.getObject(key("obj"), FeatureValue.NullValue, ctx),
        )
    }

    @Test
    fun `missing flag and type mismatch yield the caller default`() {
        val t = memory()
        assertEquals("dflt", t.getString(key("nope"), "dflt", ctx))
        assertEquals(7, t.getInt(key("str"), 7, ctx))
    }

    @Test
    fun `every OpenFeature error code keeps the caller default for every type`() {
        for (code in ErrorCode.entries) {
            val t = OpenFeatureAdapter(scriptedClient(code), FeatureContext.EMPTY, readyLifecycle())
            assertEquals(true, t.isEnabled(key("k"), true, ctx), "boolean for $code")
            assertEquals("d", t.getString(key("k"), "d", ctx), "string for $code")
            assertEquals(5, t.getInt(key("k"), 5, ctx), "int for $code")
            assertEquals(5L, t.getLong(key("k"), 5L, ctx), "long for $code")
            assertEquals(5.5, t.getDouble(key("k"), 5.5, ctx), "double for $code")
            assertEquals(FeatureValue.NullValue, t.getObject(key("k"), FeatureValue.NullValue, ctx), "object for $code")
        }
    }

    @Test
    fun `default reason without a resolved value keeps the caller default`() {
        val t = toggleFor(ScriptedProvider())
        assertEquals("d", t.getString(key("k"), "d", ctx))
        assertEquals(3, t.getInt(key("k"), 3, ctx))
    }

    @Test
    fun `scripted values resolve for all six types`() {
        val t =
            toggleFor(
                ScriptedProvider { k, _ ->
                    when (k) {
                        "b" -> true
                        "s" -> "s!"
                        "i" -> 7
                        "l" -> 12.0
                        "d" -> 1.25
                        else -> Value("o")
                    }
                },
            )
        assertEquals(true, t.isEnabled(key("b"), false))
        assertEquals("s!", t.getString(key("s"), "d"))
        assertEquals(7, t.getInt(key("i"), 0))
        assertEquals(12L, t.getLong(key("l"), 1L))
        assertEquals(1.25, t.getDouble(key("d"), 0.0))
        assertEquals(FeatureValue.StringValue("o"), t.getObject(key("o"), FeatureValue.NullValue))
    }

    @Test
    fun `long converts exactly from double evaluations`() {
        val t = toggleFor(ScriptedProvider { k, _ -> mapOf("whole" to 3_000_000_000.0, "frac" to 1.5, "huge" to 1.0e19)[k] })
        assertEquals(3_000_000_000L, t.getLong(key("whole"), 1L, ctx))
        assertEquals(9L, t.getLong(key("frac"), 9L, ctx))
        assertEquals(9L, t.getLong(key("huge"), 9L, ctx))
    }

    @Test
    fun `object round-trips through the value mapper`() {
        val expected =
            FeatureValue.ObjectValue(
                mapOf(
                    "n" to FeatureValue.NumberValue(1.5),
                    "l" to FeatureValue.ArrayValue(listOf(FeatureValue.BooleanValue(true), FeatureValue.StringValue("x"))),
                ),
            )
        val stored =
            Value(ImmutableStructure(mapOf("n" to Value(1.5), "l" to Value(listOf(Value(true), Value("x"))))))
        val t = toggleFor(InMemoryProvider(mapOf("o" to flag<Value>(stored))))
        assertEquals(expected, t.getObject(key("o"), FeatureValue.NullValue, ctx))
    }

    @Test
    fun `escaping OpenFeatureError yields the caller default`() {
        val t = OpenFeatureAdapter(throwingClient(FatalError("fatal")), FeatureContext.EMPTY, readyLifecycle())
        assertEquals(true, t.isEnabled(key("k"), true, ctx))
        assertEquals("d", t.getString(key("k"), "d", ctx))
        assertEquals(3, t.getInt(key("k"), 3, ctx))
        assertEquals(4L, t.getLong(key("k"), 4L, ctx))
        assertEquals(5.5, t.getDouble(key("k"), 5.5, ctx))
        val dv = FeatureValue.BooleanValue(true)
        assertSame(dv, t.getObject(key("k"), dv, ctx))
    }

    @Test
    fun `other exceptions propagate`() {
        val t = OpenFeatureAdapter(throwingClient(IllegalStateException("bug")), FeatureContext.EMPTY, readyLifecycle())
        assertFailsWith<IllegalStateException> { t.isEnabled(key("k"), true, ctx) }
        assertFailsWith<IllegalStateException> { t.getLong(key("k"), 1L, ctx) }
    }

    @Test
    fun `context is passed as invocation context and attributes reach the provider`() {
        var seen: EvaluationContext? = null
        val t =
            toggleFor(
                ScriptedProvider { _, c ->
                    seen = c
                    true
                },
            )
        t.isEnabled(key("k"), false, FeatureContext("u9", mapOf("plan" to "pro")))
        assertEquals("u9", seen?.targetingKey)
        assertEquals("pro", seen?.getValue("plan")?.asString())
    }

    @Test
    fun `invocation context wins over the default context and null invocation context is allowed`() {
        var seen: EvaluationContext? = null
        val t =
            toggleFor(
                ScriptedProvider { _, c ->
                    seen = c
                    true
                },
                FeatureContext("base", mapOf("a" to 1, "b" to "base-b")),
            )
        t.isEnabled(key("k"), false, FeatureContext("inv", mapOf("b" to "inv-b")))
        assertEquals("inv", seen?.targetingKey)
        assertEquals(1, seen?.getValue("a")?.asInteger())
        assertEquals("inv-b", seen?.getValue("b")?.asString())

        t.isEnabled(key("k"), false, null)
        assertEquals("base", seen?.targetingKey)
        assertEquals("base-b", seen?.getValue("b")?.asString())
    }

    @Test
    fun `returns the caller default without calling the client unless ready`() {
        val calls = AtomicInteger()
        val client =
            Proxy.newProxyInstance(javaClass.classLoader, arrayOf(Client::class.java)) { _, _, _ ->
                calls.incrementAndGet()
                throw AssertionError("client must not be called")
            } as Client
        val lifecycle = RuntimeLifecycle()
        val t = OpenFeatureAdapter(client, FeatureContext.EMPTY, lifecycle)

        fun assertDefaults() {
            assertEquals(false, t.isEnabled(key("k"), false))
            assertEquals("d", t.getString(key("k"), "d"))
            assertEquals(1, t.getInt(key("k"), 1))
            assertEquals(2L, t.getLong(key("k"), 2L))
            assertEquals(3.5, t.getDouble(key("k"), 3.5))
            assertEquals(FeatureValue.NullValue, t.getObject(key("k"), FeatureValue.NullValue))
        }
        assertDefaults()
        lifecycle.beginInitialize()
        assertDefaults()
        lifecycle.markReady()
        lifecycle.beginClose()
        assertDefaults()
        lifecycle.markClosed()
        assertDefaults()
        assertEquals(0, calls.get())
    }

    @Test
    fun `evaluates only once the lifecycle is ready`() {
        val lifecycle = RuntimeLifecycle()
        val t = toggleFor(ScriptedProvider { _, _ -> true }, lifecycle = lifecycle)
        assertEquals(false, t.isEnabled(key("k"), false))
        lifecycle.beginInitialize()
        lifecycle.markReady()
        assertEquals(true, t.isEnabled(key("k"), false))
    }
}
