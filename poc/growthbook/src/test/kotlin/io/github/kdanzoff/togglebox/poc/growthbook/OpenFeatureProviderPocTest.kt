package io.github.kdanzoff.togglebox.poc.growthbook

import dev.openfeature.sdk.ErrorCode
import dev.openfeature.sdk.ImmutableContext
import dev.openfeature.sdk.MutableContext
import dev.openfeature.sdk.OpenFeatureAPI
import dev.openfeature.sdk.Value
import growthbook.sdk.java.multiusermode.GrowthBookClient
import growthbook.sdk.java.multiusermode.configurations.Options
import growthbook.sdk.java.repository.FeatureRefreshStrategy
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** E2 #21: values, lifecycle and OpenFeature Java integration of the POC provider. */
class OpenFeatureProviderPocTest {
    private fun options(
        server: FeatureServer,
        swr: Int? = null,
    ) = Options
        .builder()
        .apiHost(server.apiHost)
        .clientKey(server.key)
        .refreshStrategy(FeatureRefreshStrategy.STALE_WHILE_REVALIDATE)
        .swrTtlSeconds(swr)
        .isCacheDisabled(true)
        .build()

    private fun domain() = "poc-" + UUID.randomUUID()

    private fun ctx(
        id: String,
        plan: String,
    ) = MutableContext(id).add("plan", plan)

    private fun gbThreads() = Thread.getAllStackTraces().keys.filter { it.isAlive && it.name.contains("growthbook", ignoreCase = true) }

    @Test
    fun `all value types resolve through OpenFeatureAPI with the invocation context`() {
        FeatureServer(Payloads.V1).use { server ->
            val provider = PocGrowthBookProvider(GrowthBookClient(options(server)))
            val d = domain()
            OpenFeatureAPI.getInstance().setProviderAndWait(d, provider)
            try {
                val c = OpenFeatureAPI.getInstance().getClient(d)
                assertEquals(true, c.getBooleanValue("plan-enabled", false, ctx("u1", "pro")))
                assertEquals(false, c.getBooleanValue("plan-enabled", true, ctx("u1", "free")))
                assertEquals("TEAM", c.getStringValue("plan-name", "dflt", ctx("u1", "team")))
                assertEquals(500, c.getIntegerValue("plan-limit", -1, ctx("u1", "team")))
                assertEquals(0.25, c.getDoubleValue("plan-ratio", -1.0, ctx("u1", "pro")))
                val obj = c.getObjectValue("plan-config", Value(), ctx("u1", "pro")).asStructure()
                assertEquals("pro", obj.getValue("tier").asString())
                assertEquals(5.0, obj.getValue("seats").asDouble())
                assertEquals(2, obj.getValue("tags").asList().size)

                // Defaults are authoritative on failure.
                val missing = c.getStringDetails("no-such-flag", "caller-default", ctx("u1", "pro"))
                assertEquals("caller-default", missing.value)
                assertEquals(ErrorCode.FLAG_NOT_FOUND, missing.errorCode)
                val mismatch = c.getIntegerDetails("plan-name", 42, ctx("u1", "pro"))
                assertEquals(42, mismatch.value)
                assertEquals(ErrorCode.TYPE_MISMATCH, mismatch.errorCode)
                val fractional = c.getIntegerDetails("plan-ratio", 42, ctx("u1", "pro"))
                assertEquals(42, fractional.value)
            } finally {
                provider.shutdown()
            }
        }
    }

    @Test
    fun `context precedence is global then client then invocation`() {
        FeatureServer(Payloads.V1).use { server ->
            val provider = PocGrowthBookProvider(GrowthBookClient(options(server)))
            val d = domain()
            val api = OpenFeatureAPI.getInstance()
            api.setProviderAndWait(d, provider)
            try {
                val c = api.getClient(d)
                // Evaluation context set at API level would be global for ALL domains, so only the client level is used.
                c.setEvaluationContext(ImmutableContext("client-user", mapOf("plan" to Value("pro"))))
                assertEquals("PRO", c.getStringValue("plan-name", "x"))
                assertEquals("TEAM", c.getStringValue("plan-name", "x", ctx("inv", "team")))
                assertEquals("PRO", c.getStringValue("plan-name", "x"))
            } finally {
                provider.shutdown()
            }
        }
    }

    @Test
    fun `two providers in distinct domains do not interfere and closing one leaves the other working`() {
        FeatureServer(Payloads.V1).use { s1 ->
            FeatureServer(Payloads.V2).use { s2 ->
                val p1 = PocGrowthBookProvider(GrowthBookClient(options(s1)), "gb-1")
                val p2 = PocGrowthBookProvider(GrowthBookClient(options(s2)), "gb-2")
                val d1 = domain()
                val d2 = domain()
                val api = OpenFeatureAPI.getInstance()
                val defaultBefore = api.provider
                api.setProviderAndWait(d1, p1)
                api.setProviderAndWait(d2, p2)
                try {
                    assertEquals("FREE", api.getClient(d1).getStringValue("plan-name", "x", ctx("u", "free")))
                    assertEquals("FREE-V2", api.getClient(d2).getStringValue("plan-name", "x", ctx("u", "free")))
                    assertEquals("gb-1", api.getProviderMetadata(d1).name)
                    assertEquals("gb-2", api.getProviderMetadata(d2).name)
                    assertTrue(defaultBefore === api.provider, "default provider must be untouched")

                    // Concurrent use of both domains from many threads.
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

                    // Close one runtime: the other keeps working, the closed one returns the caller default.
                    p1.shutdown()
                    val closed = api.getClient(d1).getStringDetails("plan-name", "caller-default", ctx("u", "pro"))
                    assertEquals("caller-default", closed.value)
                    assertEquals("PRO", api.getClient(d2).getStringValue("plan-name", "x", ctx("u", "pro")))
                    println("POC-RESULT two-domains: 32000 concurrent evaluations, cross-talk=0, close-one-keeps-other=OK")
                } finally {
                    p1.shutdown()
                    p2.shutdown()
                }
            }
        }
    }

    @Test
    @Suppress("NestedBlockDepth")
    fun `refresh picks up a changed payload through background polling`() {
        FeatureServer(Payloads.V1).use { server ->
            val client = GrowthBookClient(options(server, swr = 1))
            val provider = PocGrowthBookProvider(client)
            val d = domain()
            OpenFeatureAPI.getInstance().setProviderAndWait(d, provider)
            try {
                val c = OpenFeatureAPI.getInstance().getClient(d)
                assertEquals("FREE", c.getStringValue("plan-name", "x", ctx("u", "free")))
                server.publish(Payloads.V2)
                val t0 = System.nanoTime()
                var seen: String? = null
                while (System.nanoTime() - t0 < TimeUnit.SECONDS.toNanos(30)) {
                    seen = c.getStringValue("plan-name", "x", ctx("u", "free"))
                    if (seen == "FREE-V2") break
                    Thread.sleep(100)
                }
                val ms = (System.nanoTime() - t0) / 1_000_000
                println("POC-RESULT refresh: swrTtlSeconds=1, new payload visible after $ms ms, requests=${server.requests.get()}")
                assertEquals("FREE-V2", seen)
            } finally {
                provider.shutdown()
            }
        }
    }

    @Test
    fun `initialization failure is reported and caller defaults are returned`() {
        val dead = FeatureServer(Payloads.V1).also { it.close() } // port now closed
        val provider = PocGrowthBookProvider(GrowthBookClient(options(dead)))
        val d = domain()
        val t0 = System.nanoTime()
        // setProviderAndWait propagates the initialization error.
        assertFailsWith<dev.openfeature.sdk.exceptions.OpenFeatureError> {
            OpenFeatureAPI.getInstance().setProviderAndWait(d, provider)
        }
        println("POC-RESULT init-failure: reported after ${(System.nanoTime() - t0) / 1_000_000} ms (unreachable host)")
        val details = OpenFeatureAPI.getInstance().getClient(d).getStringDetails("plan-name", "caller-default", ctx("u", "pro"))
        assertEquals("caller-default", details.value)
        provider.shutdown()
    }

    @Test
    fun `initializeAsync allows a caller side timeout while blocking initialize does not`() {
        FeatureServer(Payloads.V1).use { server ->
            server.delayMs = 1500
            val client = GrowthBookClient(options(server))
            val future = client.initializeAsync()
            assertFailsWith<TimeoutException> { future.get(200, TimeUnit.MILLISECONDS) }
            assertTrue(future.get(10, TimeUnit.SECONDS), "initialization completes once the slow fetch returns")
            client.shutdown()
        }
    }

    @Test
    fun `shutdown is idempotent and releases growthbook threads`() {
        val before = gbThreads().size
        FeatureServer(Payloads.V1).use { server ->
            val client = GrowthBookClient(options(server, swr = 1))
            val provider = PocGrowthBookProvider(client)
            val d = domain()
            OpenFeatureAPI.getInstance().setProviderAndWait(d, provider)
            val during = gbThreads().map { it.name }
            provider.shutdown()
            provider.shutdown()
            client.shutdown() // direct double shutdown of the SDK client is also safe
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
            while (gbThreads().size > before && System.nanoTime() < deadline) Thread.sleep(100)
            println("POC-RESULT threads: before=$before during=$during after=${gbThreads().map { it.name }}")
            assertTrue(gbThreads().size <= before, "growthbook threads leaked: ${gbThreads().map { it.name }}")
            assertFalse(OpenFeatureAPI.getInstance().getClient(d).getBooleanValue("plan-enabled", false, ctx("u", "pro")))
        }
    }
}
