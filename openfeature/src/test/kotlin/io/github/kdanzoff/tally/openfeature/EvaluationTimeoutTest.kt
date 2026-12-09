package io.github.kdanzoff.tally.openfeature

import dev.openfeature.sdk.OpenFeatureAPI
import io.github.kdanzoff.tally.core.EvaluationSettings
import io.github.kdanzoff.tally.core.FeatureContext
import io.github.kdanzoff.tally.core.FeatureKey
import io.github.kdanzoff.tally.core.FeatureToggleConfiguration
import io.github.kdanzoff.tally.core.InitializationSettings
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EvaluationTimeoutTest {
    private val api = OpenFeatureAPI.createIsolated()
    private val flag = FeatureKey("flag")

    private fun runtime(
        timeout: Duration?,
        resolver: (String, dev.openfeature.sdk.EvaluationContext?) -> Any?,
    ): OpenFeatureRuntime {
        val config =
            FeatureToggleConfiguration(
                "eval-timeout",
                FeatureContext.EMPTY,
                InitializationSettings(),
                EvaluationSettings(timeout),
            )
        return OpenFeatureRuntime(config, TestManaged(ScriptedProvider(resolver = resolver)), api).also { it.initialize() }
    }

    @Test
    fun `a slow evaluation returns the caller default within the timeout`() {
        val release = CountDownLatch(1)
        runtime(Duration.ofMillis(150)) { _, _ ->
            release.await(10, TimeUnit.SECONDS)
            true
        }.use { rt ->
            val started = System.nanoTime()
            val result = rt.featureToggle.isEnabled(flag, false)
            val elapsed = Duration.ofNanos(System.nanoTime() - started)
            release.countDown()
            assertEquals(false, result)
            assertTrue(elapsed < Duration.ofSeconds(3), "blocked for $elapsed")
        }
    }

    @Test
    fun `a fast evaluation is unaffected by the timeout`() {
        runtime(Duration.ofSeconds(5)) { _, _ -> true }.use { rt ->
            assertEquals(true, rt.featureToggle.isEnabled(flag, false))
        }
    }

    @Test
    fun `without a timeout evaluation runs on the caller thread`() {
        var thread: Thread? = null
        runtime(null) { _, _ ->
            thread = Thread.currentThread()
            true
        }.use { rt ->
            assertEquals(true, rt.featureToggle.isEnabled(flag, false))
            assertEquals(Thread.currentThread(), thread)
        }
    }

    @Test
    fun `hung providers saturate the bulkhead and later evaluations return at once`() {
        val release = CountDownLatch(1)
        runtime(Duration.ofSeconds(30)) { _, _ ->
            release.await(30, TimeUnit.SECONDS)
            true
        }.use { rt ->
            val pool = Executors.newFixedThreadPool(80)
            try {
                // Fill the 64-thread bulkhead with evaluations that hang.
                repeat(64) { pool.submit { rt.featureToggle.isEnabled(flag, false) } }
                Thread.sleep(500)
                val started = System.nanoTime()
                val result = rt.featureToggle.isEnabled(flag, false)
                val elapsed = Duration.ofNanos(System.nanoTime() - started)
                assertEquals(false, result)
                assertTrue(elapsed < Duration.ofSeconds(2), "rejected evaluation blocked for $elapsed")
            } finally {
                release.countDown()
                pool.shutdownNow()
            }
        }
    }

    @Test
    fun `an evaluation after close returns the default and the worker pool is gone`() {
        val rt = runtime(Duration.ofSeconds(5)) { _, _ -> true }
        rt.close()
        assertEquals(false, rt.featureToggle.isEnabled(flag, false))
        assertTrue(Thread.getAllStackTraces().keys.none { it.name.startsWith("tally-eval-eval-timeout-") && it.isAlive && !it.isDaemon })
    }
}
