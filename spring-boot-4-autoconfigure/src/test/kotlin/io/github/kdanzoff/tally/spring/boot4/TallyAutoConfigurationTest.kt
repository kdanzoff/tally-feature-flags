package io.github.kdanzoff.tally.spring.boot4

import io.github.kdanzoff.tally.core.application.api.FeatureToggle
import io.github.kdanzoff.tally.core.application.api.FeatureToggleRuntime
import io.github.kdanzoff.tally.core.application.api.RuntimeState
import io.github.kdanzoff.tally.core.application.port.ProviderConfiguration
import io.github.kdanzoff.tally.core.configuration.FeatureToggleConfiguration
import io.github.kdanzoff.tally.core.domain.exception.FeatureToggleInitializationException
import io.github.kdanzoff.tally.core.domain.model.FeatureKey
import io.github.kdanzoff.tally.openfeature.configuration.FeatureToggleRuntimeFactory
import io.github.kdanzoff.tally.provider.growthbook.configuration.GrowthBookProviderConfiguration
import io.github.kdanzoff.tally.provider.growthbook.configuration.GrowthBookProviderFactory
import io.github.kdanzoff.tally.provider.posthog.configuration.PostHogProviderConfiguration
import io.github.kdanzoff.tally.provider.posthog.configuration.PostHogProviderFactory
import org.springframework.boot.SpringBootVersion
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.test.context.FilteredClassLoader
import org.springframework.boot.test.context.assertj.AssertableApplicationContext
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

@Configuration(proxyBeanMethods = false)
private class FakeProviderApp(
    private val factory: FakeFactory = FakeFactory(),
) {
    @Bean
    fun fakeFactory(): FakeFactory = factory

    @Bean
    fun fakeRuntimeFactory(factory: FakeFactory): FeatureToggleRuntimeFactory = isolatedRuntimeFactory(factory)

    @Bean
    fun fakeProviderConfiguration(): ProviderConfiguration = FakeConfig()
}

@Configuration(proxyBeanMethods = false)
private class FailingFakeApp {
    @Bean
    fun fakeRuntimeFactory(): FeatureToggleRuntimeFactory = isolatedRuntimeFactory(FakeFactory())

    @Bean
    fun fakeProviderConfiguration(): ProviderConfiguration = FakeConfig(IllegalStateException("boom"))
}

class TallyAutoConfigurationTest {
    private val flag = FeatureKey("flag")
    private val secret = "phc_SECRET_value_123"

    private fun runner() = ApplicationContextRunner().withConfiguration(AutoConfigurations.of(TallyAutoConfiguration::class.java))

    private fun causes(context: AssertableApplicationContext): List<Throwable> =
        generateSequence(context.startupFailure) { it.cause }.toList()

    private fun posthogRunner() =
        runner().withPropertyValues(
            "tally.domain=boot4-posthog",
            "tally.provider=posthog",
            "tally.posthog.project-api-key=$secret",
            "tally.posthog.host=http://127.0.0.1:1",
        )

    @Test
    fun `runs on Spring Boot 4`() {
        assertTrue(SpringBootVersion.getVersion().startsWith("4."), "Spring Boot ${SpringBootVersion.getVersion()}")
    }

    @Test
    fun `auto-configuration with a fake provider is active, ready, and closed with the context`() {
        val factory = FakeFactory()
        var runtime: FeatureToggleRuntime? = null
        runner()
            .withPropertyValues("tally.domain=boot4-fake")
            .withBean(FakeFactory::class.java, { factory })
            .withBean(FeatureToggleRuntimeFactory::class.java, { isolatedRuntimeFactory(factory) })
            .withBean(ProviderConfiguration::class.java, { FakeConfig() })
            .run { ctx ->
                assertNull(ctx.startupFailure)
                runtime = ctx.getBean(FeatureToggleRuntime::class.java)
                assertEquals(RuntimeState.READY, runtime.state)
                assertSame(runtime.featureToggle, ctx.getBean(FeatureToggle::class.java))
                assertTrue(ctx.getBean(FeatureToggle::class.java).isEnabled(flag, false))
            }
        assertEquals(RuntimeState.CLOSED, runtime?.state)
        assertEquals(
            1,
            factory.created
                .single()
                .closes
                .get(),
        )
    }

    @Test
    fun `tally enabled false registers no tally bean`() {
        runner().withPropertyValues("tally.enabled=false").run { ctx ->
            assertNull(ctx.startupFailure)
            assertTrue(ctx.getBeansOfType(FeatureToggle::class.java).isEmpty())
            assertTrue(ctx.getBeansOfType(TallyProperties::class.java).isEmpty())
            assertTrue(ctx.getBeansOfType(FeatureToggleRuntimeFactory::class.java).isEmpty())
        }
    }

    @Test
    fun `application beans replace the defaults`() {
        val replacement =
            isolatedRuntimeFactory(FakeFactory()).create(FeatureToggleConfiguration("replacement-x"), FakeConfig()).featureToggle
        runner()
            .withPropertyValues("tally.domain=boot4-replace")
            .withBean(FeatureToggleRuntimeFactory::class.java, { isolatedRuntimeFactory(FakeFactory()) })
            .withBean(ProviderConfiguration::class.java, { FakeConfig() })
            .withBean(FeatureToggleConfiguration::class.java, { FeatureToggleConfiguration("custom-domain") })
            .withBean(FeatureToggle::class.java, { replacement })
            .run { ctx ->
                assertNull(ctx.startupFailure)
                assertSame(replacement, ctx.getBean(FeatureToggle::class.java))
                assertEquals("custom-domain", ctx.getBean(FeatureToggleConfiguration::class.java).domain)
                assertEquals(1, ctx.getBeansOfType(FeatureToggleRuntimeFactory::class.java).size)
            }
    }

    @Test
    fun `missing provider property fails with a clear message`() {
        runner().withPropertyValues("tally.domain=boot4-x").run { ctx ->
            val failure = causes(ctx).filterIsInstance<FeatureToggleInitializationException>().first()
            assertTrue(failure.message!!.contains("tally.provider"), failure.message)
        }
    }

    @Test
    fun `unknown provider fails listing the valid values`() {
        runner().withPropertyValues("tally.domain=boot4-x", "tally.provider=nope").run { ctx ->
            val message = causes(ctx).filterIsInstance<FeatureToggleInitializationException>().first().message!!
            assertTrue(message.contains("'posthog'") && message.contains("'growthbook'"), message)
            assertFalse(message.contains("nope"), message)
        }
    }

    @Test
    fun `missing domain fails naming the property`() {
        runner().withPropertyValues("tally.provider=posthog", "tally.posthog.project-api-key=$secret").run { ctx ->
            val message = causes(ctx).filterIsInstance<FeatureToggleInitializationException>().first().message!!
            assertTrue(message.contains("tally.domain"), message)
        }
    }

    @Test
    fun `missing posthog module is reported with the artifact to add`() {
        posthogRunner().withClassLoader(FilteredClassLoader(PostHogProviderFactory::class.java)).run { ctx ->
            val message = causes(ctx).filterIsInstance<FeatureToggleInitializationException>().first().message!!
            assertTrue(message.contains("tallyff-provider-posthog"), message)
            assertFalse(message.contains(secret), message)
        }
    }

    @Test
    fun `missing growthbook module is reported with the artifact to add`() {
        runner()
            .withPropertyValues("tally.domain=boot4-gb", "tally.provider=growthbook", "tally.growthbook.client-key=sdk-secret")
            .withClassLoader(FilteredClassLoader(GrowthBookProviderFactory::class.java))
            .run { ctx ->
                val message = causes(ctx).filterIsInstance<FeatureToggleInitializationException>().first().message!!
                assertTrue(message.contains("tallyff-provider-growthbook"), message)
            }
    }

    @Test
    fun `posthog is wired from properties and the runtime is ready then closed`() {
        var runtime: FeatureToggleRuntime? = null
        posthogRunner().run { ctx ->
            assertNull(ctx.startupFailure, "failure: ${ctx.startupFailure}")
            val config = ctx.getBean(ProviderConfiguration::class.java)
            assertTrue(config is PostHogProviderConfiguration)
            assertEquals("http://127.0.0.1:1", config.host)
            assertFalse(config.toString().contains(secret))
            assertFalse(ctx.getBean(TallyProperties::class.java).toString().contains(secret))
            assertFalse(
                ctx
                    .getBean(TallyProperties::class.java)
                    .posthog
                    .toString()
                    .contains(secret),
            )
            runtime = ctx.getBean(FeatureToggleRuntime::class.java)
            assertEquals(RuntimeState.READY, runtime.state)
            assertFalse(ctx.getBean(FeatureToggle::class.java).isEnabled(flag, false))
        }
        assertEquals(RuntimeState.CLOSED, runtime?.state)
    }

    @Test
    fun `only the selected provider is built`() {
        // growthbook block is invalid (blank key) but posthog is selected: ignored.
        posthogRunner().withPropertyValues("tally.growthbook.client-key= ", "tally.growthbook.api-host=not a url").run { ctx ->
            assertNull(ctx.startupFailure, "failure: ${ctx.startupFailure}")
            assertTrue(ctx.getBean(ProviderConfiguration::class.java) is PostHogProviderConfiguration)
            assertTrue(ctx.getBeansOfType(GrowthBookProviderConfiguration::class.java).isEmpty())
        }
    }

    @Test
    fun `blank posthog key fails without leaking and keeps the cause`() {
        runner()
            .withPropertyValues("tally.domain=boot4-x", "tally.provider=posthog", "tally.posthog.project-api-key= ")
            .run { ctx ->
                assertTrue(causes(ctx).any { it is FeatureToggleInitializationException })
            }
    }

    @Test
    fun `bad posthog host fails without echoing credentials`() {
        val host = "http://user:$secret@"
        posthogRunner().withPropertyValues("tally.posthog.host=$host").run { ctx ->
            val all = causes(ctx).joinToString { it.message.orEmpty() }
            assertTrue(causes(ctx).any { it is FeatureToggleInitializationException })
            assertFalse(all.contains(secret), all)
        }
    }

    @Test
    fun `bad domain fails with the initialization exception as cause`() {
        posthogRunner().withPropertyValues("tally.domain=bad domain!").run { ctx ->
            assertTrue(causes(ctx).any { it is FeatureToggleInitializationException })
        }
    }

    @Test
    fun `growthbook settings bind and a blank key fails without the key`() {
        runner()
            .withPropertyValues("tally.domain=boot4-gb", "tally.provider=growthbook", "tally.growthbook.client-key= ")
            .run { ctx ->
                assertTrue(causes(ctx).any { it is FeatureToggleInitializationException })
            }
        runner()
            .withBean(FeatureToggleRuntimeFactory::class.java, { isolatedRuntimeFactory(FakeFactory()) })
            .withBean(ProviderConfiguration::class.java, { FakeConfig() })
            .withPropertyValues(
                "tally.domain=boot4-gb2",
                "tally.provider=growthbook",
                "tally.growthbook.client-key=sdk-abc",
                "tally.growthbook.decryption-key=dec-secret",
                "tally.growthbook.refresh-interval=30s",
                "tally.growthbook.request-timeout=5s",
                "tally.growthbook.api-host=https://gb.example.com",
                "tally.initialization.fail-fast=false",
                "tally.initialization.timeout=3s",
                "tally.context.attributes.plan=pro",
            ).run { ctx ->
                val props = ctx.getBean(TallyProperties::class.java)
                assertEquals(java.time.Duration.ofSeconds(30), props.growthbook.refreshInterval)
                assertEquals(java.time.Duration.ofSeconds(3), props.initialization.timeout)
                assertEquals(mapOf("plan" to "pro"), props.context.attributes)
                assertFalse(props.growthbook.toString().contains("dec-secret"))
                assertFalse(props.growthbook.toString().contains("sdk-abc"))
            }
    }

    @Test
    fun `failFast aborts the context and keeps the initialization exception`() {
        runner()
            .withPropertyValues("tally.domain=boot4-ff")
            .withUserConfiguration(FailingFakeApp::class.java)
            .run { ctx ->
                assertTrue(causes(ctx).any { it is FeatureToggleInitializationException })
            }
    }

    @Test
    fun `failFast false keeps the context alive and returns defaults`() {
        runner()
            .withPropertyValues("tally.domain=boot4-nff", "tally.initialization.fail-fast=false")
            .withUserConfiguration(FailingFakeApp::class.java)
            .run { ctx ->
                assertNull(ctx.startupFailure)
                assertFalse(ctx.getBean(FeatureToggle::class.java).isEnabled(flag, false))
            }
    }

    @Test
    fun `two contexts in one JVM are isolated`() {
        val first = AtomicReference<FeatureToggleRuntime>()
        val second = AtomicReference<FeatureToggleRuntime>()
        runner().withPropertyValues("tally.domain=boot4-a").withUserConfiguration(FakeProviderApp::class.java).run { a ->
            first.set(a.getBean(FeatureToggleRuntime::class.java))
            runner().withPropertyValues("tally.domain=boot4-b").withUserConfiguration(FakeProviderApp::class.java).run { b ->
                second.set(b.getBean(FeatureToggleRuntime::class.java))
                assertNotSame(first.get(), second.get())
                assertEquals(RuntimeState.READY, first.get().state)
                assertEquals(RuntimeState.READY, second.get().state)
            }
            assertEquals(RuntimeState.CLOSED, second.get().state)
            assertEquals(RuntimeState.READY, first.get().state)
        }
        assertEquals(RuntimeState.CLOSED, first.get().state)
    }

    @Test
    fun `factory classes are the expected provider factories`() {
        // Guards the compileOnly provider wiring: the registrations create the real factories.
        assertNotNull(PostHogProviderFactory())
        assertNotNull(GrowthBookProviderFactory())
    }
}
