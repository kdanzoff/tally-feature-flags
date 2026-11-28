package io.github.kdanzoff.tally.spring

import io.github.kdanzoff.tally.core.FeatureKey
import io.github.kdanzoff.tally.core.FeatureToggle
import io.github.kdanzoff.tally.core.FeatureToggleConfiguration
import io.github.kdanzoff.tally.core.FeatureToggleInitializationException
import io.github.kdanzoff.tally.core.FeatureToggleRuntime
import io.github.kdanzoff.tally.core.InitializationSettings
import io.github.kdanzoff.tally.core.RuntimeState
import io.github.kdanzoff.tally.core.spi.FeatureProviderConfiguration
import io.github.kdanzoff.tally.openfeature.OpenFeatureToggleRuntimeFactory
import org.springframework.beans.factory.getBean
import org.springframework.context.annotation.AnnotationConfigApplicationContext
import java.util.function.Supplier
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

@EnableTally
private class EnabledApp

class TallyConfigurationTest {
    private val flag = FeatureKey("flag")

    /** An unrefreshed context with the three application-supplied beans registered. */
    private fun context(
        factory: FakeFactory = FakeFactory(),
        name: String = "spring-test",
        failFast: Boolean = true,
        provider: FakeConfig = FakeConfig(),
        tally: Class<*> = EnabledApp::class.java,
    ) = AnnotationConfigApplicationContext().apply {
        register(tally)
        registerBean("runtimeFactory", OpenFeatureToggleRuntimeFactory::class.java, Supplier { runtimeFactory(factory) })
        registerBean(
            "featureToggleConfiguration",
            FeatureToggleConfiguration::class.java,
            Supplier {
                FeatureToggleConfiguration(name, initialization = InitializationSettings(failFast = failFast))
            },
        )
        registerBean("providerConfiguration", FeatureProviderConfiguration::class.java, Supplier { provider })
    }

    @Test
    fun `runtime is initialized with the context and closed with it`() {
        val factory = FakeFactory()
        val ctx = context(factory).also { it.refresh() }
        val runtime = ctx.getBean<FeatureToggleRuntime>()
        assertEquals(RuntimeState.READY, runtime.state)
        assertTrue(ctx.getBean<FeatureToggle>().isEnabled(flag, false))
        assertSame(runtime.featureToggle, ctx.getBean<FeatureToggle>())
        ctx.close()
        assertEquals(RuntimeState.CLOSED, runtime.state)
        assertEquals(
            1,
            factory.created
                .single()
                .closes
                .get(),
        )
    }

    @Test
    fun `TallyConfiguration can be registered directly without EnableTally`() {
        val ctx = context(tally = TallyConfiguration::class.java).also { it.refresh() }
        assertEquals(RuntimeState.READY, ctx.getBean<FeatureToggleRuntime>().state)
        ctx.close()
    }

    @Test
    fun `failFast aborts the refresh and keeps the initialization exception in the cause chain`() {
        val factory = FakeFactory()
        val ctx = context(factory, provider = FakeConfig(IllegalStateException("boom")))
        val failure = assertFailsWith<Exception> { ctx.refresh() }
        val causes = generateSequence<Throwable>(failure) { it.cause }.toList()
        assertTrue(causes.any { it is FeatureToggleInitializationException }, "cause chain: $causes")
        assertEquals(
            1,
            factory.created
                .single()
                .closes
                .get(),
        )
        ctx.close()
    }

    @Test
    fun `failFast false keeps the context alive and evaluations return the caller default`() {
        val ctx = context(failFast = false, provider = FakeConfig(IllegalStateException("boom"))).also { it.refresh() }
        assertTrue(ctx.isActive)
        assertEquals(false, ctx.getBean<FeatureToggle>().isEnabled(flag, false))
        ctx.close()
    }

    @Test
    fun `user supplied runtime and toggle beans replace the defaults`() {
        val plain = context(factory = FakeFactory()).also { it.refresh() }
        val replacement = plain.getBean<FeatureToggle>()
        val ctx =
            AnnotationConfigApplicationContext().apply {
                registerBean(
                    "tallyFeatureToggleRuntime",
                    FeatureToggleRuntime::class.java,
                    Supplier { plain.getBean<FeatureToggleRuntime>() },
                )
                registerBean("tallyFeatureToggle", FeatureToggle::class.java, Supplier { replacement })
                register(TallyConfiguration::class.java)
                registerBean("runtimeFactory", OpenFeatureToggleRuntimeFactory::class.java, Supplier { runtimeFactory(FakeFactory()) })
                registerBean("cfg", FeatureToggleConfiguration::class.java, Supplier { FeatureToggleConfiguration("other") })
                registerBean("prov", FeatureProviderConfiguration::class.java, Supplier { FakeConfig() })
                setAllowBeanDefinitionOverriding(true)
                refresh()
            }
        assertSame(plain.getBean<FeatureToggleRuntime>(), ctx.getBean<FeatureToggleRuntime>())
        assertSame(replacement, ctx.getBean<FeatureToggle>())
        ctx.close()
        plain.close()
    }

    @Test
    fun `two contexts in one JVM are isolated`() {
        val first = FakeFactory()
        val second = FakeFactory()
        val a = context(first, name = "ctx-a").also { it.refresh() }
        val b = context(second, name = "ctx-b").also { it.refresh() }
        val runtimeA = a.getBean<FeatureToggleRuntime>()
        val runtimeB = b.getBean<FeatureToggleRuntime>()
        assertNotSame(runtimeA, runtimeB)
        a.close()
        assertEquals(RuntimeState.CLOSED, runtimeA.state)
        assertEquals(RuntimeState.READY, runtimeB.state)
        assertTrue(b.getBean<FeatureToggle>().isEnabled(flag, false))
        assertEquals(
            0,
            second.created
                .single()
                .closes
                .get(),
        )
        b.close()
        assertEquals(RuntimeState.CLOSED, runtimeB.state)
    }
}
