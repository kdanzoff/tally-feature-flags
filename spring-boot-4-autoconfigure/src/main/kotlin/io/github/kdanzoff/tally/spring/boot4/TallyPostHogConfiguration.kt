package io.github.kdanzoff.tally.spring.boot4

import io.github.kdanzoff.tally.core.FeatureToggleInitializationException
import io.github.kdanzoff.tally.core.spi.FeatureProviderConfiguration
import io.github.kdanzoff.tally.openfeature.OpenFeatureToggleRuntimeFactory
import io.github.kdanzoff.tally.provider.posthog.PostHogFeatureProviderConfiguration
import io.github.kdanzoff.tally.provider.posthog.PostHogFeatureProviderFactory
import io.github.kdanzoff.tally.provider.posthog.PostHogRegion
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
    public fun tallyPostHogRuntimeFactory(): OpenFeatureToggleRuntimeFactory =
        OpenFeatureToggleRuntimeFactory.builder().register(PostHogFeatureProviderFactory()).build()

    /** Built from `tally.posthog.*`; unset optional values use the provider defaults. The key never appears in messages. */
    @Bean
    @ConditionalOnMissingBean(FeatureProviderConfiguration::class)
    public fun tallyPostHogProviderConfiguration(properties: TallyProperties): PostHogFeatureProviderConfiguration {
        val posthog = properties.posthog
        val key = posthog.projectApiKey ?: throw FeatureToggleInitializationException("tally.posthog.project-api-key must be set")
        return PostHogFeatureProviderConfiguration(
            projectApiKey = key,
            host = resolveHost(posthog.region, posthog.host),
            defaultDistinctId = posthog.defaultDistinctId,
            sendFeatureFlagEvents = posthog.sendFeatureFlagEvents,
        )
    }

    private fun resolveHost(
        region: String?,
        host: String?,
    ): String {
        if (region != null && host != null) {
            throw FeatureToggleInitializationException("tally.posthog.region and tally.posthog.host are mutually exclusive")
        }
        if (region == null) return host ?: PostHogFeatureProviderConfiguration.DEFAULT_HOST
        return PostHogRegion.entries.firstOrNull { it.name.equals(region.trim(), ignoreCase = true) }?.host
            ?: throw FeatureToggleInitializationException(
                "tally.posthog.region must be one of ${PostHogRegion.entries.joinToString { it.name.lowercase() }}",
            )
    }
}
