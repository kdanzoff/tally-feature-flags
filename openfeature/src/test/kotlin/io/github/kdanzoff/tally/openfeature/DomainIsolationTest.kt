package io.github.kdanzoff.tally.openfeature

import dev.openfeature.sdk.ImmutableContext
import dev.openfeature.sdk.OpenFeatureAPI
import dev.openfeature.sdk.Value
import io.github.kdanzoff.tally.core.FeatureContext
import io.github.kdanzoff.tally.core.FeatureKey
import io.github.kdanzoff.tally.core.FeatureToggleConfiguration
import io.github.kdanzoff.tally.openfeature.OpenFeatureAdapter
import io.github.kdanzoff.tally.openfeature.OpenFeatureRuntime
import io.github.kdanzoff.tally.openfeature.RuntimeLifecycle
import io.github.kdanzoff.tally.openfeature.ScriptedProvider
import io.github.kdanzoff.tally.openfeature.TestManaged
import io.github.kdanzoff.tally.openfeature.awaitOk
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Runs against the real process-wide [OpenFeatureAPI] singleton on purpose. */
class DomainIsolationTest {
    private val api = OpenFeatureAPI.getInstance()
    private val flag = FeatureKey("flag")

    private fun rt(
        provider: ScriptedProvider,
        name: String = "iso",
    ) = OpenFeatureRuntime(FeatureToggleConfiguration(name), TestManaged(provider), api)

    @Test
    fun `default provider, global context and other domains stay untouched`() {
        val defaultBefore = api.provider
        val globalBefore = api.evaluationContext
        val other = ScriptedProvider("other") { _, _ -> "other-value" }
        api.setProviderAndWait("someone-else", other)
        try {
            val p = ScriptedProvider("mine") { _, _ -> "mine" }
            val rt = rt(p)
            rt.initialize()
            assertEquals("mine", rt.featureToggle.getString(flag, "d"))
            rt.close()
            assertTrue(p.shutdownLatch.awaitOk())
            assertSame(defaultBefore, api.provider)
            assertSame(globalBefore, api.evaluationContext)
            assertEquals(0, other.shutdowns.get(), "other domain's provider must not be shut down")
            assertSame(other, api.getProvider("someone-else"))
            assertEquals("other-value", api.getClient("someone-else").getStringValue("k", "d"))
        } finally {
            api.setProviderAndWait("someone-else", dev.openfeature.sdk.NoOpProvider())
        }
    }

    @Test
    fun `same configured name still yields unique openfeature domains`() {
        val a = rt(ScriptedProvider("a") { _, _ -> "A" })
        val b = rt(ScriptedProvider("b") { _, _ -> "B" })
        assertNotEquals(a.openFeatureDomain, b.openFeatureDomain)
        assertTrue(a.openFeatureDomain.startsWith("iso#"))
        a.initialize()
        b.initialize()
        assertEquals("A", a.featureToggle.getString(flag, "d"))
        assertEquals("B", b.featureToggle.getString(flag, "d"))
        a.close()
        b.close()
    }

    @Test
    fun `closing one runtime leaves the other working`() {
        val pa = ScriptedProvider("a") { _, _ -> "A" }
        val pb = ScriptedProvider("b") { _, _ -> "B" }
        val a = rt(pa)
        val b = rt(pb)
        a.initialize()
        b.initialize()
        a.close()
        assertEquals("d", a.featureToggle.getString(flag, "d"))
        assertEquals("B", b.featureToggle.getString(flag, "d"))
        assertTrue(pa.shutdownLatch.awaitOk())
        assertEquals(0, pb.shutdowns.get())
        b.close()
    }

    @Test
    fun `invocation context overrides client and global context`() {
        val global = api.evaluationContext
        var seen: dev.openfeature.sdk.EvaluationContext? = null
        val p =
            ScriptedProvider { _, c ->
                seen = c
                true
            }
        val rt = rt(p)
        rt.initialize()
        try {
            api.setEvaluationContext(ImmutableContext("global-user", mapOf("plan" to Value("global"), "g" to Value("g"))))
            val client = api.getClient(rt.openFeatureDomain)
            client.setEvaluationContext(ImmutableContext("client-user", mapOf("plan" to Value("client"), "c" to Value("c"))))

            // Invocation context given: it wins over both.
            val lifecycle = RuntimeLifecycle().also { it.beginInitialize() }.also { it.markReady() }
            val adapter = OpenFeatureAdapter(client, FeatureContext.EMPTY, lifecycle)
            adapter.isEnabled(flag, false, FeatureContext("inv-user", mapOf("plan" to "invocation")))
            assertEquals("inv-user", seen?.targetingKey)
            assertEquals("invocation", seen?.getValue("plan")?.asString())
            assertEquals("c", seen?.getValue("c")?.asString())
            assertEquals("g", seen?.getValue("g")?.asString())

            // No invocation attribute: client beats global.
            adapter.isEnabled(flag, false, FeatureContext.EMPTY)
            assertEquals("client", seen?.getValue("plan")?.asString())
            assertEquals("client-user", seen?.targetingKey)
        } finally {
            api.setEvaluationContext(global)
            rt.close()
        }
    }

    @Test
    fun `64 threads evaluating attribute dependent flags show no cross talk across two runtimes`() {
        val resolver: (String, dev.openfeature.sdk.EvaluationContext?) -> Any? =
            { k, c -> "$k|${c?.targetingKey}|${c?.getValue("n")?.asString()}" }
        val a = rt(ScriptedProvider("a") { k, c -> "A:" + resolver(k, c) })
        val b = rt(ScriptedProvider("b") { k, c -> "B:" + resolver(k, c) })
        a.initialize()
        b.initialize()
        val bad = ConcurrentLinkedQueue<String>()
        val pool = Executors.newFixedThreadPool(64)
        val done = CountDownLatch(64)
        repeat(64) { t ->
            pool.execute {
                try {
                    repeat(500) { i ->
                        val ctx = FeatureContext("user-$t-$i", mapOf("n" to "attr-$t-$i"))
                        val key = FeatureKey("f$i")
                        val expected = "$key|user-$t-$i|attr-$t-$i"
                        val ra = a.featureToggle.getString(key, "d", ctx)
                        val rb = b.featureToggle.getString(key, "d", ctx)
                        if (ra != "A:$expected") bad += "A $t/$i got $ra"
                        if (rb != "B:$expected") bad += "B $t/$i got $rb"
                    }
                } finally {
                    done.countDown()
                }
            }
        }
        assertTrue(done.await(120, TimeUnit.SECONDS))
        pool.shutdown()
        assertEquals(emptyList<String>(), bad.take(5))
        a.close()
        b.close()
    }
}
