package io.github.kdanzoff.tally.spring.boot3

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
import org.springframework.core.env.MapPropertySource
import org.springframework.core.io.ByteArrayResource
import java.util.Date
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

class TallyAutoConfigurationTest {
    private val flag = FeatureKey("flag")
    private val secret = "super-secret-key-123"
    private val runner = ApplicationContextRunner().withConfiguration(AutoConfigurations.of(TallyAutoConfiguration::class.java))

    private fun causes(context: AssertableApplicationContext): List<Throwable> =
        generateSequence(context.startupFailure) { it.cause }.toList()

    /** Fake provider supplied as application beans (no real provider needed). */
    private fun ApplicationContextRunner.withFake(factory: FakeFactory = FakeFactory()): ApplicationContextRunner =
        withBean(OpenFeatureToggleRuntimeFactory::class.java, { runtimeFactory(factory) })
            .withBean(FeatureProviderConfiguration::class.java, { FakeConfig() })

    @Test
    fun `runs on Spring Boot 3`() {
        assertTrue(SpringBootVersion.getVersion().startsWith("3."), SpringBootVersion.getVersion())
    }

    @Test
    fun `auto-configuration builds a ready runtime from properties and closes it with the context`() {
        val factory = FakeFactory()
        var runtime: FeatureToggleRuntime? = null
        runner
            .withFake(factory)
            .withPropertyValues("tally.name=boot3-test", "tally.context.attributes.tier=gold", "tally.initialization.timeout=5s")
            .run { ctx ->
                assertNotNull(ctx.getBean(FeatureToggleRuntime::class.java)).also { runtime = it }
                assertEquals(RuntimeState.READY, runtime!!.state)
                assertTrue(ctx.getBean(FeatureToggle::class.java).isEnabled(flag, false))
                val cfg = ctx.getBean(FeatureToggleConfiguration::class.java)
                assertEquals("boot3-test", cfg.name)
                assertEquals("gold", cfg.defaultContext.attributes["tier"])
                assertEquals(5, cfg.initialization.timeout.seconds)
                assertTrue(cfg.initialization.failFast)
            }
        assertEquals(RuntimeState.CLOSED, runtime!!.state)
        assertEquals(
            1,
            factory.created
                .single()
                .closes
                .get(),
        )
    }

    @Test
    fun `tally enabled false registers nothing`() {
        runner.withFake().withPropertyValues("tally.enabled=false", "tally.name=x").run { ctx ->
            assertTrue(ctx.getBeansOfType(FeatureToggle::class.java).isEmpty())
            assertTrue(ctx.getBeansOfType(FeatureToggleRuntime::class.java).isEmpty())
            assertTrue(ctx.getBeansOfType(FeatureToggleConfiguration::class.java).isEmpty())
        }
    }

    @Test
    fun `user supplied FeatureToggle and configuration beans replace the defaults`() {
        val plainFactory = FakeFactory()
        runner
            .withFake(plainFactory)
            .withPropertyValues("tally.name=orig")
            .run { plain ->
                val replacement = plain.getBean(FeatureToggle::class.java)
                runner
                    .withFake()
                    .withBean(FeatureToggleConfiguration::class.java, { FeatureToggleConfiguration("user-name") })
                    .withBean(FeatureToggle::class.java, { replacement })
                    .run { ctx ->
                        assertEquals("user-name", ctx.getBean(FeatureToggleConfiguration::class.java).name)
                        assertSame(replacement, ctx.getBean(FeatureToggle::class.java))
                    }
            }
    }

    @Test
    fun `user supplied runtime factory and provider configuration are used`() {
        val factory = FakeFactory()
        runner.withFake(factory).withPropertyValues("tally.name=own", "tally.provider=posthog").run { ctx ->
            assertEquals(RuntimeState.READY, ctx.getBean(FeatureToggleRuntime::class.java).state)
            assertEquals(1, factory.created.size)
            assertTrue(ctx.getBean(FeatureProviderConfiguration::class.java) is FakeConfig)
        }
    }

    @Test
    fun `missing provider fails with a clear message`() {
        runner.withPropertyValues("tally.name=x").run { ctx ->
            val failure = causes(ctx).filterIsInstance<FeatureToggleInitializationException>().single()
            assertTrue("tally.provider is not set" in failure.message.orEmpty(), failure.message)
        }
    }

    @Test
    fun `unknown provider fails listing the valid values`() {
        runner.withPropertyValues("tally.name=x", "tally.provider=launchdarkly").run { ctx ->
            val message =
                causes(ctx)
                    .filterIsInstance<FeatureToggleInitializationException>()
                    .single()
                    .message
                    .orEmpty()
            assertTrue("Unknown tally.provider 'launchdarkly'" in message && "growthbook" in message && "posthog" in message, message)
        }
    }

    @Test
    fun `provider module missing from the classpath fails naming the artifact`() {
        runner
            .withClassLoader(FilteredClassLoader(PostHogFeatureProviderFactory::class.java))
            .withPropertyValues("tally.name=x", "tally.provider=posthog", "tally.posthog.project-api-key=$secret")
            .run { ctx ->
                val message =
                    causes(ctx)
                        .filterIsInstance<FeatureToggleInitializationException>()
                        .single()
                        .message
                        .orEmpty()
                assertTrue("tallyff-provider-posthog" in message, message)
                assertFalse(secret in message)
            }
        runner
            .withClassLoader(FilteredClassLoader(GrowthBookFeatureProviderFactory::class.java))
            .withPropertyValues("tally.name=x", "tally.provider=growthbook")
            .run { ctx ->
                val message =
                    causes(ctx)
                        .filterIsInstance<FeatureToggleInitializationException>()
                        .single()
                        .message
                        .orEmpty()
                assertTrue("tallyff-provider-growthbook" in message, message)
            }
    }

    @Test
    fun `only the selected provider is built and the other one is ignored`() {
        runner
            .withPropertyValues(
                "tally.name=posthog-only",
                "tally.provider=posthog",
                "tally.posthog.project-api-key=$secret",
                "tally.posthog.self-hosted.url=http://localhost:1",
                "tally.growthbook.client-key=",
            ).run { ctx ->
                assertEquals(RuntimeState.READY, ctx.getBean(FeatureToggleRuntime::class.java).state)
                assertTrue(ctx.getBeansOfType(GrowthBookFeatureProviderConfiguration::class.java).isEmpty())
                val cfg = ctx.getBean(PostHogFeatureProviderConfiguration::class.java)
                assertEquals("http://localhost:1", cfg.host)
                assertFalse(secret in cfg.toString())
                assertTrue(ctx.getBean(OpenFeatureToggleRuntimeFactory::class.java) !== null)
            }
    }

    @Test
    fun `posthog region selects the cloud host and is exclusive with host`() {
        val base = arrayOf("tally.name=r", "tally.provider=posthog", "tally.posthog.project-api-key=$secret")
        runner.withPropertyValues(*base, "tally.posthog.cloud.region=EU").run { ctx ->
            assertEquals("https://eu.i.posthog.com", ctx.getBean(PostHogFeatureProviderConfiguration::class.java).host)
        }
        runner.withPropertyValues(*base, "tally.posthog.cloud.region=eu", "tally.posthog.self-hosted.url=http://localhost:1").run { ctx ->
            assertNotNull(ctx.startupFailure)
            assertTrue("mutually exclusive" in generateSequence(ctx.startupFailure) { it.cause }.joinToString { it.message.orEmpty() })
        }
        runner.withPropertyValues(*base, "tally.posthog.cloud.region=mars").run { ctx ->
            assertNotNull(ctx.startupFailure)
            assertTrue("us, eu" in generateSequence(ctx.startupFailure) { it.cause }.joinToString { it.message.orEmpty() })
        }
    }

    @Test
    fun `posthog defaults come from the provider configuration`() {
        runner.withPropertyValues("tally.name=d", "tally.provider=PostHog", "tally.posthog.project-api-key=$secret").run { ctx ->
            val cfg = ctx.getBean(PostHogFeatureProviderConfiguration::class.java)
            assertEquals(PostHogFeatureProviderConfiguration.DEFAULT_HOST, cfg.host)
            assertTrue(cfg.sendFeatureFlagEvents)
        }
    }

    @Test
    fun `invalid posthog configuration fails without the secret in any message`() {
        runner
            .withPropertyValues(
                "tally.name=d",
                "tally.provider=posthog",
                "tally.posthog.project-api-key=$secret",
                "tally.posthog.self-hosted.url=ftp://$secret@h",
            ).run { ctx ->
                val all = causes(ctx)
                assertTrue(all.filterIsInstance<FeatureToggleInitializationException>().isNotEmpty())
                assertTrue(all.none { secret in it.message.orEmpty() }, all.map { it.message }.toString())
            }
        runner.withPropertyValues("tally.name=d", "tally.provider=posthog", "tally.posthog.project-api-key=  ").run { ctx ->
            assertTrue(causes(ctx).any { it is FeatureToggleInitializationException && "blank" in it.message.orEmpty() })
        }
        runner.withPropertyValues("tally.name=d", "tally.provider=posthog").run { ctx ->
            assertTrue(causes(ctx).any { "tally.posthog.project-api-key must be set" in it.message.orEmpty() })
        }
    }

    @Test
    fun `invalid growthbook configuration fails with the right cause and no secret`() {
        runner
            .withPropertyValues(
                "tally.name=d",
                "tally.provider=growthbook",
                "tally.growthbook.client-key=$secret",
                "tally.growthbook.api-host=nope",
            ).run { ctx ->
                val all = causes(ctx)
                assertTrue(all.any { it is FeatureToggleInitializationException && "apiHost" in it.message.orEmpty() })
                assertTrue(all.none { secret in it.message.orEmpty() })
            }
        runner.withPropertyValues("tally.name=d", "tally.provider=growthbook").run { ctx ->
            assertTrue(causes(ctx).any { "tally.growthbook.client-key must be set" in it.message.orEmpty() })
        }
    }

    @Test
    fun `growthbook wiring reaches the provider factory which explains the missing sdk`() {
        // The GrowthBook SDK is compileOnly in the provider module, so it is absent here: proves the factory is registered.
        runner
            .withPropertyValues(
                "tally.name=d",
                "tally.provider=growthbook",
                "tally.growthbook.client-key=$secret",
                "tally.growthbook.refresh-interval=30s",
            ).run { ctx ->
                val all = causes(ctx)
                assertTrue(all.any { "GrowthBook Java SDK" in it.message.orEmpty() }, all.map { it.message }.toString())
                assertTrue(all.none { secret in it.message.orEmpty() })
            }
    }

    @Test
    fun `invalid name and missing name fail`() {
        runner.withFake().withPropertyValues("tally.name=bad name!").run { ctx ->
            assertTrue(causes(ctx).any { it is FeatureToggleInitializationException })
        }
        runner.withFake().run { ctx ->
            assertTrue(causes(ctx).any { "tally.name must be set" in it.message.orEmpty() })
        }
    }

    @Test
    fun `evaluation timeout property is bound into the configuration`() {
        runner.withFake().withPropertyValues("tally.name=ff", "tally.evaluation.timeout=250ms").run { ctx ->
            assertTrue(ctx.startupFailure == null)
            assertEquals(
                250,
                ctx
                    .getBean(FeatureToggleConfiguration::class.java)
                    .evaluation.timeout!!
                    .toMillis(),
            )
        }
        runner.withFake().withPropertyValues("tally.name=ff").run { ctx ->
            assertEquals(null, ctx.getBean(FeatureToggleConfiguration::class.java).evaluation.timeout)
        }
    }

    @Test
    fun `fail-fast property is bound into the configuration`() {
        runner.withFake().withPropertyValues("tally.name=ff", "tally.initialization.fail-fast=false").run { ctx ->
            assertTrue(ctx.startupFailure == null)
            assertFalse(ctx.getBean(FeatureToggleConfiguration::class.java).initialization.failFast)
            assertEquals(RuntimeState.READY, ctx.getBean(FeatureToggleRuntime::class.java).state)
        }
    }

    @Test
    fun `two contexts in one JVM are isolated`() {
        val a = FakeFactory()
        val b = FakeFactory()
        runner.withFake(a).withPropertyValues("tally.name=ctx-a").run { ctxA ->
            runner.withFake(b).withPropertyValues("tally.name=ctx-b").run { ctxB ->
                val ra = ctxA.getBean(FeatureToggleRuntime::class.java)
                val rb = ctxB.getBean(FeatureToggleRuntime::class.java)
                assertNotSame(ra, rb)
                assertEquals(RuntimeState.READY, ra.state)
                assertEquals(RuntimeState.READY, rb.state)
            }
            assertEquals(
                1,
                b.created
                    .single()
                    .closes
                    .get(),
            )
            assertEquals(
                0,
                a.created
                    .single()
                    .closes
                    .get(),
            )
        }
    }

    @Test
    fun `properties never print secrets`() {
        val props = TallyProperties()
        props.posthog.projectApiKey = secret
        props.growthbook.clientKey = secret
        props.growthbook.decryptionKey = secret
        props.posthog.defaultDistinctId = secret
        props.context.attributes["email"] = secret
        assertFalse(secret in props.toString() + props.posthog + props.growthbook + props.context)
    }

    @Test
    fun `configuration metadata lists every property`() {
        val json =
            javaClass.classLoader
                .getResourceAsStream("META-INF/spring-configuration-metadata.json")!!
                .readBytes()
                .decodeToString()
        listOf(
            "enabled",
            "provider",
            "name",
            "initialization.fail-fast",
            "initialization.timeout",
            "evaluation.timeout",
            "context.attributes",
            "growthbook.client-key",
            "growthbook.api-host",
            "growthbook.decryption-key",
            "growthbook.refresh-interval",
            "growthbook.request-timeout",
            "posthog.project-api-key",
            "posthog.self-hosted.url",
            "posthog.cloud.region",
            "posthog.default-distinct-id",
            "posthog.send-feature-flag-events",
        ).forEach { assertTrue("\"tally.$it\"" in json, it) }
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
        runner
            .withFake(factory)
            .withYaml(
                """
                tally:
                  name: boot3-attrs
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
        runner
            .withFake()
            .withInitializer { ctx ->
                ctx.environment.propertySources.addFirst(
                    MapPropertySource(
                        "bad-attributes",
                        mapOf(
                            "tally.name" to "boot3-bad-attr",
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
