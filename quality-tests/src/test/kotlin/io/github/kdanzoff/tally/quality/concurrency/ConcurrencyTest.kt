package io.github.kdanzoff.tally.quality.concurrency

import dev.openfeature.sdk.FeatureProvider
import dev.openfeature.sdk.OpenFeatureAPI
import io.github.kdanzoff.tally.core.FeatureContext
import io.github.kdanzoff.tally.core.FeatureKey
import io.github.kdanzoff.tally.core.FeatureToggleConfiguration
import io.github.kdanzoff.tally.core.FeatureToggleRuntime
import io.github.kdanzoff.tally.core.InitializationSettings
import io.github.kdanzoff.tally.core.RuntimeState
import io.github.kdanzoff.tally.openfeature.OpenFeatureRuntime
import io.github.kdanzoff.tally.openfeature.OpenFeatureToggleRuntimeFactory
import io.github.kdanzoff.tally.provider.growthbook.GrowthBookFeatureProviderConfiguration
import io.github.kdanzoff.tally.provider.growthbook.GrowthBookFeatureProviderFactory
import io.github.kdanzoff.tally.provider.posthog.PostHogFeatureProviderConfiguration
import io.github.kdanzoff.tally.provider.posthog.PostHogFeatureProviderFactory
import java.time.Duration
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Spec 14.6 concurrency suite (docs/design/e7-quality.md Q2). Three real runtimes live in one JVM, all on the shared global
 * OpenFeatureAPI singleton: two backed by the real PostHog provider and one by the real GrowthBook SDK, each talking to its own
 * in-process loopback server. Every server answers with a value derived from the request identity and a per-backend prefix, so
 * a wrong value means a leak between users (targeting keys, attributes) or between runtimes.
 */
class ConcurrencyTest {
    private companion object {
        const val THREADS = 64
        const val ITERATIONS = 40
        const val DEFAULT = "DEFAULT"
        const val AWAIT_SECONDS = 120L
        val USER_KEY = FeatureKey(ECHO_USER)
        val TENANT_KEY = FeatureKey(ECHO_TENANT)
    }

    private class Backend(
        val prefix: String,
        val runtime: FeatureToggleRuntime,
        val server: FakePostHog? = null,
    )

    private val closeables = ArrayList<AutoCloseable>()
    private lateinit var a: Backend
    private lateinit var b: Backend
    private lateinit var g: Backend
    private lateinit var defaultProviderBefore: FeatureProvider

    private fun config(defaultContext: FeatureContext = FeatureContext.EMPTY) =
        // The SAME configured name for every runtime on purpose: the runtime makes it unique.
        FeatureToggleConfiguration("quality", defaultContext, InitializationSettings(true, Duration.ofSeconds(20)))

    private fun postHog(
        prefix: String,
        defaultContext: FeatureContext = FeatureContext.EMPTY,
    ): Backend {
        val server = FakePostHog(prefix).also(closeables::add)
        val runtime =
            OpenFeatureToggleRuntimeFactory
                .builder()
                .register(PostHogFeatureProviderFactory())
                .build()
                .create(
                    config(defaultContext),
                    PostHogFeatureProviderConfiguration("phc_quality_$prefix", server.host, sendFeatureFlagEvents = false),
                ).also(closeables::add)
        runtime.initialize()
        return Backend(prefix, runtime, server)
    }

    private fun growthBook(prefix: String): Backend {
        val server = FakeGrowthBook(prefix).also(closeables::add)
        val runtime =
            OpenFeatureToggleRuntimeFactory
                .builder()
                .register(GrowthBookFeatureProviderFactory())
                .build()
                .create(
                    config(),
                    GrowthBookFeatureProviderConfiguration(
                        server.key,
                        server.apiHost,
                        null,
                        Duration.ofSeconds(60),
                        Duration.ofSeconds(10),
                    ),
                ).also(closeables::add)
        runtime.initialize()
        return Backend(prefix, runtime)
    }

    @BeforeTest
    fun start() {
        defaultProviderBefore = OpenFeatureAPI.getInstance().provider
        a = postHog("A", FeatureContext(attributes = mapOf("tenant" to "default-A")))
        b = postHog("B", FeatureContext(attributes = mapOf("tenant" to "default-B")))
        g = growthBook("G")
    }

    @AfterTest
    fun stop() {
        closeables.reversed().forEach { runCatching { it.close() } }
        // No test may replace or touch the default provider.
        assertSame(defaultProviderBefore, OpenFeatureAPI.getInstance().provider, "the default OpenFeature provider changed")
    }

    private fun user(thread: Int) = "user-$thread"

    private fun context(
        thread: Int,
        iteration: Int,
    ) = FeatureContext(user(thread), mapOf("tenant" to tenantName(thread + iteration)))

    /**
     * Evaluates both echo flags of [backend] for one user/tenant; any mismatch is added to [failures].
     * [allowDefault] tolerates the caller default (a runtime that is being closed).
     */
    private fun probe(
        backend: Backend,
        thread: Int,
        iteration: Int,
        failures: ConcurrentLinkedQueue<String>,
        allowDefault: Boolean = false,
    ) {
        val ctx = context(thread, iteration)
        val toggle = backend.runtime.featureToggle
        val gotUser = toggle.getString(USER_KEY, DEFAULT, ctx)
        val gotTenant = toggle.getString(TENANT_KEY, DEFAULT, ctx)
        val expectedUser = expectedUser(backend.prefix, user(thread))
        val expectedTenant = expectedTenant(backend.prefix, tenantName(thread + iteration))
        if (gotUser != expectedUser && !(allowDefault && gotUser == DEFAULT)) {
            failures += "runtime ${backend.prefix} thread $thread iteration $iteration user flag: expected $expectedUser but got $gotUser"
        }
        if (gotTenant != expectedTenant && !(allowDefault && gotTenant == DEFAULT)) {
            failures +=
                "runtime ${backend.prefix} thread $thread iteration $iteration tenant flag: expected $expectedTenant but got $gotTenant"
        }
    }

    /** Runs [body] on [THREADS] threads released at the same instant; exceptions in a worker become failures. */
    private fun runConcurrently(
        failures: ConcurrentLinkedQueue<String>,
        body: (thread: Int) -> Unit,
    ) {
        val pool = Executors.newFixedThreadPool(THREADS)
        val ready = CountDownLatch(THREADS)
        val go = CountDownLatch(1)
        try {
            val futures =
                (0 until THREADS).map { t ->
                    pool.submit {
                        ready.countDown()
                        go.await()
                        try {
                            body(t)
                        } catch (
                            @Suppress("TooGenericExceptionCaught") e: Throwable,
                        ) {
                            failures += "thread $t threw $e"
                        }
                    }
                }
            assertTrue(ready.await(AWAIT_SECONDS, TimeUnit.SECONDS), "workers did not start")
            go.countDown()
            futures.forEach { it.get(AWAIT_SECONDS, TimeUnit.SECONDS) }
        } finally {
            pool.shutdownNow()
        }
    }

    private fun assertNoFailures(failures: ConcurrentLinkedQueue<String>) {
        assertTrue(failures.isEmpty(), "${failures.size} failures, first 10:\n${failures.take(10).joinToString("\n")}")
    }

    @Test
    fun `64 users with distinct targeting keys and attributes evaluate concurrently without leakage on every provider`() {
        val failures = ConcurrentLinkedQueue<String>()
        val checks = AtomicInteger()
        runConcurrently(failures) { t ->
            repeat(ITERATIONS) { i ->
                listOf(a, b, g).forEach { backend ->
                    probe(backend, t, i, failures)
                    checks.incrementAndGet()
                }
            }
        }
        assertNoFailures(failures)
        assertEquals(THREADS * ITERATIONS * 3, checks.get())
        // Proof that the real PostHog providers went over HTTP. The PostHog SDK caches per identity (distinct id + person properties),
        // so the number of requests is not THREADS * ITERATIONS; every distinct (user, tenant) pair must have reached the server.
        listOf(a, b).forEach {
            val requests = it.server!!.flagRequests.get()
            assertTrue(requests >= THREADS * TENANTS, "PostHog ${it.prefix} received only $requests flag requests")
        }
    }

    @Test
    fun `runtimes sharing one configured name still get distinct openfeature domains and never see each other's values`() {
        val domains = listOf(a, b, g).map { (it.runtime as io.github.kdanzoff.tally.openfeature.OpenFeatureRuntime).openFeatureDomain }
        assertEquals(3, domains.toSet().size, "domains must be unique: $domains")
        domains.forEach { assertTrue(it.startsWith("quality#")) }

        // The same user and tenant against all three runtimes at once: each answers with its own prefix only.
        val failures = ConcurrentLinkedQueue<String>()
        runConcurrently(failures) { t ->
            repeat(ITERATIONS) { i ->
                val ctx = context(t, i)
                listOf(a, b, g).forEach { backend ->
                    val got = backend.runtime.featureToggle.getString(USER_KEY, DEFAULT, ctx)
                    if (got != expectedUser(backend.prefix, user(t))) failures += "runtime ${backend.prefix} answered $got"
                }
            }
        }
        assertNoFailures(failures)
    }

    @Test
    fun `invocation context beats the runtime default context under concurrency`() {
        val failures = ConcurrentLinkedQueue<String>()
        runConcurrently(failures) { t ->
            repeat(ITERATIONS) { i ->
                // No per-call tenant: the runtime default tenant applies. With a per-call tenant it must win.
                val withDefault = b.runtime.featureToggle.getString(TENANT_KEY, DEFAULT, FeatureContext(user(t)))
                if (withDefault != expectedTenant("B", "default-B")) failures += "default tenant not applied: $withDefault"
                val tenant = tenantName(t + i)
                val overridden = b.runtime.featureToggle.getString(TENANT_KEY, DEFAULT, FeatureContext(user(t), mapOf("tenant" to tenant)))
                if (overridden != expectedTenant("B", tenant)) failures += "per-call tenant did not win: $overridden"
            }
        }
        assertNoFailures(failures)
    }

    @Test
    fun `closing one runtime while others evaluate does not affect them`() {
        val failures = ConcurrentLinkedQueue<String>()
        val warm = CountDownLatch(THREADS)
        val closed = CountDownLatch(1)
        val lateEvaluationsOnClosed = AtomicInteger()
        val closer =
            Thread {
                warm.await()
                a.runtime.close()
                closed.countDown()
            }.apply { isDaemon = true }
        closer.start()
        runConcurrently(failures) { t ->
            // Phase 1: everybody evaluates on all runtimes; A may be closed at any time (then it yields the caller default).
            repeat(ITERATIONS) { i ->
                probe(a, t, i, failures, allowDefault = true)
                probe(b, t, i, failures)
                probe(g, t, i, failures)
                if (i == 0) warm.countDown()
            }
            // Phase 2: A is certainly closed; it must answer the default only, the others must be untouched.
            closed.await()
            repeat(ITERATIONS) { i ->
                val gotA = a.runtime.featureToggle.getString(USER_KEY, DEFAULT, context(t, i))
                if (gotA != DEFAULT) failures += "closed runtime A answered $gotA"
                lateEvaluationsOnClosed.incrementAndGet()
                probe(b, t, i, failures)
                probe(g, t, i, failures)
            }
        }
        closer.join(AWAIT_SECONDS * 1000)
        assertNoFailures(failures)
        assertEquals(THREADS * ITERATIONS, lateEvaluationsOnClosed.get())
        assertEquals(RuntimeState.CLOSED, a.runtime.state)
        assertEquals(RuntimeState.READY, b.runtime.state)
        assertEquals(RuntimeState.READY, g.runtime.state)
    }

    @Test
    fun `closing every runtime concurrently from many threads is idempotent and leaves the default provider alone`() {
        val failures = ConcurrentLinkedQueue<String>()
        runConcurrently(failures) { t ->
            listOf(a, b, g)[t % 3].runtime.close()
        }
        assertNoFailures(failures)
        listOf(a, b, g).forEach { assertEquals(RuntimeState.CLOSED, it.runtime.state) }
        // Closed runtimes answer caller defaults, never an exception.
        listOf(a, b, g).forEach { assertEquals(DEFAULT, it.runtime.featureToggle.getString(USER_KEY, DEFAULT, context(1, 1))) }
        // The default provider is still the very same object (checked again in stop()).
        assertSame(defaultProviderBefore, OpenFeatureAPI.getInstance().provider)
        assertNotEquals(RuntimeState.READY, a.runtime.state)
    }

    @Test
    fun `a runtime created after another was closed works and the closed one stays closed`() {
        a.runtime.close()
        val c = postHog("C")
        val failures = ConcurrentLinkedQueue<String>()
        runConcurrently(failures) { t ->
            repeat(ITERATIONS) { i ->
                probe(c, t, i, failures)
                probe(g, t, i, failures)
                if (a.runtime.featureToggle.getString(USER_KEY, DEFAULT, context(t, i)) != DEFAULT) failures += "A not closed"
            }
        }
        assertNoFailures(failures)
        assertEquals(RuntimeState.CLOSED, a.runtime.state)
    }
}
