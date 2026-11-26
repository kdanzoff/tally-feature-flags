package io.github.kdanzoff.togglebox.poc.growthbook

import growthbook.sdk.java.GrowthBook
import growthbook.sdk.java.model.GBContext
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * DEMONSTRATION of why spec 8.1 forbids `setAttributes(...)` then `feature(...)` on a shared instance.
 * This test PASSES when the leak is observed (cross-talk > 0); it is evidence, not a regression guard
 * for our code. The legacy [GrowthBook] class has no per-call user context.
 */
class LegacyStatefulLeakTest {
    @Test
    fun `legacy shared GrowthBook with setAttributes then getFeatureValue leaks across threads`() {
        val features = Payloads.V1.substringAfter("\"features\":").dropLast(1)
        val gb =
            GrowthBook(
                GBContext
                    .builder()
                    .featuresJson(features)
                    .attributesJson("""{"plan":"free"}""")
                    .build(),
            )
        val threads = 32
        val perThread = 2000
        val wrong = AtomicInteger()
        val pool = Executors.newFixedThreadPool(threads)
        val start = CountDownLatch(1)
        val done = CountDownLatch(threads)
        repeat(threads) { t ->
            pool.execute {
                start.await()
                repeat(perThread) { i ->
                    val plan = Payloads.PLANS[(t + i) % 3]
                    gb.setAttributes("""{"id":"u$t-$i","plan":"$plan"}""")
                    val name = gb.getFeatureValue("plan-name", "default")
                    if (name != Payloads.EXPECTED_NAME[plan]) wrong.incrementAndGet()
                }
                done.countDown()
            }
        }
        start.countDown()
        assertTrue(done.await(120, TimeUnit.SECONDS))
        pool.shutdown()
        println("POC-RESULT legacy-shared-setAttributes: wrong results=${wrong.get()} of ${threads * perThread}")
        assertTrue(wrong.get() > 0, "expected the legacy stateful pattern to leak under contention")
        gb.destroy()
    }
}
