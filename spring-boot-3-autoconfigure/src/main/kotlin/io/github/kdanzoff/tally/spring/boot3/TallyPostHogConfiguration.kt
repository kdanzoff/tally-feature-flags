package io.github.kdanzoff.tally.spring.boot3

import io.github.kdanzoff.tally.core.application.port.ProviderConfiguration
import io.github.kdanzoff.tally.core.domain.exception.FeatureToggleInitializationException
import io.github.kdanzoff.tally.openfeature.configuration.FeatureToggleRuntimeFactory
import io.github.kdanzoff.tally.provider.posthog.configuration.PostHogProviderConfiguration
import io.github.kdanzoff.tally.provider.posthog.configuration.PostHogProviderFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/** PostHog wiring: only when the PostHog module is on the classpath and `tally.provider=posthog`. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnClass(name = [POSTHOG_FACTORY])
@ConditionalOnProperty(prefix = "tally", name = ["provider"], havingValue = "posthog")
public class TallyPostHogConfiguration {
    /** Registers the PostHog provider factory. */
    @Bean
    @ConditionalOnMissingBean
    public fun tallyPostHogRuntimeFactory(): FeatureToggleRuntimeFactory =
        FeatureToggleRuntimeFactory.builder().register(PostHogProviderFactory()).build()

    /** Built from `tally.posthog.*`; unset optional values use the provider defaults. The key never appears in messages. */
    @Bean
    @ConditionalOnMissingBean(ProviderConfiguration::class)
    public fun tallyPostHogProviderConfiguration(properties: TallyProperties): PostHogProviderConfiguration {
        val posthog = properties.posthog
        val key = posthog.projectApiKey ?: throw FeatureToggleInitializationException("tally.posthog.project-api-key must be set")
        return PostHogProviderConfiguration(
            projectApiKey = key,
            host = posthog.host ?: PostHogProviderConfiguration.DEFAULT_HOST,
            defaultDistinctId = posthog.defaultDistinctId,
            sendFeatureFlagEvents = posthog.sendFeatureFlagEvents,
        )
    }
}
