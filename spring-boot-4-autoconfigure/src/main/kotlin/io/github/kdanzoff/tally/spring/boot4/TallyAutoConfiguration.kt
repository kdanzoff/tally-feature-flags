package io.github.kdanzoff.tally.spring.boot4

import io.github.kdanzoff.tally.core.application.api.FeatureToggle
import io.github.kdanzoff.tally.core.application.api.FeatureToggleRuntime
import io.github.kdanzoff.tally.core.application.port.ProviderConfiguration
import io.github.kdanzoff.tally.core.configuration.FeatureToggleConfiguration
import io.github.kdanzoff.tally.core.configuration.InitializationSettings
import io.github.kdanzoff.tally.core.domain.exception.FeatureToggleInitializationException
import io.github.kdanzoff.tally.core.domain.model.FeatureContext
import io.github.kdanzoff.tally.openfeature.configuration.FeatureToggleRuntimeFactory
import io.github.kdanzoff.tally.provider.growthbook.configuration.GrowthBookProviderConfiguration
import io.github.kdanzoff.tally.provider.growthbook.configuration.GrowthBookProviderFactory
import io.github.kdanzoff.tally.provider.posthog.configuration.PostHogProviderConfiguration
import io.github.kdanzoff.tally.provider.posthog.configuration.PostHogProviderFactory
import org.springframework.beans.factory.ObjectProvider
import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.ApplicationContext
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.util.ClassUtils

/**
 * Spring Boot 4 auto-configuration of Tally (registered only through `AutoConfiguration.imports`).
 *
 * Active unless `tally.enabled=false`. Every bean backs off to an application-defined bean of the same type. The runtime and
 * [FeatureToggle] beans mirror `TallyConfiguration` of the `spring` module but are conditional (runtime initialized on start,
 * closed with the context).
 *
 * Provider wiring: `tally.provider=posthog|growthbook` selects a nested configuration, guarded by `@ConditionalOnClass` of the
 * provider factory, that contributes the provider's [ProviderConfiguration] and its [TallyProviderRegistration]. Only the
 * selected provider's properties are read. If no [ProviderConfiguration] results (property missing, unknown value, or the
 * provider module is not on the classpath) a fallback fails the context with a message that says what to fix.
 */
@AutoConfiguration
@ConditionalOnProperty(prefix = "tally", name = ["enabled"], havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(TallyProperties::class)
public class TallyAutoConfiguration {
    /** The provider-independent runtime configuration. Fails with the property name when `tally.domain` is missing. */
    @Bean
    @ConditionalOnMissingBean
    public fun tallyFeatureToggleConfiguration(properties: TallyProperties): FeatureToggleConfiguration {
        val domain =
            properties.domain
                ?: throw FeatureToggleInitializationException("Property 'tally.domain' must be set (unique OpenFeature domain)")
        return FeatureToggleConfiguration(
            domain = domain,
            defaultContext = FeatureContext(attributes = properties.context.attributes),
            initialization =
                InitializationSettings(
                    failFast = properties.initialization.failFast,
                    timeout = properties.initialization.timeout,
                ),
        )
    }

    /**
     * The runtime factory with every contributed [TallyProviderRegistration] applied. Depends on the [ProviderConfiguration] so a
     * missing or unusable provider setting is reported first, with its own message.
     */
    @Bean
    @ConditionalOnMissingBean
    public fun tallyFeatureToggleRuntimeFactory(
        registrations: ObjectProvider<TallyProviderRegistration>,
        provider: ProviderConfiguration,
    ): FeatureToggleRuntimeFactory {
        val all = registrations.orderedStream().toList()
        if (all.isEmpty()) {
            throw FeatureToggleInitializationException(
                "No provider factory is registered for ${provider.javaClass.name}: set 'tally.provider' or define a " +
                    "FeatureToggleRuntimeFactory bean",
            )
        }
        return all.fold(FeatureToggleRuntimeFactory.builder()) { builder, registration -> registration.register(builder) }.build()
    }

    /** The runtime: `initialize()` on bean creation (fail-fast aborts the context), `close()` with the context. */
    @Bean(initMethod = "initialize", destroyMethod = "close")
    @ConditionalOnMissingBean
    public fun tallyFeatureToggleRuntime(
        factory: FeatureToggleRuntimeFactory,
        configuration: FeatureToggleConfiguration,
        provider: ProviderConfiguration,
    ): FeatureToggleRuntime = factory.create(configuration, provider)

    /** The evaluation entry point of the runtime. */
    @Bean
    @ConditionalOnMissingBean
    public fun tallyFeatureToggle(runtime: FeatureToggleRuntime): FeatureToggle = runtime.featureToggle

    /** Fallback when no [ProviderConfiguration] exists: always fails, explaining why. */
    @Bean
    @ConditionalOnMissingBean(ProviderConfiguration::class)
    public fun tallyMissingProviderConfiguration(
        properties: TallyProperties,
        context: ApplicationContext,
    ): ProviderConfiguration = throw FeatureToggleInitializationException(providerProblem(properties.provider, context.classLoader))

    /** PostHog: active for `tally.provider=posthog` when the provider module is on the classpath. */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(PostHogProviderFactory::class)
    @ConditionalOnProperty(prefix = "tally", name = ["provider"], havingValue = "posthog")
    public class PostHogProviderConfig {
        /** Built from `tally.posthog.*`. */
        @Bean
        @ConditionalOnMissingBean(ProviderConfiguration::class)
        public fun tallyPostHogProviderConfiguration(properties: TallyProperties): PostHogProviderConfiguration {
            val posthog = properties.posthog
            return PostHogProviderConfiguration(
                projectApiKey = posthog.projectApiKey.orEmpty(),
                host = posthog.host ?: PostHogProviderConfiguration.DEFAULT_HOST,
                defaultDistinctId = posthog.defaultDistinctId,
                sendFeatureFlagEvents = posthog.sendFeatureFlagEvents,
            )
        }

        /** Registers [PostHogProviderFactory]. */
        @Bean
        @ConditionalOnMissingBean(name = ["tallyPostHogRegistration"])
        public fun tallyPostHogRegistration(): TallyProviderRegistration =
            TallyProviderRegistration { it.register(PostHogProviderFactory()) }
    }

    /** GrowthBook: active for `tally.provider=growthbook` when the provider module is on the classpath. */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(GrowthBookProviderFactory::class)
    @ConditionalOnProperty(prefix = "tally", name = ["provider"], havingValue = "growthbook")
    public class GrowthBookProviderConfig {
        /** Built from `tally.growthbook.*`. */
        @Bean
        @ConditionalOnMissingBean(ProviderConfiguration::class)
        public fun tallyGrowthBookProviderConfiguration(properties: TallyProperties): GrowthBookProviderConfiguration {
            val growthbook = properties.growthbook
            return GrowthBookProviderConfiguration(
                clientKey = growthbook.clientKey.orEmpty(),
                apiHost = growthbook.apiHost ?: GrowthBookProviderConfiguration.DEFAULT_API_HOST,
                decryptionKey = growthbook.decryptionKey,
                refreshInterval = growthbook.refreshInterval ?: GrowthBookProviderConfiguration.DEFAULT_REFRESH_INTERVAL,
                requestTimeout = growthbook.requestTimeout ?: GrowthBookProviderConfiguration.DEFAULT_REQUEST_TIMEOUT,
            )
        }

        /** Registers [GrowthBookProviderFactory]. */
        @Bean
        @ConditionalOnMissingBean(name = ["tallyGrowthBookRegistration"])
        public fun tallyGrowthBookRegistration(): TallyProviderRegistration =
            TallyProviderRegistration { it.register(GrowthBookProviderFactory()) }
    }

    private companion object {
        val PROVIDERS =
            mapOf(
                "posthog" to
                    ("tallyff-provider-posthog" to "io.github.kdanzoff.tally.provider.posthog.configuration.PostHogProviderFactory"),
                "growthbook" to
                    (
                        "tallyff-provider-growthbook" to
                            "io.github.kdanzoff.tally.provider.growthbook.configuration.GrowthBookProviderFactory"
                    ),
            )

        fun providerProblem(
            provider: String?,
            classLoader: ClassLoader?,
        ): String {
            val valid = PROVIDERS.keys.joinToString(" or ") { "'$it'" }
            val entry = provider?.let { PROVIDERS[it.lowercase()] }
            return when {
                provider == null -> "Property 'tally.provider' must be set to $valid (or define a ProviderConfiguration bean)"
                entry == null -> "Unknown value for property 'tally.provider': valid values are $valid"
                !ClassUtils.isPresent(entry.second, classLoader) ->
                    "Property 'tally.provider' is '${provider.lowercase()}' but the provider module is not on the classpath: " +
                        "add the dependency io.github.kdanzoff:${entry.first}"
                else -> "No ProviderConfiguration could be created for 'tally.provider=${provider.lowercase()}'"
            }
        }
    }
}
