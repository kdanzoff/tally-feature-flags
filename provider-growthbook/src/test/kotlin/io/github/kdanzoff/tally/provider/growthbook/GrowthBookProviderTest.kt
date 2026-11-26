package io.github.kdanzoff.tally.provider.growthbook

import dev.openfeature.sdk.ErrorCode
import dev.openfeature.sdk.ImmutableContext
import dev.openfeature.sdk.MutableContext
import dev.openfeature.sdk.OpenFeatureAPI
import dev.openfeature.sdk.Value
import dev.openfeature.sdk.exceptions.OpenFeatureError
import java.time.Duration
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Values, lifecycle and OpenFeature integration of the productised GrowthBook provider. */
class GrowthBookProviderTest {
    private val api = OpenFeatureAPI.getInstance()

    private fun domain() = "gb-" + UUID.randomUUID()

    private fun ctx(
        id: String,
        plan: String,
    ) = MutableContext(id).add("plan", plan)

    @Test
    fun `all value types resolve through OpenFeatureAPI with the invocation context`() {
        FeatureServer(Payloads.V1).use { server ->
            val provider = managed(config(server))
            val d = domain()
            api.setProviderAndWait(d, provider.featureProvider)
            try {
                val c = api.getClient(d)
                assertEquals(true, c.getBooleanValue("plan-enabled", false, ctx("u1", "pro")))
                assertEquals(false, c.getBooleanValue("plan-enabled", true, ctx("u1", "free")))
                assertEquals("TEAM", c.getStringValue("plan-name", "dflt", ctx("u1", "team")))
                assertEquals(500, c.getIntegerValue("plan-limit", -1, ctx("u1", "team")))
                assertEquals(0.25, c.getDoubleValue("plan-ratio", -1.0, ctx("u1", "pro")))
                assertEquals(100.0, c.getDoubleValue("plan-limit", -1.0, ctx("u1", "pro")))
                val obj = c.getObjectValue("plan-config", Value(), ctx("u1", "pro")).asStructure()
                assertEquals("pro", obj.getValue("tier").asString())
                assertEquals(5.0, obj.getValue("seats").asDouble())
                assertEquals(2, obj.getValue("tags").asList().size)
            } finally {
                provider.close()
            }
        }
    }

    @Test
    fun `caller default is authoritative for unknown flags, wrong types and fractional or out of range integers`() {
        FeatureServer(Payloads.V1).use { server ->
            val provider = managed(config(server))
            val d = domain()
            api.setProviderAndWait(d, provider.featureProvider)
            try {
                val c = api.getClient(d)
                val missing = c.getStringDetails("no-such-flag", "caller-default", ctx("u1", "pro"))
                assertEquals("caller-default", missing.value)
                assertEquals(ErrorCode.FLAG_NOT_FOUND, missing.errorCode)

                val stringAsInt = c.getIntegerDetails("plan-name", 42, ctx("u1", "pro"))
                assertEquals(42, stringAsInt.value)
                assertEquals(ErrorCode.TYPE_MISMATCH, stringAsInt.errorCode)

                val intAsString = c.getStringDetails("plan-limit", "x", ctx("u1", "pro"))
                assertEquals("x", intAsString.value)
                assertEquals(ErrorCode.TYPE_MISMATCH, intAsString.errorCode)

                val boolAsDouble = c.getDoubleDetails("plan-enabled", 1.5, ctx("u1", "pro"))
                assertEquals(1.5, boolAsDouble.value)
                assertEquals(ErrorCode.TYPE_MISMATCH, boolAsDouble.errorCode)

                val fractional = c.getIntegerDetails("plan-ratio", 42, ctx("u1", "pro"))
                assertEquals(42, fractional.value)
                assertEquals(ErrorCode.TYPE_MISMATCH, fractional.errorCode)
            } finally {
                provider.close()
            }
        }
    }

    @Test
    fun `integers outside the Int range are a type mismatch`() {
        val payload = """{"features":{"big":{"defaultValue":3000000000},"neg":{"defaultValue":-5}}}"""
        FeatureServer(payload).use { server ->
            val provider = managed(config(server))
            val d = domain()
            api.setProviderAndWait(d, provider.featureProvider)
            try {
                val c = api.getClient(d)
                assertEquals(7, c.getIntegerValue("big", 7))
                assertEquals(ErrorCode.TYPE_MISMATCH, c.getIntegerDetails("big", 7).errorCode)
                assertEquals(3_000_000_000.0, c.getDoubleValue("big", 0.0))
                assertEquals(-5, c.getIntegerValue("neg", 7))
            } finally {
                provider.close()
            }
        }
    }

    @Test
    fun `client level context is used when the invocation gives none and the invocation context wins`() {
        FeatureServer(Payloads.V1).use { server ->
            val provider = managed(config(server))
            val d = domain()
            api.setProviderAndWait(d, provider.featureProvider)
            try {
                val c = api.getClient(d)
                c.setEvaluationContext(ImmutableContext("client-user", mapOf("plan" to Value("pro"))))
                assertEquals("PRO", c.getStringValue("plan-name", "x"))
                assertEquals("TEAM", c.getStringValue("plan-name", "x", ctx("inv", "team")))
                assertEquals("PRO", c.getStringValue("plan-name", "x"))
            } finally {
                provider.close()
            }
        }
    }

    @Test
    fun `the targeting key drives hash based rollouts deterministically`() {
        FeatureServer(Payloads.V1).use { server ->
            val provider = managed(config(server))
            val d = domain()
            api.setProviderAndWait(d, provider.featureProvider)
            try {
                val c = api.getClient(d)
                val first = (0 until 200).map { c.getBooleanValue("rollout", false, MutableContext("user-$it")) }
                val second = (0 until 200).map { c.getBooleanValue("rollout", false, MutableContext("user-$it")) }
                assertEquals(first, second)
                assertTrue(first.any { it } && first.any { !it }, "rollout must split")
            } finally {
                provider.close()
            }
        }
    }

    @Test
    fun `shared provider evaluates 32 threads x 2000 distinct users with zero cross-talk`() {
        FeatureServer(Payloads.V1).use { server ->
            val provider = managed(config(server))
            val d = domain()
            api.setProviderAndWait(d, provider.featureProvider)
            val feature = provider.featureProvider
            try {
                val users = 64 * 32
                val baseline =
                    (0 until users).associate { n ->
                        "user-$n" to feature.getBooleanEvaluation("rollout", false, ctx("user-$n", "free")).value
                    }
                assertTrue(baseline.values.any { it } && baseline.values.any { !it }, "rollout must split")

                val threads = 32
                val perThread = 2000
                val pool = Executors.newFixedThreadPool(threads)
                val start = CountDownLatch(1)
                val done = CountDownLatch(threads)
                val failures = ConcurrentLinkedQueue<String>()
                repeat(threads) { t ->
                    pool.execute {
                        start.await()
                        for (i in 0 until perThread) {
                            val plan = Payloads.PLANS[(t + i) % 3]
                            val id = "user-${(t * 64 + i) % users}"
                            val c = ctx(id, plan)
                            val name = feature.getStringEvaluation("plan-name", "x", c).value
                            val limit = feature.getIntegerEvaluation("plan-limit", -1, c).value
                            val ratio = feature.getDoubleEvaluation("plan-ratio", -1.0, c).value
                            val enabled = feature.getBooleanEvaluation("plan-enabled", false, c).value
                            val rollout = feature.getBooleanEvaluation("rollout", false, c).value
                            if (name != Payloads.EXPECTED_NAME[plan]) failures += "name $plan/$id -> $name"
                            if (limit != Payloads.EXPECTED_LIMIT[plan]) failures += "limit $plan/$id -> $limit"
                            if (ratio != Payloads.EXPECTED_RATIO[plan]) failures += "ratio $plan/$id -> $ratio"
                            if (enabled != Payloads.EXPECTED_ENABLED[plan]) failures += "enabled $plan/$id -> $enabled"
                            if (rollout != baseline[id]) failures += "rollout $id -> $rollout"
                        }
                        done.countDown()
                    }
                }
                start.countDown()
                assertTrue(done.await(120, TimeUnit.SECONDS), "workers did not finish")
                pool.shutdown()
                assertEquals(emptyList<String>(), failures.take(10), "cross-talk detected")
            } finally {
                provider.close()
            }
        }
    }

    @Test
    fun `two providers in distinct domains do not interfere and closing one leaves the other working`() {
        FeatureServer(Payloads.V1).use { s1 ->
            FeatureServer(Payloads.V2).use { s2 ->
                val p1 = managed(config(s1))
                val p2 = managed(config(s2))
                val d1 = domain()
                val d2 = domain()
                val defaultBefore = api.provider
                api.setProviderAndWait(d1, p1.featureProvider)
                api.setProviderAndWait(d2, p2.featureProvider)
                try {
                    assertEquals("FREE", api.getClient(d1).getStringValue("plan-name", "x", ctx("u", "free")))
                    assertEquals("FREE-V2", api.getClient(d2).getStringValue("plan-name", "x", ctx("u", "free")))
                    assertSame(defaultBefore, api.provider, "default provider must be untouched")

                    val bad = ConcurrentLinkedQueue<String>()
                    val pool = Executors.newFixedThreadPool(16)
                    val done = CountDownLatch(16)
                    repeat(16) { t ->
                        pool.execute {
                            val c1 = api.getClient(d1)
                            val c2 = api.getClient(d2)
                            repeat(1000) { i ->
                                val plan = Payloads.PLANS[(t + i) % 3]
                                val a = c1.getStringValue("plan-name", "x", ctx("u$t-$i", plan))
                                val b = c2.getStringValue("plan-name", "x", ctx("u$t-$i", plan))
                                val expA = Payloads.EXPECTED_NAME.getValue(plan)
                                val expB = if (plan == "free") "FREE-V2" else expA
                                if (a != expA) bad += "d1 $plan $a"
                                if (b != expB) bad += "d2 $plan $b"
                            }
                            done.countDown()
                        }
                    }
                    assertTrue(done.await(60, TimeUnit.SECONDS))
                    pool.shutdown()
                    assertEquals(emptyList<String>(), bad.take(5))

                    p1.close()
                    val closed = api.getClient(d1).getStringDetails("plan-name", "caller-default", ctx("u", "pro"))
                    assertEquals("caller-default", closed.value)
                    assertEquals("PRO", api.getClient(d2).getStringValue("plan-name", "x", ctx("u", "pro")))
                } finally {
                    p1.close()
                    p2.close()
                }
            }
        }
    }

    @Test
    @Suppress("NestedBlockDepth")
    fun `refresh picks up a changed payload through background polling`() {
        FeatureServer(Payloads.V1).use { server ->
            val provider = managed(config(server, refreshInterval = Duration.ofSeconds(1)))
            val d = domain()
            api.setProviderAndWait(d, provider.featureProvider)
            try {
                val c = api.getClient(d)
                assertEquals("FREE", c.getStringValue("plan-name", "x", ctx("u", "free")))
                server.publish(Payloads.V2)
                val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30)
                var seen: String? = null
                while (System.nanoTime() < deadline && seen != "FREE-V2") {
                    seen = c.getStringValue("plan-name", "x", ctx("u", "free"))
                    if (seen != "FREE-V2") Thread.sleep(100)
                }
                assertEquals("FREE-V2", seen)
            } finally {
                provider.close()
            }
        }
    }

    @Test
    fun `close is idempotent, stops the polling thread and later evaluations return the caller default`() {
        val before = growthbookThreads()
        FeatureServer(Payloads.V1).use { server ->
            val provider = managed(config(server, refreshInterval = Duration.ofSeconds(1)))
            val d = domain()
            api.setProviderAndWait(d, provider.featureProvider)
            val started = growthbookThreads() - before
            val names = started.map { it.name }
            assertTrue(names.any { it.contains("poll", ignoreCase = true) }, "expected a polling thread, saw $names")

            provider.close()
            provider.close()
            provider.featureProvider.shutdown()

            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
            while (started.any { it.isAlive } && System.nanoTime() < deadline) Thread.sleep(100)
            assertEquals(emptyList<String>(), started.filter { it.isAlive }.map { it.name }, "growthbook threads leaked")

            val details = api.getClient(d).getBooleanDetails("plan-enabled", false, ctx("u", "pro"))
            assertEquals(false, details.value)
            assertEquals(ErrorCode.PROVIDER_NOT_READY, details.errorCode)
        }
    }

    @Test
    fun `unreachable endpoint fails initialization within the request timeout and stops the client`() {
        val dead = FeatureServer(Payloads.V1).also { it.close() }
        val before = growthbookThreads()
        val provider = managed(config(dead, requestTimeout = Duration.ofSeconds(2)))
        val d = domain()
        val t0 = System.nanoTime()
        assertFailsWith<OpenFeatureError> { api.setProviderAndWait(d, provider.featureProvider) }
        assertTrue(System.nanoTime() - t0 < TimeUnit.SECONDS.toNanos(8), "initialization was not bounded")
        val details = api.getClient(d).getStringDetails("plan-name", "caller-default", ctx("u", "pro"))
        assertEquals("caller-default", details.value)
        provider.close()
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
        while ((growthbookThreads() - before).any { it.isAlive } && System.nanoTime() < deadline) Thread.sleep(100)
        assertEquals(emptyList<String>(), (growthbookThreads() - before).map { it.name }, "growthbook threads leaked")
    }

    @Test
    fun `a slow endpoint is cut off by the request timeout`() {
        FeatureServer(Payloads.V1).use { server ->
            server.delayMs = 3000
            val provider = managed(config(server, requestTimeout = Duration.ofMillis(300)))
            val d = domain()
            val t0 = System.nanoTime()
            assertFailsWith<OpenFeatureError> { api.setProviderAndWait(d, provider.featureProvider) }
            assertTrue(System.nanoTime() - t0 < TimeUnit.SECONDS.toNanos(2), "initialization was not bounded by the timeout")
            provider.close()
        }
    }

    @Test
    fun `evaluating before initialization returns the caller default`() {
        FeatureServer(Payloads.V1).use { server ->
            val provider = managed(config(server))
            try {
                val e = provider.featureProvider.getStringEvaluation("plan-name", "dflt", ctx("u", "pro"))
                assertEquals("dflt", e.value)
                assertEquals(ErrorCode.PROVIDER_NOT_READY, e.errorCode)
            } finally {
                provider.close()
            }
        }
    }
}
