package io.github.kdanzoff.tally.openfeature

import dev.openfeature.sdk.OpenFeatureAPI
import io.github.kdanzoff.tally.core.FeatureKey
import io.github.kdanzoff.tally.core.FeatureToggleConfiguration
import io.github.kdanzoff.tally.core.FeatureToggleInitializationException
import io.github.kdanzoff.tally.core.RuntimeState
import io.github.kdanzoff.tally.core.spi.FeatureProviderConfiguration
import io.github.kdanzoff.tally.core.spi.FeatureProviderFactory
import io.github.kdanzoff.tally.core.spi.ManagedFeatureProvider
import io.github.kdanzoff.tally.openfeature.OpenFeatureRuntime
import io.github.kdanzoff.tally.openfeature.OpenFeatureToggleRuntimeFactory
import io.github.kdanzoff.tally.openfeature.ScriptedProvider
import io.github.kdanzoff.tally.openfeature.TestManaged
import io.github.kdanzoff.tally.openfeature.awaitOk
import io.mockk.every
import io.mockk.mockk
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class OpenFeatureToggleRuntimeFactoryTest {
    private val api = OpenFeatureAPI.createIsolated()
    private val flag = FeatureKey("flag")
    private val config = FeatureToggleConfiguration("factory")

    private data class AlphaConfig(
        val value: String,
    ) : FeatureProviderConfiguration {
        override fun toString(): String = "AlphaConfig(value=<redacted>)"
    }

    private data class BetaConfig(
        val value: String = "beta",
    ) : FeatureProviderConfiguration

    private class AlphaFactory(
        private val createFailure: RuntimeException? = null,
    ) : FeatureProviderFactory<AlphaConfig> {
        val created = CopyOnWriteArrayList<TestManaged>()

        override fun create(configuration: AlphaConfig): ManagedFeatureProvider {
            createFailure?.let { throw it }
            return TestManaged(ScriptedProvider("alpha") { _, _ -> configuration.value }).also(created::add)
        }
    }

    /** Produces a managed provider that is NOT an OpenFeatureManagedProvider. */
    private class ForeignFactory : FeatureProviderFactory<BetaConfig> {
        val created = CopyOnWriteArrayList<Foreign>()

        class Foreign : ManagedFeatureProvider {
            var closes = 0
            override val providerId: String = "foreign"

            override fun close() {
                closes++
            }
        }

        override fun create(configuration: BetaConfig): ManagedFeatureProvider = Foreign().also(created::add)
    }

    private fun builder() = OpenFeatureToggleRuntimeFactory.builder().openFeatureApi(api)

    @Test
    fun `creates an uninitialized runtime from a registered configuration class`() {
        val alpha = AlphaFactory()
        val runtime = builder().register(alpha).build().create(config, AlphaConfig("a"))
        assertTrue(runtime is OpenFeatureRuntime)
        assertEquals(RuntimeState.CREATED, runtime.state)
        assertEquals(1, alpha.created.size)
        runtime.initialize()
        assertEquals(RuntimeState.READY, runtime.state)
        assertEquals("a", runtime.featureToggle.getString(flag, "d"))
        runtime.close()
        assertEquals(
            1,
            alpha.created
                .single()
                .closes
                .get(),
            "managed provider closed exactly once",
        )
    }

    @Test
    fun `selects the factory by configuration class among several registrations`() {
        val alpha = AlphaFactory()
        val beta = ForeignFactory()
        val factory = builder().register(alpha).register(beta).build()
        factory.create(config, AlphaConfig("x")).close()
        assertEquals(1, alpha.created.size)
        assertEquals(0, beta.created.size)
    }

    @Test
    fun `reified and class based registration are equivalent`() {
        val viaClass = AlphaFactory()
        val runtime =
            builder()
                .register(AlphaConfig::class.java, viaClass)
                .build()
                .create(config, AlphaConfig("c"))
        runtime.initialize()
        assertEquals("c", runtime.featureToggle.getString(flag, "d"))
        runtime.close()
    }

    @Test
    fun `duplicate registration is rejected and the builder is immutable`() {
        val base = builder().register(AlphaFactory())
        assertFailsWith<FeatureToggleInitializationException> { base.register(AlphaFactory()) }
        // The failed attempt and a successful register on the same receiver must not leak into each other.
        val extended = base.register(ForeignFactory())
        assertFailsWith<FeatureToggleInitializationException> { base.build().create(config, BetaConfig()) }
        assertFailsWith<FeatureToggleInitializationException>("BetaConfig is registered in `extended` only") {
            extended.build().create(config, BetaConfig())
        }.let { assertTrue("OpenFeatureManagedProvider" in it.message.orEmpty()) }
        extended.build().create(config, AlphaConfig("ok")).close()
    }

    @Test
    fun `build without any registration is rejected`() {
        assertFailsWith<FeatureToggleInitializationException> { builder().build() }
    }

    @Test
    fun `unregistered configuration class names the class but not its content`() {
        val factory = builder().register(AlphaFactory()).build()
        val e = assertFailsWith<FeatureToggleInitializationException> { factory.create(config, BetaConfig("super-secret")) }
        val message = e.message.orEmpty()
        assertTrue(BetaConfig::class.java.name in message, message)
        assertFalse("super-secret" in message, message)
    }

    @Test
    fun `a managed provider that is not an OpenFeatureManagedProvider is rejected and closed`() {
        val foreign = ForeignFactory()
        val factory = builder().register(foreign).build()
        val e = assertFailsWith<FeatureToggleInitializationException> { factory.create(config, BetaConfig()) }
        assertTrue("OpenFeatureManagedProvider" in e.message.orEmpty(), e.message)
        assertEquals(1, foreign.created.single().closes)
    }

    @Test
    fun `provider factory failures are wrapped without losing the cause`() {
        val boom = IllegalStateException("boom")
        val factory = builder().register(AlphaFactory(createFailure = boom)).build()
        val e = assertFailsWith<FeatureToggleInitializationException> { factory.create(config, AlphaConfig("a")) }
        assertSame(boom, e.cause)

        val own = FeatureToggleInitializationException("invalid config")
        val passthrough = builder().register(AlphaFactory(createFailure = own)).build()
        assertSame(own, assertFailsWith<FeatureToggleInitializationException> { passthrough.create(config, AlphaConfig("a")) })
    }

    @Test
    fun `the managed provider is closed when runtime construction fails`() {
        val alpha = AlphaFactory()
        val brokenApi = mockk<OpenFeatureAPI> { every { getClient(any<String>()) } throws IllegalStateException("no client") }
        val factory =
            OpenFeatureToggleRuntimeFactory
                .builder()
                .openFeatureApi(brokenApi)
                .register(alpha)
                .build()
        val e = assertFailsWith<FeatureToggleInitializationException> { factory.create(config, AlphaConfig("a")) }
        assertEquals("no client", e.cause?.message)
        assertEquals(1, alpha.created.size)
        assertEquals(
            1,
            alpha.created
                .single()
                .closes
                .get(),
        )
    }

    @Test
    fun `each runtime owns exactly one provider and two runtimes are isolated`() {
        val alpha = AlphaFactory()
        val factory = builder().register(alpha).build()
        val a = factory.create(config, AlphaConfig("A")) as OpenFeatureRuntime
        val b = factory.create(config, AlphaConfig("B")) as OpenFeatureRuntime
        assertEquals(2, alpha.created.size)
        assertNotEquals(a.openFeatureDomain, b.openFeatureDomain)
        a.initialize()
        b.initialize()
        assertEquals("A", a.featureToggle.getString(flag, "d"))
        assertEquals("B", b.featureToggle.getString(flag, "d"))

        val (managedA, managedB) = alpha.created
        a.close()
        assertTrue(
            managedA.featureProvider
                .let { it as ScriptedProvider }
                .shutdownLatch
                .awaitOk(),
        )
        assertEquals(1, managedA.closes.get())
        assertEquals(0, managedB.closes.get())
        assertEquals("d", a.featureToggle.getString(flag, "d"))
        assertEquals("B", b.featureToggle.getString(flag, "d"))
        b.close()
    }

    @Test
    fun `creation never touches the default provider or any other domain`() {
        val global = OpenFeatureAPI.getInstance()
        val before = global.provider
        val runtime =
            OpenFeatureToggleRuntimeFactory
                .builder()
                .register(AlphaFactory())
                .build()
                .create(config, AlphaConfig("g"))
        runtime.initialize()
        runtime.close()
        assertSame(before, global.provider)
    }

    @Test
    fun `factories hold no static state so independent factories do not share registrations`() {
        val one = builder().register(AlphaFactory()).build()
        val two = builder().register(ForeignFactory()).build()
        assertFailsWith<FeatureToggleInitializationException> { one.create(config, BetaConfig()) }
        assertFailsWith<FeatureToggleInitializationException> { two.create(config, AlphaConfig("a")) }
    }
}
