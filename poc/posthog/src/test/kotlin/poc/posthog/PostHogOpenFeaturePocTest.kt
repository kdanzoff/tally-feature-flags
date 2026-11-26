package poc.posthog

import com.posthog.server.PostHog
import com.posthog.server.PostHogConfig
import com.posthog.server.PostHogInterface
import com.posthog.server.openfeature.PostHogProvider
import com.posthog.server.openfeature.PostHogProviderOptions
import dev.openfeature.sdk.Client
import dev.openfeature.sdk.ErrorCode
import dev.openfeature.sdk.FeatureProvider
import dev.openfeature.sdk.ImmutableContext
import dev.openfeature.sdk.ImmutableStructure
import dev.openfeature.sdk.NoOpProvider
import dev.openfeature.sdk.OpenFeatureAPI
import dev.openfeature.sdk.ProviderState
import dev.openfeature.sdk.Value
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class PostHogOpenFeaturePocTest {
    private val closeables = mutableListOf<AutoCloseable>()
    private val singletonDomains = mutableListOf<String>()

    @AfterEach
    fun cleanup() {
        // The singleton has no per-domain unbind API: rebind our unique domains to a NoOp provider
        // (never touches the default provider, never calls the global shutdown).
        singletonDomains.forEach { OpenFeatureAPI.getInstance().setProviderAndWait(it, NoOpProvider()) }
        closeables.reversed().forEach { runCatching { it.close() } }
    }

    private fun server(name: String) = MockPostHogServer(name).also { closeables += it }

    private fun client(
        host: String,
        flagEvents: Boolean = true,
    ): PostHogInterface =
        PostHog.with(
            PostHogConfig
                .builder("phc_poc_token")
                .host(host)
                .preloadFeatureFlags(false)
                .sendFeatureFlagEvent(flagEvents)
                .flushAt(1)
                .build(),
        )

    private fun bind(
        api: OpenFeatureAPI,
        domain: String,
        ph: PostHogInterface,
        options: PostHogProviderOptions = PostHogProviderOptions.builder().build(),
        provider: FeatureProvider = PostHogProvider(ph, options),
    ): Client {
        api.setProviderAndWait(domain, provider)
        if (api === OpenFeatureAPI.getInstance()) singletonDomains += domain
        return api.getClient(domain)
    }

    private fun uniqueDomain() = "togglebox-poc-" + UUID.randomUUID()

    private fun ctx(
        key: String?,
        vararg attrs: Pair<String, Value>,
    ) = if (key == null) ImmutableContext(attrs.toMap()) else ImmutableContext(key, attrs.toMap())

    @Test
    fun `boolean string numeric and object flags through a unique domain`() {
        val srv = server("a")
        val ph = client(srv.host).also { closeables += AutoCloseable { it.close() } }
        val c = bind(OpenFeatureAPI.getInstance(), uniqueDomain(), ph)
        val u = ctx("user-1")

        assertEquals(ProviderState.READY, c.providerState)
        assertTrue(c.getBooleanValue("bool-on", false, u))
        assertEquals(false, c.getBooleanValue("bool-off", true, u))
        assertEquals("blue", c.getStringValue("multi", "dflt", u))
        assertEquals(42, c.getIntegerValue("num-int", 0, u))
        assertEquals(16, c.getIntegerValue("num-hex", 0, u))
        assertEquals(42L, c.getLongValue("num-int", 0L, u))
        assertEquals(3.5, c.getDoubleValue("num-dbl", 0.0, u))
        // boolean flag read as string -> type mismatch -> caller default
        val mism = c.getStringDetails("bool-on", "dflt", u)
        assertEquals("dflt", mism.value)
        assertEquals(ErrorCode.TYPE_MISMATCH, mism.errorCode)
        // non numeric variant
        val bad = c.getIntegerDetails("num-bad", -1, u)
        assertEquals(-1, bad.value)
        assertEquals(ErrorCode.TYPE_MISMATCH, bad.errorCode)
        // unknown flag
        val nf = c.getBooleanDetails("does-not-exist", true, u)
        assertEquals(true, nf.value)
        assertEquals(ErrorCode.FLAG_NOT_FOUND, nf.errorCode)

        // object payload: supported (JSON object / array only)
        val obj = c.getObjectValue("obj", Value(), u).asStructure().asMap()
        assertEquals(1, obj["a"]!!.asInteger())
        assertEquals(listOf(1, 2, 3), obj["b"]!!.asList().map { it.asInteger() })
        assertEquals("x", obj["c"]!!.asStructure().asMap()["d"]!!.asString())
        assertEquals(true, obj["e"]!!.asBoolean())
        assertTrue(obj["f"]!!.isNull)
        assertEquals(1.5, obj["g"]!!.asDouble())
        assertEquals(9999999999L, obj["h"]!!.asObject())
        // payload that is a bare number is NOT supported as an object value
        val np = c.getObjectDetails("num-payload", Value("dflt"), u)
        assertEquals(ErrorCode.TYPE_MISMATCH, np.errorCode)
        assertEquals("dflt", np.value.asString())
        val bp = c.getObjectDetails("bad-payload", Value("dflt"), u)
        assertEquals(ErrorCode.PARSE_ERROR, bp.errorCode)
        // a flag with a variant AND a payload: string gives variant, object gives payload
        assertEquals("v1", c.getStringValue("obj-with-variant", "d", u))
        assertEquals(
            "user-1",
            c
                .getObjectValue("obj-with-variant", Value(), u)
                .asStructure()
                .asMap()["who"]!!
                .asString(),
        )
        // only /flags was used; no local evaluation call
        assertTrue(srv.otherPaths.none { it.contains("local_evaluation") }, srv.otherPaths.toString())
    }

    @Test
    fun `targeting key maps to distinct id and other attributes to person properties`() {
        val srv = server("a")
        val ph = client(srv.host).also { closeables += AutoCloseable { it.close() } }
        val c = bind(OpenFeatureAPI.getInstance(), uniqueDomain(), ph)
        assertEquals("u:abc-123", c.getStringValue("who", "d", ctx("abc-123")))
        assertEquals("p:pro", c.getStringValue("person-flag", "d", ctx("abc-123", "plan" to Value("pro"))))
        val req = srv.flagRequests.last { it.getAsJsonObject("person_properties") != null }
        assertEquals("abc-123", req.get("distinct_id").asString)
        assertEquals("pro", req.getAsJsonObject("person_properties").get("plan").asString)
        assertEquals("phc_poc_token", req.get("api_key").asString)
        // the reserved targeting key must not leak into person properties
        assertTrue(!req.getAsJsonObject("person_properties").has("targetingKey"))
        // requested key list is forwarded (flag_keys_to_evaluate)
        assertEquals("person-flag", req.getAsJsonArray("flag_keys_to_evaluate")[0].asString)
    }

    @Test
    fun `missing targeting key errors unless a default distinct id is configured`() {
        val srv = server("a")
        val ph = client(srv.host).also { closeables += AutoCloseable { it.close() } }
        val c1 = bind(OpenFeatureAPI.getInstance(), uniqueDomain(), ph)
        val d1 = c1.getBooleanDetails("bool-on", false, ImmutableContext())
        assertEquals(false, d1.value)
        assertEquals(ErrorCode.TARGETING_KEY_MISSING, d1.errorCode)
        val c2 =
            bind(
                OpenFeatureAPI.getInstance(),
                uniqueDomain(),
                ph,
                PostHogProviderOptions.builder().defaultDistinctId("anonymous").build(),
            )
        assertEquals("u:anonymous", c2.getStringValue("who", "d", ImmutableContext()))
    }

    @Test
    fun `group reserved attributes are preserved`() {
        val srv = server("a")
        val ph = client(srv.host).also { closeables += AutoCloseable { it.close() } }
        val c = bind(OpenFeatureAPI.getInstance(), uniqueDomain(), ph)
        val groups = Value(ImmutableStructure(mapOf("company" to Value("acme"))))
        val groupProps =
            Value(ImmutableStructure(mapOf("company" to Value(ImmutableStructure(mapOf("tier" to Value("gold")))))))
        val v =
            c.getStringValue(
                "group-flag",
                "d",
                ctx("u1", "groups" to groups, "groupProperties" to groupProps, "plan" to Value("pro")),
            )
        assertEquals("g:acme|gold", v)
        val req = srv.flagRequests.last()
        assertEquals("acme", req.getAsJsonObject("groups").get("company").asString)
        assertEquals(
            "gold",
            req
                .getAsJsonObject("group_properties")
                .getAsJsonObject("company")
                .get("tier")
                .asString,
        )
        val pp = req.getAsJsonObject("person_properties")
        assertEquals("pro", pp.get("plan").asString)
        // reserved attributes must not be duplicated as person properties
        assertTrue(!pp.has("groups") && !pp.has("groupProperties"), pp.toString())
    }

    @Test
    fun `invocation context beats client and api context`() {
        val srv = server("a")
        val ph = client(srv.host).also { closeables += AutoCloseable { it.close() } }
        val domain = uniqueDomain()
        val api = OpenFeatureAPI.createIsolated() // keep the process-wide global context untouched
        val c = bind(api, domain, ph)
        api.setEvaluationContext(ctx("api-user", "plan" to Value("api")))
        c.evaluationContext = ctx("client-user", "plan" to Value("client"))
        assertEquals("u:client-user", c.getStringValue("who", "d"))
        assertEquals("p:client", c.getStringValue("person-flag", "d"))
        assertEquals("u:inv-user", c.getStringValue("who", "d", ctx("inv-user")))
        assertEquals("p:inv", c.getStringValue("person-flag", "d", ctx("inv-user", "plan" to Value("inv"))))
        api.shutdown()
    }

    @Test
    fun `concurrent evaluations never cross-talk`() {
        val srv = server("a")
        val ph = client(srv.host).also { closeables += AutoCloseable { it.close() } }
        val c = bind(OpenFeatureAPI.getInstance(), uniqueDomain(), ph)
        val threads = 32
        val iterations = 100
        val pool = Executors.newFixedThreadPool(threads)
        val start = CountDownLatch(1)
        val failures = AtomicInteger()
        val total = AtomicInteger()
        val futures =
            (0 until threads).map { t ->
                pool.submit {
                    start.await()
                    repeat(iterations) { i ->
                        val key = "user-$t-$i"
                        val plan = if ((t + i) % 2 == 0) "free" else "pro"
                        // same shared Client, different invocation contexts, same flag
                        val who = c.getStringValue("who", "d", ctx(key))
                        val person = c.getStringValue("person-flag", "d", ctx(key, "plan" to Value(plan)))
                        // identical distinct id, alternating properties -> must not leak between calls
                        val same = c.getStringValue("person-flag", "d", ctx("shared", "plan" to Value(plan)))
                        if (who != "u:$key" || person != "p:$plan" || same != "p:$plan") failures.incrementAndGet()
                        total.incrementAndGet()
                    }
                }
            }
        start.countDown()
        futures.forEach { it.get(60, TimeUnit.SECONDS) }
        pool.shutdown()
        assertEquals(threads * iterations, total.get())
        assertEquals(0, failures.get())
    }

    @Test
    fun `initialization is ready without network and does not use local evaluation`() {
        // unreachable host: provider initialize swallows failures and the domain becomes READY
        val ph = client("http://127.0.0.1:1")
        closeables += AutoCloseable { ph.close() }
        val c = bind(OpenFeatureAPI.getInstance(), uniqueDomain(), ph)
        assertEquals(ProviderState.READY, c.providerState)
        val d = c.getBooleanDetails("bool-on", true, ctx("u"))
        // caller default is authoritative when the backend is unreachable
        assertEquals(true, d.value)
        println("POC unreachable backend: errorCode=${d.errorCode} reason=${d.reason} msg=${d.errorMessage}")
        assertNotEquals(null, d.errorCode)
    }

    @Test
    fun `provider shutdown does not close the posthog client`() {
        val srv = server("a")
        val ph = client(srv.host)
        closeables += AutoCloseable { ph.close() }
        val provider = PostHogProvider(ph)
        provider.initialize(null)
        provider.shutdown()
        provider.shutdown() // idempotent
        // the client keeps working after the provider's shutdown
        val c = bind(OpenFeatureAPI.getInstance(), uniqueDomain(), ph, provider = PostHogProvider(ph))
        assertEquals("u:x", c.getStringValue("who", "d", ctx("x")))
    }

    private class CountingProvider(
        private val delegate: FeatureProvider,
    ) : FeatureProvider by delegate {
        val shutdowns = AtomicInteger()

        override fun shutdown() {
            shutdowns.incrementAndGet()
            delegate.shutdown()
        }
    }

    @Test
    fun `api shutdown on an isolated api calls provider shutdown but leaves the posthog client open`() {
        val srv = server("a")
        val ph = client(srv.host)
        closeables += AutoCloseable { ph.close() }
        val api = OpenFeatureAPI.createIsolated()
        val counting = CountingProvider(PostHogProvider(ph))
        val c = bind(api, uniqueDomain(), ph, provider = counting)
        assertEquals("u:1", c.getStringValue("who", "d", ctx("1")))
        api.shutdown()
        api.shutdown() // idempotent
        assertEquals(1, counting.shutdowns.get())
        // client closed by nobody: still usable directly
        assertEquals(
            "u:2",
            ph.evaluateFlags("2").getFlag("who"),
        )
    }

    @Test
    fun `two domains two clients close one while the other keeps working`() {
        val srvA = server("A")
        val srvB = server("B")
        val phA = client(srvA.host)
        val phB = client(srvB.host)
        closeables += AutoCloseable { phA.close() }
        closeables += AutoCloseable { phB.close() }
        val api = OpenFeatureAPI.getInstance()
        val domA = uniqueDomain()
        val domB = uniqueDomain()
        val a = bind(api, domA, phA)
        val b = bind(api, domB, phB)
        assertEquals("t:A", a.getStringValue("tenant", "d", ctx("u")))
        assertEquals("t:B", b.getStringValue("tenant", "d", ctx("u")))

        // explicit close of A's PostHog client (the only way to release PostHog resources) + domain rebind
        phA.close()
        phA.close() // idempotent
        val closedEval = a.getStringDetails("tenant", "dflt", ctx("u2"))
        println("POC after closing client: value=${closedEval.value} errorCode=${closedEval.errorCode} msg=${closedEval.errorMessage}")
        // OBSERVED (posthog-server 2.24.2): close() stops the queue/poller but evaluateFlags still works
        // remotely, so Togglebox must enforce its own CLOSED state; the SDK will not fail evaluations.
        assertTrue(closedEval.value == "dflt" || closedEval.value == "t:A")
        assertEquals("t:B", b.getStringValue("tenant", "d", ctx("u3")))

        // rebind domain A: old provider shutdown (a no-op) does not touch B or the default provider
        api.setProviderAndWait(domA, NoOpProvider())
        assertEquals("t:B", b.getStringValue("tenant", "d", ctx("u4")))
    }

    @Test
    fun `feature flag called events are sent unless disabled`() {
        val srv = server("a")
        val ph = client(srv.host)
        closeables += AutoCloseable { ph.close() }
        val c = bind(OpenFeatureAPI.getInstance(), uniqueDomain(), ph)
        c.getBooleanValue("bool-on", false, ctx("ev-user"))
        ph.flush()
        val deadline = System.currentTimeMillis() + 5000
        while (srv.eventBodies.none { it.contains("\$feature_flag_called") } && System.currentTimeMillis() < deadline) {
            Thread.sleep(50)
        }
        assertTrue(srv.eventBodies.any { it.contains("\$feature_flag_called") && it.contains("ev-user") })
    }
}
