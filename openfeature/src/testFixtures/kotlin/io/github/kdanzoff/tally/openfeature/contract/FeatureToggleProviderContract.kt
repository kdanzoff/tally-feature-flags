package io.github.kdanzoff.tally.openfeature.contract

import dev.openfeature.sdk.OpenFeatureAPI
import io.github.kdanzoff.tally.core.application.api.FeatureToggle
import io.github.kdanzoff.tally.core.application.api.FeatureToggleRuntime
import io.github.kdanzoff.tally.core.application.api.RuntimeState
import io.github.kdanzoff.tally.core.domain.exception.FeatureToggleInitializationException
import io.github.kdanzoff.tally.core.domain.model.FeatureContext
import io.github.kdanzoff.tally.core.domain.model.FeatureKey
import io.github.kdanzoff.tally.core.domain.value.FeatureValue
import io.github.kdanzoff.tally.openfeature.contract.ContractFlags.Companion.ATTRIBUTE_PLAN
import io.github.kdanzoff.tally.openfeature.contract.ContractFlags.Companion.KEY_COLOR
import io.github.kdanzoff.tally.openfeature.contract.ContractFlags.Companion.KEY_ENABLED
import io.github.kdanzoff.tally.openfeature.contract.ContractFlags.Companion.KEY_LIMIT
import io.github.kdanzoff.tally.openfeature.contract.ContractFlags.Companion.KEY_MISSING
import io.github.kdanzoff.tally.openfeature.contract.ContractFlags.Companion.KEY_PAYLOAD
import io.github.kdanzoff.tally.openfeature.contract.ContractFlags.Companion.KEY_PLAN
import io.github.kdanzoff.tally.openfeature.contract.ContractFlags.Companion.KEY_RATIO
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Behaviours every provider module must satisfy (docs/design/e5-providers.md P2). A provider module's test extends this
 * class and implements the small harness below; the inherited `@Test` methods then run against the real provider and a
 * mock vendor backend.
 *
 * Runtimes returned by [newRuntime] / [newUnreachableRuntime] must be created through `FeatureToggleRuntimeFactory` (or
 * `OpenFeatureRuntime`) on the process-wide `OpenFeatureAPI`, with a short initialization timeout (<= 5 s) and
 * `failFast = true` for [newRuntime]. They must be uninitialized: the suite calls `initialize()` itself. The suite closes
 * everything it creates, backends and runtimes, after each test.
 */
public abstract class FeatureToggleProviderContract {
    private val closeables = ConcurrentLinkedQueue<AutoCloseable>()

    /** Declared vendor deviations (see [Deviation]). */
    protected open val deviations: Set<Deviation> get() = emptySet()

    /** Starts a backend serving [flags]. */
    protected abstract fun startBackend(flags: ContractFlags): ContractBackend

    /** Creates an uninitialized runtime (`failFast = true`) talking to [backend]. */
    protected abstract fun newRuntime(backend: ContractBackend): FeatureToggleRuntime

    /** Creates an uninitialized runtime whose backend cannot be reached (e.g. a closed local port). */
    protected abstract fun newUnreachableRuntime(failFast: Boolean): FeatureToggleRuntime

    @AfterEach
    public fun closeContractResources() {
        val failures = mutableListOf<Throwable>()
        generateSequence { closeables.poll() }.toList().asReversed().forEach { runCatching { it.close() }.onFailure(failures::add) }
        failures.firstOrNull()?.let { throw it }
    }

    private fun backend(flags: ContractFlags = ContractFlags()): ContractBackend = startBackend(flags).also(closeables::add)

    private fun ready(flags: ContractFlags = ContractFlags()): FeatureToggleRuntime = ready(backend(flags))

    private fun ready(backend: ContractBackend): FeatureToggleRuntime = newRuntime(backend).also(closeables::add).also { it.initialize() }

    private fun key(value: String) = FeatureKey(value)

    private fun ctx(
        plan: String?,
        targetingKey: String = "user-1",
    ) = FeatureContext(targetingKey, if (plan == null) emptyMap() else mapOf(ATTRIBUTE_PLAN to plan))

    private fun FeatureToggle.assertAllDefaults() {
        assertEquals("fallback", getString(key(KEY_COLOR), "fallback"))
        assertEquals(-7, getInt(key(KEY_LIMIT), -7))
        assertEquals(-7L, getLong(key(KEY_LIMIT), -7L))
        assertEquals(-1.5, getDouble(key(KEY_RATIO), -1.5))
        assertEquals(true, isEnabled(key(KEY_ENABLED), true))
        assertEquals(FeatureValue.NullValue, getObject(key(KEY_PAYLOAD), FeatureValue.NullValue))
        assertEquals("fallback", getString(key(KEY_PLAN), "fallback", ctx("pro")))
    }

    @Test
    public fun `resolves boolean flags and honours the flag value over the caller default`() {
        ready(ContractFlags(enabled = true)).featureToggle.let {
            assertEquals(true, it.isEnabled(key(KEY_ENABLED), false))
        }
        ready(ContractFlags(enabled = false)).featureToggle.let {
            assertEquals(false, it.isEnabled(key(KEY_ENABLED), true))
        }
    }

    @Test
    public fun `resolves string flags`() {
        val toggle = ready(ContractFlags(color = "green")).featureToggle
        assertEquals("green", toggle.getString(key(KEY_COLOR), "default"))
    }

    @Test
    public fun `resolves number flags as int, long and double`() {
        val toggle = ready(ContractFlags(limit = 42, ratio = 2.5)).featureToggle
        assertEquals(42, toggle.getInt(key(KEY_LIMIT), -1))
        assertEquals(42L, toggle.getLong(key(KEY_LIMIT), -1L))
        assertEquals(42.0, toggle.getDouble(key(KEY_LIMIT), -1.0))
        assertEquals(2.5, toggle.getDouble(key(KEY_RATIO), -1.0))
    }

    @Test
    public fun `resolves object flags`() {
        val flags = ContractFlags()
        val toggle = ready(flags).featureToggle
        val actual = toggle.getObject(key(KEY_PAYLOAD), FeatureValue.NullValue)
        assertEquals(FeatureValue.of(flags.payload), actual)
    }

    @Test
    public fun `missing flags return the caller default for every type`() {
        val toggle = ready().featureToggle
        assertEquals(true, toggle.isEnabled(key(KEY_MISSING), true))
        assertEquals(false, toggle.isEnabled(key(KEY_MISSING), false))
        assertEquals("dflt", toggle.getString(key(KEY_MISSING), "dflt"))
        assertEquals(-3, toggle.getInt(key(KEY_MISSING), -3))
        assertEquals(-3L, toggle.getLong(key(KEY_MISSING), -3L))
        assertEquals(-3.25, toggle.getDouble(key(KEY_MISSING), -3.25))
        val fallback = FeatureValue.of(mapOf("fallback" to true))
        assertEquals(fallback, toggle.getObject(key(KEY_MISSING), fallback))
    }

    @Test
    public fun `attribute dependent flag follows the plan attribute`() {
        val flags = ContractFlags()
        val toggle = ready(flags).featureToggle
        for (plan in listOf("free", "pro", "enterprise", null)) {
            assertEquals(flags.planValueFor(plan), toggle.getString(key(KEY_PLAN), "dflt", ctx(plan)), "plan=$plan")
        }
    }

    @Test
    public fun `consecutive per-call contexts are independent of each other`() {
        // Each call is fully described by its own context; nothing may stick from the previous call.
        val flags = ContractFlags()
        val toggle = ready(flags).featureToggle
        assertEquals("free-tier", toggle.getString(key(KEY_PLAN), "dflt", ctx("free", "a")))
        assertEquals("pro-tier", toggle.getString(key(KEY_PLAN), "dflt", ctx("pro", "a")))
        assertEquals("free-tier", toggle.getString(key(KEY_PLAN), "dflt", ctx("free", "b")))
    }

    @Test
    public fun `initialization reaches READY and is idempotent`() {
        val runtime = newRuntime(backend()).also(closeables::add)
        assertEquals(RuntimeState.CREATED, runtime.state)
        runtime.initialize()
        assertEquals(RuntimeState.READY, runtime.state)
        runtime.initialize()
        assertEquals(RuntimeState.READY, runtime.state)
    }

    @Test
    public fun `evaluation before initialization returns the caller defaults`() {
        val runtime = newRuntime(backend()).also(closeables::add)
        runtime.featureToggle.assertAllDefaults()
    }

    @Test
    public fun `evaluation after close returns the caller defaults and close is idempotent`() {
        val runtime = ready()
        assertEquals("blue", runtime.featureToggle.getString(key(KEY_COLOR), "fallback"))
        runtime.close()
        assertEquals(RuntimeState.CLOSED, runtime.state)
        runtime.featureToggle.assertAllDefaults()
        runtime.close()
        assertEquals(RuntimeState.CLOSED, runtime.state)
    }

    @Test
    public fun `losing the backend never makes evaluation throw`() {
        val flags = ContractFlags()
        val backend = backend(flags)
        val runtime = ready(backend)
        backend.breakTransport()
        repeat(20) {
            // A vendor SDK may keep serving its last known value or fall back to the default; nothing else is allowed.
            val color = runtime.featureToggle.getString(key(KEY_COLOR), "fallback")
            assertTrue(color == "fallback" || color == flags.color, "unexpected value '$color'")
            assertEquals("dflt", runtime.featureToggle.getString(key(KEY_MISSING), "dflt"))
            assertEquals(-1, runtime.featureToggle.getInt(key(KEY_MISSING), -1))
        }
        runtime.close()
        assertEquals(RuntimeState.CLOSED, runtime.state)
    }

    @Test
    public fun `unreachable backend with failFast false yields a ready runtime that returns defaults`() {
        val runtime = newUnreachableRuntime(failFast = false).also(closeables::add)
        runtime.initialize()
        assertEquals(RuntimeState.READY, runtime.state)
        runtime.featureToggle.assertAllDefaults()
    }

    @Test
    public fun `unreachable backend with failFast true fails initialization unless the provider is lazy`() {
        val runtime = newUnreachableRuntime(failFast = true).also(closeables::add)
        if (Deviation.TRANSPORT_FAILURE_AS_FLAG_NOT_FOUND in deviations) {
            runtime.initialize()
            assertEquals(RuntimeState.READY, runtime.state)
            runtime.featureToggle.assertAllDefaults()
        } else {
            assertFailsWith<FeatureToggleInitializationException> { runtime.initialize() }
            assertEquals(RuntimeState.CLOSED, runtime.state)
        }
    }

    @Test
    public fun `two runtimes with different flag sets work simultaneously and closing one leaves the other working`() {
        val a = ready(ContractFlags(color = "A", limit = 1, planFallback = "A-other"))
        val b = ready(ContractFlags(color = "B", limit = 2, planFallback = "B-other"))
        assertEquals("A", a.featureToggle.getString(key(KEY_COLOR), "d"))
        assertEquals("B", b.featureToggle.getString(key(KEY_COLOR), "d"))
        assertEquals(1, a.featureToggle.getInt(key(KEY_LIMIT), 0))
        assertEquals(2, b.featureToggle.getInt(key(KEY_LIMIT), 0))
        assertEquals("A-other", a.featureToggle.getString(key(KEY_PLAN), "d", ctx(null)))
        assertEquals("B-other", b.featureToggle.getString(key(KEY_PLAN), "d", ctx(null)))

        a.close()
        assertEquals("d", a.featureToggle.getString(key(KEY_COLOR), "d"))
        assertEquals("B", b.featureToggle.getString(key(KEY_COLOR), "d"))
        assertEquals(RuntimeState.READY, b.state)
    }

    @Test
    public fun `two runtimes can share one backend`() {
        val backend = backend()
        val a = ready(backend)
        val b = ready(backend)
        assertNotEquals(a, b)
        a.close()
        assertEquals("blue", b.featureToggle.getString(key(KEY_COLOR), "d"))
    }

    @Test
    public fun `concurrent evaluation of distinct contexts has no cross-talk`() {
        val flags = ContractFlags()
        val toggle = ready(flags).featureToggle
        val plans = listOf("free", "pro", "enterprise", null)
        val failures = ConcurrentLinkedQueue<String>()
        val start = CountDownLatch(1)
        val executor = Executors.newFixedThreadPool(THREADS)
        try {
            val done =
                (0 until THREADS).map { thread ->
                    executor.submit {
                        start.await()
                        val plan = plans[thread % plans.size]
                        val expected = flags.planValueFor(plan)
                        repeat(ITERATIONS) { i ->
                            val actual = toggle.getString(key(KEY_PLAN), "dflt", ctx(plan, "user-$thread-$i"))
                            if (actual != expected) failures += "thread=$thread plan=$plan expected=$expected actual=$actual"
                            if (toggle.getString(key(KEY_COLOR), "dflt") != flags.color) failures += "thread=$thread color mismatch"
                        }
                    }
                }
            start.countDown()
            done.forEach { it.get(CONCURRENCY_TIMEOUT_SECONDS, TimeUnit.SECONDS) }
        } finally {
            executor.shutdownNow()
        }
        assertTrue(failures.isEmpty(), "cross-talk detected: ${failures.take(5)}")
    }

    @Test
    public fun `runtimes never touch the default provider or the global evaluation context`() {
        val api = OpenFeatureAPI.getInstance()
        val provider = api.provider
        val context = api.evaluationContext
        val runtime = ready()
        assertSame(provider, api.provider)
        assertEquals("blue", runtime.featureToggle.getString(key(KEY_COLOR), "d"))
        runtime.close()
        assertSame(provider, api.provider)
        assertSame(context, api.evaluationContext)
    }

    private companion object {
        const val THREADS = 64
        const val ITERATIONS = 200
        const val CONCURRENCY_TIMEOUT_SECONDS = 60L
    }
}
