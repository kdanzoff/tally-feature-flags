package io.github.kdanzoff.togglebox.poc.growthbook

import com.google.gson.JsonObject
import growthbook.sdk.java.multiusermode.GrowthBookClient
import growthbook.sdk.java.multiusermode.configurations.Options
import growthbook.sdk.java.multiusermode.configurations.UserContext
import growthbook.sdk.java.repository.FeatureRefreshStrategy
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** E2 #20 (GATE): per-invocation isolation on ONE shared GrowthBookClient (stateless multi-user API). */
class GrowthBookClientIsolationTest {
    private fun options(server: FeatureServer) =
        Options
            .builder()
            .apiHost(server.apiHost)
            .clientKey(server.key)
            .refreshStrategy(FeatureRefreshStrategy.STALE_WHILE_REVALIDATE)
            .isCacheDisabled(true)
            .build()

    private fun user(
        id: String,
        plan: String,
    ): UserContext {
        val attrs = JsonObject()
        attrs.addProperty("id", id)
        attrs.addProperty("plan", plan)
        return UserContext.builder().attributes(attrs).build()
    }

    @Test
    fun `shared client evaluates 32 threads x 2000 distinct users with zero cross-talk`() {
        FeatureServer(Payloads.V1).use { server ->
            val client = GrowthBookClient(options(server))
            assertTrue(client.initialize(), "client must initialize from the local payload")
            try {
                // Single-threaded baseline for the id-hashed rollout, computed on the same client.
                val baseline =
                    (0 until 64 * 32).associate { n ->
                        "user-$n" to client.evalFeature("rollout", Boolean::class.javaObjectType, user("user-$n", "free")).value
                    }
                assertTrue(baseline.values.any { it == true } && baseline.values.any { it == false }, "rollout must split")

                val threads = 32
                val perThread = 2000
                val pool = Executors.newFixedThreadPool(threads)
                val start = CountDownLatch(1)
                val failures = ConcurrentLinkedQueue<String>()
                val done = CountDownLatch(threads)
                repeat(threads) { t ->
                    pool.execute {
                        start.await()
                        for (i in 0 until perThread) {
                            val plan = Payloads.PLANS[(t + i) % 3]
                            val id = "user-${(t * 64 + i) % (64 * 32)}"
                            val ctx = user(id, plan)
                            val name = client.evalFeature("plan-name", String::class.java, ctx).value
                            val limit = (client.evalFeature("plan-limit", Int::class.javaObjectType, ctx).value as Number).toInt()
                            val ratio = (client.evalFeature("plan-ratio", Double::class.javaObjectType, ctx).value as Number).toDouble()
                            val enabled = client.evalFeature("plan-enabled", Boolean::class.javaObjectType, ctx).value
                            val rollout = client.evalFeature("rollout", Boolean::class.javaObjectType, ctx).value
                            if (name != Payloads.EXPECTED_NAME[plan]) failures += "name $plan/$id -> $name"
                            if (limit != Payloads.EXPECTED_LIMIT[plan]) failures += "limit $plan/$id -> $limit"
                            if (ratio != Payloads.EXPECTED_RATIO[plan]) failures += "ratio $plan/$id -> $ratio"
                            if (enabled != Payloads.EXPECTED_ENABLED[plan]) failures += "enabled $plan/$id -> $enabled"
                            if (rollout != baseline[id]) failures += "rollout $id -> $rollout expected ${baseline[id]}"
                        }
                        done.countDown()
                    }
                }
                val t0 = System.nanoTime()
                start.countDown()
                assertTrue(done.await(120, TimeUnit.SECONDS), "workers did not finish")
                val ms = (System.nanoTime() - t0) / 1_000_000
                pool.shutdown()
                println("POC-RESULT safe-client: ${threads * perThread * 5} evaluations in $ms ms, cross-talk=${failures.size}")
                assertEquals(emptyList<String>(), failures.take(10), "cross-talk detected")
            } finally {
                client.shutdown()
            }
        }
    }

    @Test
    fun `global attributes do not leak into or get overwritten by per-call user attributes`() {
        FeatureServer(Payloads.V1).use { server ->
            val client = GrowthBookClient(options(server))
            assertTrue(client.initialize())
            try {
                client.setGlobalAttributes("""{"plan":"team","region":"eu"}""")
                // Global attribute applies when the user context has no plan...
                assertEquals("TEAM", client.evalFeature("plan-name", String::class.java, UserContext.builder().build()).value)
                // ...and the invocation context wins on conflict (spec 7.2: invocation > global).
                assertEquals("PRO", client.evalFeature("plan-name", String::class.java, user("u", "pro")).value)
                // The previous call must not have changed the global attributes.
                assertEquals("TEAM", client.evalFeature("plan-name", String::class.java, UserContext.builder().build()).value)
            } finally {
                client.shutdown()
            }
        }
    }
}
