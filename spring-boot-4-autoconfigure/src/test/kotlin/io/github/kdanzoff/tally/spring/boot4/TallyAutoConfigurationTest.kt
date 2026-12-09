package io.github.kdanzoff.tally.spring.boot4

import dev.openfeature.sdk.EvaluationContext
import io.github.kdanzoff.tally.core.FeatureKey
import io.github.kdanzoff.tally.core.FeatureToggle
import io.github.kdanzoff.tally.core.FeatureToggleConfiguration
import io.github.kdanzoff.tally.core.FeatureToggleInitializationException
import io.github.kdanzoff.tally.core.FeatureToggleRuntime
import io.github.kdanzoff.tally.core.InvalidFeatureContextException
import io.github.kdanzoff.tally.core.RuntimeState
import io.github.kdanzoff.tally.core.spi.FeatureProviderConfiguration
import io.github.kdanzoff.tally.openfeature.OpenFeatureToggleRuntimeFactory
import io.github.kdanzoff.tally.provider.growthbook.GrowthBookFeatureProviderConfiguration
import io.github.kdanzoff.tally.provider.growthbook.GrowthBookFeatureProviderFactory
import io.github.kdanzoff.tally.provider.posthog.PostHogFeatureProviderConfiguration
import io.github.kdanzoff.tally.provider.posthog.PostHogFeatureProviderFactory
import org.springframework.boot.SpringBootVersion
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.env.YamlPropertySourceLoader
import org.springframework.boot.test.context.FilteredClassLoader
import org.springframework.boot.test.context.assertj.AssertableApplicationContext
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.env.MapPropertySource
import org.springframework.core.io.ByteArrayResource
import java.util.Date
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
    fun fakeRuntimeFactory(factory: FakeFactory): OpenFeatureToggleRuntimeFactory = isolatedRuntimeFactory(factory)

    @Bean
    fun fakeProviderConfiguration(): FeatureProviderConfiguration = FakeConfig()
}

@Configuration(proxyBeanMethods = false)
private class FailingFakeApp {
    @Bean
    fun fakeRuntimeFactory(): OpenFeatureToggleRuntimeFactory = isolatedRuntimeFactory(FakeFactory())

    @Bean
    fun fakeProviderConfiguration(): FeatureProviderConfiguration = FakeConfig(IllegalStateException("boom"))
}

class TallyAutoConfigurationTest {
    private val flag = FeatureKey("flag")
    private val secret = "phc_SECRET_value_123"

    private fun runner() = ApplicationContextRunner().withConfiguration(AutoConfigurations.of(TallyAutoConfiguration::class.java))

    private fun causes(context: AssertableApplicationContext): List<Throwable> =
        generateSequence(context.startupFailure) { it.cause }.toList()

    private fun posthogRunner() =
        runner().withPropertyValues(
            "tally.name=boot4-posthog",
            "tally.provider=posthog",
            "tally.posthog.project-api-key=$secret",
            "tally.posthog.self-hosted.url=http://127.0.0.1:1",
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
            .withPropertyValues("tally.name=boot4-fake")
            .withBean(FakeFactory::class.java, { factory })
            .withBean(OpenFeatureToggleRuntimeFactory::class.java, { isolatedRuntimeFactory(factory) })
            .withBean(FeatureProviderConfiguration::class.java, { FakeConfig() })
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
            assertTrue(ctx.getBeansOfType(OpenFeatureToggleRuntimeFactory::class.java).isEmpty())
        }
    }

    @Test
    fun `application beans replace the defaults`() {
        val replacement =
            isolatedRuntimeFactory(FakeFactory()).create(FeatureToggleConfiguration("replacement-x"), FakeConfig()).featureToggle
        runner()
            .withPropertyValues("tally.name=boot4-replace")
            .withBean(OpenFeatureToggleRuntimeFactory::class.java, { isolatedRuntimeFactory(FakeFactory()) })
            .withBean(FeatureProviderConfiguration::class.java, { FakeConfig() })
            .withBean(FeatureToggleConfiguration::class.java, { FeatureToggleConfiguration("custom-name") })
            .withBean(FeatureToggle::class.java, { replacement })
            .run { ctx ->
                assertNull(ctx.startupFailure)
                assertSame(replacement, ctx.getBean(FeatureToggle::class.java))
                assertEquals("custom-name", ctx.getBean(FeatureToggleConfiguration::class.java).name)
                assertEquals(1, ctx.getBeansOfType(OpenFeatureToggleRuntimeFactory::class.java).size)
            }
    }

    @Test
    fun `missing provider property fails with a clear message`() {
        runner().withPropertyValues("tally.name=boot4-x").run { ctx ->
            val failure = causes(ctx).filterIsInstance<FeatureToggleInitializationException>().first()
            assertTrue(failure.message!!.contains("tally.provider"), failure.message)
        }
    }

    @Test
    fun `unknown provider fails listing the valid values`() {
        runner().withPropertyValues("tally.name=boot4-x", "tally.provider=nope").run { ctx ->
            val message = causes(ctx).filterIsInstance<FeatureToggleInitializationException>().first().message!!
            assertTrue(message.contains("posthog") && message.contains("growthbook"), message)
            assertTrue(message.contains("Unknown tally.provider 'nope'"), message)
        }
    }

    @Test
    fun `missing name fails naming the property`() {
        runner().withPropertyValues("tally.provider=posthog", "tally.posthog.project-api-key=$secret").run { ctx ->
            val message = causes(ctx).filterIsInstance<FeatureToggleInitializationException>().first().message!!
            assertTrue(message.contains("tally.name"), message)
        }
    }

    @Test
    fun `missing posthog module is reported with the artifact to add`() {
        posthogRunner().withClassLoader(FilteredClassLoader(PostHogFeatureProviderFactory::class.java)).run { ctx ->
            val message = causes(ctx).filterIsInstance<FeatureToggleInitializationException>().first().message!!
            assertTrue(message.contains("tallyff-provider-posthog"), message)
            assertFalse(message.contains(secret), message)
        }
    }

    @Test
    fun `missing growthbook module is reported with the artifact to add`() {
        runner()
            .withPropertyValues("tally.name=boot4-gb", "tally.provider=growthbook", "tally.growthbook.client-key=sdk-secret")
            .withClassLoader(FilteredClassLoader(GrowthBookFeatureProviderFactory::class.java))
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
            val config = ctx.getBean(FeatureProviderConfiguration::class.java)
            assertTrue(config is PostHogFeatureProviderConfiguration)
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
            assertTrue(ctx.getBean(FeatureProviderConfiguration::class.java) is PostHogFeatureProviderConfiguration)
            assertTrue(ctx.getBeansOfType(GrowthBookFeatureProviderConfiguration::class.java).isEmpty())
        }
    }

    @Test
    fun `posthog region selects the cloud host and is exclusive with host`() {
        val base = arrayOf("tally.name=boot4-r", "tally.provider=posthog", "tally.posthog.project-api-key=$secret")
        runner().withPropertyValues(*base, "tally.posthog.cloud.region=EU").run { ctx ->
            assertEquals("https://eu.i.posthog.com", ctx.getBean(PostHogFeatureProviderConfiguration::class.java).host)
        }
        runner().withPropertyValues(*base, "tally.posthog.cloud.region=eu", "tally.posthog.self-hosted.url=http://localhost:1").run { ctx ->
            assertTrue(causes(ctx).any { "mutually exclusive" in it.message.orEmpty() })
        }
        runner().withPropertyValues(*base, "tally.posthog.cloud.region=mars").run { ctx ->
            assertTrue(causes(ctx).any { "us, eu" in it.message.orEmpty() })
        }
    }

    @Test
    fun `blank posthog key fails without leaking and keeps the cause`() {
        runner()
            .withPropertyValues("tally.name=boot4-x", "tally.provider=posthog", "tally.posthog.project-api-key= ")
            .run { ctx ->
                assertTrue(causes(ctx).any { it is FeatureToggleInitializationException })
            }
    }

    @Test
    fun `bad posthog host fails without echoing credentials`() {
        val host = "http://user:$secret@"
        posthogRunner().withPropertyValues("tally.posthog.self-hosted.url=$host").run { ctx ->
            val all = causes(ctx).joinToString { it.message.orEmpty() }
            assertTrue(causes(ctx).any { it is FeatureToggleInitializationException })
            assertFalse(all.contains(secret), all)
        }
    }

    @Test
    fun `bad name fails with the initialization exception as cause`() {
        posthogRunner().withPropertyValues("tally.name=bad name!").run { ctx ->
            assertTrue(causes(ctx).any { it is FeatureToggleInitializationException })
        }
    }

    @Test
    fun `growthbook settings bind and a blank key fails without the key`() {
        runner()
            .withPropertyValues("tally.name=boot4-gb", "tally.provider=growthbook", "tally.growthbook.client-key= ")
            .run { ctx ->
                assertTrue(causes(ctx).any { it is FeatureToggleInitializationException })
            }
        runner()
            .withBean(OpenFeatureToggleRuntimeFactory::class.java, { isolatedRuntimeFactory(FakeFactory()) })
            .withBean(FeatureProviderConfiguration::class.java, { FakeConfig() })
            .withPropertyValues(
                "tally.name=boot4-gb2",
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
                assertEquals(mapOf<String, Any>("plan" to "pro"), props.context.attributes)
                assertFalse(props.growthbook.toString().contains("dec-secret"))
                assertFalse(props.growthbook.toString().contains("sdk-abc"))
            }
    }

    @Test
    fun `failFast aborts the context and keeps the initialization exception`() {
        runner()
            .withPropertyValues("tally.name=boot4-ff")
            .withUserConfiguration(FailingFakeApp::class.java)
            .run { ctx ->
                assertTrue(causes(ctx).any { it is FeatureToggleInitializationException })
            }
    }

    @Test
    fun `evaluation timeout property is bound into the configuration`() {
        runner()
            .withPropertyValues("tally.name=boot4-eval", "tally.evaluation.timeout=250ms")
            .withUserConfiguration(FakeProviderApp::class.java)
            .run { ctx ->
                assertNull(ctx.startupFailure)
                assertEquals(
                    250,
                    ctx
                        .getBean(FeatureToggleConfiguration::class.java)
                        .evaluation.timeout!!
                        .toMillis(),
                )
            }
        runner()
            .withPropertyValues("tally.name=boot4-eval2")
            .withUserConfiguration(FakeProviderApp::class.java)
            .run { ctx -> assertNull(ctx.getBean(FeatureToggleConfiguration::class.java).evaluation.timeout) }
    }

    @Test
    fun `failFast false keeps the context alive and returns defaults`() {
        runner()
            .withPropertyValues("tally.name=boot4-nff", "tally.initialization.fail-fast=false")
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
        runner().withPropertyValues("tally.name=boot4-a").withUserConfiguration(FakeProviderApp::class.java).run { a ->
            first.set(a.getBean(FeatureToggleRuntime::class.java))
            runner().withPropertyValues("tally.name=boot4-b").withUserConfiguration(FakeProviderApp::class.java).run { b ->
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
        assertNotNull(PostHogFeatureProviderFactory())
        assertNotNull(GrowthBookFeatureProviderFactory())
    }

    private fun ApplicationContextRunner.withYaml(yaml: String): ApplicationContextRunner =
        withInitializer { ctx ->
            YamlPropertySourceLoader()
                .load("test-yaml", ByteArrayResource(yaml.trimIndent().toByteArray()))
                .forEach { ctx.environment.propertySources.addFirst(it) }
        }

    private fun assertEvaluationContext(seen: EvaluationContext) {
        assertEquals("gold", seen.getValue("tier").asString())
        assertEquals(true, seen.getValue("beta").asBoolean())
        assertEquals(42, seen.getValue("limit").asInteger())
        assertEquals(1.5, seen.getValue("ratio").asDouble())
        val geo = seen.getValue("geo").asStructure()
        assertEquals("DE", geo.getValue("country").asString())
        assertEquals(10115, geo.getValue("zip").asInteger())
        assertEquals(
            true,
            geo
                .getValue("flags")
                .asStructure()
                .getValue("vip")
                .asBoolean(),
        )
        assertEquals(
            listOf("admin", "dev"),
            seen.getValue("roles").asList().map { it.asString() },
        )
    }

    @Test
    fun `yaml context attributes with nested maps lists numbers and booleans reach the evaluation context`() {
        val factory = FakeFactory()
        runner()
            .withBean(OpenFeatureToggleRuntimeFactory::class.java, { isolatedRuntimeFactory(factory) })
            .withBean(FeatureProviderConfiguration::class.java, { FakeConfig() })
            .withYaml(
                """
                tally:
                  name: boot4-attrs
                  context:
                    attributes:
                      tier: gold
                      beta: true
                      limit: 42
                      ratio: 1.5
                      geo:
                        country: DE
                        zip: 10115
                        flags:
                          vip: true
                      roles:
                        - admin
                        - dev
                """,
            ).run { ctx ->
                assertTrue(ctx.startupFailure == null, "failure: ${ctx.startupFailure}")
                val attributes = ctx.getBean(FeatureToggleConfiguration::class.java).defaultContext.attributes
                assertEquals("gold", attributes["tier"])
                assertEquals(true, attributes["beta"])
                assertEquals(42, attributes["limit"])
                assertEquals(1.5, attributes["ratio"])
                assertEquals(mapOf("country" to "DE", "zip" to 10115, "flags" to mapOf("vip" to true)), attributes["geo"])
                assertEquals(listOf("admin", "dev"), attributes["roles"])

                assertTrue(ctx.getBean(FeatureToggle::class.java).isEnabled(flag, false))
                assertEvaluationContext(
                    assertNotNull(
                        factory.created
                            .single()
                            .provider.lastContext,
                    ),
                )
            }
    }

    @Test
    fun `an unsupported yaml attribute type fails naming the path and never the value`() {
        runner()
            .withBean(OpenFeatureToggleRuntimeFactory::class.java, { isolatedRuntimeFactory(FakeFactory()) })
            .withBean(FeatureProviderConfiguration::class.java, { FakeConfig() })
            .withInitializer { ctx ->
                ctx.environment.propertySources.addFirst(
                    MapPropertySource(
                        "bad-attributes",
                        mapOf(
                            "tally.name" to "boot4-bad-attr",
                            "tally.context.attributes.outer.since" to Date(1_577_923_200_000L),
                        ),
                    ),
                )
            }.run { ctx ->
                val failure = causes(ctx).filterIsInstance<FeatureToggleInitializationException>().first()
                val message = failure.message.orEmpty()
                assertTrue("tally.context.attributes" in message && "outer.since" in message, message)
                assertFalse("2020" in message || "Jan" in message, message)
                assertTrue(failure.cause is InvalidFeatureContextException)
            }
    }
}
