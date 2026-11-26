package io.github.kdanzoff.togglebox.core.application

import io.github.kdanzoff.togglebox.core.application.api.RuntimeState
import io.github.kdanzoff.togglebox.core.application.service.RuntimeLifecycle
import io.github.kdanzoff.togglebox.core.domain.exception.FeatureToggleStateException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RuntimeLifecycleTest {
    private fun ready() =
        RuntimeLifecycle().also {
            assertTrue(it.beginInitialize())
            it.markReady()
        }

    @Test
    fun `happy path`() {
        val l = RuntimeLifecycle()
        assertEquals(RuntimeState.CREATED, l.state)
        assertTrue(l.beginInitialize())
        assertEquals(RuntimeState.INITIALIZING, l.state)
        l.markReady()
        assertEquals(RuntimeState.READY, l.state)
        l.requireReady()
        assertTrue(l.beginClose())
        assertEquals(RuntimeState.CLOSING, l.state)
        l.markClosed()
        assertEquals(RuntimeState.CLOSED, l.state)
    }

    @Test
    fun `second initialize is a no-op when ready and throws otherwise`() {
        val l = ready()
        assertFalse(l.beginInitialize())
        assertEquals(RuntimeState.READY, l.state)

        val initializing = RuntimeLifecycle().also { it.beginInitialize() }
        assertFailsWith<FeatureToggleStateException> { initializing.beginInitialize() }

        val closing = ready().also { it.beginClose() }
        assertFailsWith<FeatureToggleStateException> { closing.beginInitialize() }
        closing.markClosed()
        assertFailsWith<FeatureToggleStateException> { closing.beginInitialize() }
    }

    @Test
    fun `failed initialization ends closed and closing afterwards is a no-op`() {
        val l = RuntimeLifecycle()
        l.beginInitialize()
        l.markInitializationFailed()
        assertEquals(RuntimeState.CLOSED, l.state)
        assertFalse(l.beginClose())
    }

    @Test
    fun `close is allowed from created and initializing and is idempotent`() {
        val created = RuntimeLifecycle()
        assertTrue(created.beginClose())
        assertFalse(created.beginClose())
        val initializing = RuntimeLifecycle().also { it.beginInitialize() }
        assertTrue(initializing.beginClose())
        initializing.markClosed()
        assertFalse(initializing.beginClose())
    }

    @Test
    fun `illegal transitions throw`() {
        val l = RuntimeLifecycle()
        assertFailsWith<FeatureToggleStateException> { l.markReady() }
        assertFailsWith<FeatureToggleStateException> { l.markInitializationFailed() }
        assertFailsWith<FeatureToggleStateException> { l.markClosed() }
        assertFailsWith<FeatureToggleStateException> { l.requireReady() }
        val r = ready()
        assertFailsWith<FeatureToggleStateException> { r.markReady() }
        assertFailsWith<FeatureToggleStateException> { r.markClosed() }
        r.beginClose()
        assertFailsWith<FeatureToggleStateException> { r.requireReady() }
        assertEquals(RuntimeState.CLOSING, r.state)
    }

    @Test
    fun `concurrent close has exactly one winner`() {
        val threads = 64
        repeat(50) {
            val l = ready()
            val wins = AtomicInteger()
            val start = CountDownLatch(1)
            val done = CountDownLatch(threads)
            val pool = Executors.newFixedThreadPool(threads)
            try {
                repeat(threads) {
                    pool.execute {
                        start.await()
                        if (l.beginClose()) wins.incrementAndGet()
                        done.countDown()
                    }
                }
                start.countDown()
                assertTrue(done.await(10, TimeUnit.SECONDS))
            } finally {
                pool.shutdownNow()
            }
            assertEquals(1, wins.get())
            assertEquals(RuntimeState.CLOSING, l.state)
        }
    }

    @Test
    fun `concurrent initialize has exactly one initializer`() {
        val threads = 32
        val l = RuntimeLifecycle()
        val initializers = AtomicInteger()
        val rejected = AtomicInteger()
        val start = CountDownLatch(1)
        val done = CountDownLatch(threads)
        val pool = Executors.newFixedThreadPool(threads)
        try {
            repeat(threads) {
                pool.execute {
                    start.await()
                    try {
                        if (l.beginInitialize()) initializers.incrementAndGet()
                    } catch (expected: FeatureToggleStateException) {
                        rejected.incrementAndGet()
                    }
                    done.countDown()
                }
            }
            start.countDown()
            assertTrue(done.await(10, TimeUnit.SECONDS))
        } finally {
            pool.shutdownNow()
        }
        assertEquals(1, initializers.get())
        assertEquals(threads - 1, rejected.get())
    }
}
