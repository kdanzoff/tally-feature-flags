package io.github.kdanzoff.tally.openfeature

import dev.openfeature.sdk.OpenFeatureAPI
import io.github.kdanzoff.tally.core.FeatureContext
import io.github.kdanzoff.tally.core.FeatureKey
import io.github.kdanzoff.tally.core.FeatureToggleConfiguration
import io.github.kdanzoff.tally.core.FeatureToggleException
import io.github.kdanzoff.tally.core.FeatureToggleInitializationException
import io.github.kdanzoff.tally.core.FeatureToggleStateException
import io.github.kdanzoff.tally.core.RuntimeHealth
import io.github.kdanzoff.tally.core.RuntimeState
import io.github.kdanzoff.tally.openfeature.OpenFeatureRuntime
import io.github.kdanzoff.tally.openfeature.ScriptedProvider
import io.github.kdanzoff.tally.openfeature.TestManaged
import io.github.kdanzoff.tally.openfeature.awaitOk
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OpenFeatureRuntimeTest {
    private val api = OpenFeatureAPI.createIsolated()
    private val flag = FeatureKey("flag")

    private fun config(
        failFast: Boolean = true,
        timeout: Duration = Duration.ofSeconds(5),
        name: String = "rt",
    ) = FeatureToggleConfiguration
        .builder(name)
        .failFast(failFast)
        .initializationTimeout(timeout)
        .build()

    private fun runtime(
        managed: TestManaged,
        config: FeatureToggleConfiguration = config(),
    ) = OpenFeatureRuntime(config, managed, api)

    private fun provider(
        value: Any? = true,
        initDelayMillis: Long = 0,
        initFailure: Exception? = null,
    ) = ScriptedProvider(initDelayMillis = initDelayMillis, initFailure = initFailure) { _, _ -> value }

    @Test
    fun `initialize makes runtime ready and evaluates`() {
        val managed = TestManaged(provider())
        runtime(managed).use { rt ->
            assertEquals(RuntimeState.CREATED, rt.state)
            assertEquals(RuntimeHealth.DOWN, rt.health)
            assertEquals(false, rt.featureToggle.isEnabled(flag, false))
            rt.initialize()
            assertEquals(RuntimeState.READY, rt.state)
            assertEquals(RuntimeHealth.UP, rt.health)
            assertEquals(true, rt.featureToggle.isEnabled(flag, false))
            assertNull(rt.initializationError)
        }
    }

    @Test
    fun `second initialize is a no-op`() {
        val managed = TestManaged(provider())
        val rt = runtime(managed)
        rt.initialize()
        rt.initialize()
        assertEquals(RuntimeState.READY, rt.state)
        rt.close()
        assertEquals(1, managed.closes.get())
    }

    @Test
    fun `initialize after close throws state exception`() {
        val rt = runtime(TestManaged(provider()))
        rt.initialize()
        rt.close()
        assertFailsWith<FeatureToggleStateException> { rt.initialize() }
    }

    @Test
    fun `init failure with failFast throws and releases the provider`() {
        val p = provider(initFailure = IllegalStateException("boom"))
        val managed = TestManaged(p)
        val rt = runtime(managed)
        val ex = assertFailsWith<FeatureToggleInitializationException> { rt.initialize() }
        assertNotNull(ex.cause)
        assertEquals(RuntimeState.CLOSED, rt.state)
        assertEquals(1, managed.closes.get())
        assertTrue(p.shutdownLatch.awaitOk(), "OpenFeature must shut the provider down")
        assertEquals(false, rt.featureToggle.isEnabled(flag, false))
        rt.close()
        assertEquals(1, managed.closes.get())
    }

    @Test
    fun `init timeout with failFast throws and releases the provider`() {
        val managed = TestManaged(provider(initDelayMillis = 5_000))
        val rt = runtime(managed, config(timeout = Duration.ofMillis(200)))
        val started = System.nanoTime()
        val ex = assertFailsWith<FeatureToggleInitializationException> { rt.initialize() }
        assertTrue(ex.message!!.contains("timed out"))
        assertTrue(Duration.ofNanos(System.nanoTime() - started) < Duration.ofSeconds(4), "must not wait for the slow provider")
        assertEquals(RuntimeState.CLOSED, rt.state)
        assertEquals(1, managed.closes.get())
    }

    @Test
    fun `init failure without failFast goes ready and returns defaults`() {
        val managed = TestManaged(provider(initFailure = IllegalStateException("boom")))
        val rt = runtime(managed, config(failFast = false))
        rt.initialize()
        assertEquals(RuntimeState.READY, rt.state)
        assertNotNull(rt.initializationError)
        assertEquals(RuntimeHealth.DEGRADED, rt.health)
        assertEquals(false, rt.featureToggle.isEnabled(flag, false))
        assertEquals("d", rt.featureToggle.getString(flag, "d"))
        rt.close()
        assertEquals(1, managed.closes.get())
        assertEquals(RuntimeState.CLOSED, rt.state)
        assertEquals(RuntimeHealth.DOWN, rt.health)
    }

    @Test
    fun `close during initialize aborts initialization and releases exactly once`() {
        val managed = TestManaged(provider(initDelayMillis = 400))
        val rt = runtime(managed)
        val pool = Executors.newSingleThreadExecutor()
        try {
            val init = pool.submit { rt.initialize() }
            Thread.sleep(100)
            rt.close()
            val failure = assertFailsWith<java.util.concurrent.ExecutionException> { init.get() }
            assertTrue(failure.cause is FeatureToggleInitializationException)
            assertEquals(RuntimeState.CLOSED, rt.state)
            assertEquals(1, managed.closes.get())
        } finally {
            pool.shutdownNow()
        }
    }

    @Test
    fun `evaluate after close returns the default`() {
        val rt = runtime(TestManaged(provider()))
        rt.initialize()
        assertEquals(true, rt.featureToggle.isEnabled(flag, false))
        rt.close()
        assertEquals(false, rt.featureToggle.isEnabled(flag, false))
        assertEquals(RuntimeState.CLOSED, rt.state)
    }

    @Test
    fun `close is idempotent and shuts the openfeature provider down once`() {
        val p = provider()
        val managed = TestManaged(p)
        val rt = runtime(managed)
        rt.initialize()
        rt.close()
        rt.close()
        assertEquals(1, managed.closes.get())
        assertTrue(p.shutdownLatch.awaitOk())
        assertEquals(1, p.shutdowns.get())
    }

    @Test
    fun `concurrent close closes the provider exactly once`() {
        val managed = TestManaged(provider())
        val rt = runtime(managed)
        rt.initialize()
        val pool = Executors.newFixedThreadPool(16)
        val go = CountDownLatch(1)
        val futures =
            (1..16).map {
                pool.submit {
                    go.await()
                    rt.close()
                }
            }
        go.countDown()
        futures.forEach { it.get() }
        pool.shutdown()
        assertEquals(1, managed.closes.get())
        assertEquals(RuntimeState.CLOSED, rt.state)
    }

    @Test
    fun `failing provider close is reported after everything is released`() {
        val p = provider()
        val managed = TestManaged(p, closeFailure = IllegalStateException("close-boom"))
        val rt = runtime(managed)
        rt.initialize()
        val ex = assertFailsWith<FeatureToggleException> { rt.close() }
        assertEquals("close-boom", ex.cause?.message)
        assertEquals(RuntimeState.CLOSED, rt.state)
        assertTrue(p.shutdownLatch.awaitOk())
        rt.close()
    }

    @Test
    fun `default context is merged under invocation context`() {
        var seen: dev.openfeature.sdk.EvaluationContext? = null
        val p =
            ScriptedProvider { _, c ->
                seen = c
                true
            }
        val cfg =
            FeatureToggleConfiguration
                .builder("rt")
                .defaultContext(FeatureContext("base", mapOf("a" to "1", "b" to "2")))
                .build()
        OpenFeatureRuntime(cfg, TestManaged(p), api).use { rt ->
            rt.initialize()
            rt.featureToggle.isEnabled(flag, false, FeatureContext(null, mapOf("b" to "override")))
        }
        assertEquals("base", seen?.targetingKey)
        assertEquals("1", seen?.getValue("a")?.asString())
        assertEquals("override", seen?.getValue("b")?.asString())
    }
}
