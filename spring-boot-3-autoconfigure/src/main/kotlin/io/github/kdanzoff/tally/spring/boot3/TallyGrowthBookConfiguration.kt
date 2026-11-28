package io.github.kdanzoff.tally.spring.boot3

import io.github.kdanzoff.tally.core.FeatureToggleInitializationException
import io.github.kdanzoff.tally.core.spi.FeatureProviderConfiguration
import io.github.kdanzoff.tally.openfeature.OpenFeatureToggleRuntimeFactory
import io.github.kdanzoff.tally.provider.growthbook.GrowthBookFeatureProviderConfiguration
import io.github.kdanzoff.tally.provider.growthbook.GrowthBookFeatureProviderFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/**
 * GrowthBook wiring: only when the GrowthBook module is on the classpath and `tally.provider=growthbook`. The GrowthBook Java SDK
 * itself (JitPack only) is checked by the provider factory, which explains how to add it.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnClass(name = [GROWTHBOOK_FACTORY])
@ConditionalOnProperty(prefix = "tally", name = ["provider"], havingValue = "growthbook")
public class TallyGrowthBookConfiguration {
    /** Registers the GrowthBook provider factory. */
    @Bean
    @ConditionalOnMissingBean
    public fun tallyGrowthBookRuntimeFactory(): OpenFeatureToggleRuntimeFactory =
        OpenFeatureToggleRuntimeFactory.builder().register(GrowthBookFeatureProviderFactory()).build()

    /** Built from `tally.growthbook.*`; unset optional values use the provider defaults. Keys never appear in messages. */
    @Bean
    @ConditionalOnMissingBean(FeatureProviderConfiguration::class)
    public fun tallyGrowthBookProviderConfiguration(properties: TallyProperties): GrowthBookFeatureProviderConfiguration {
        val growthBook = properties.growthbook
        val key = growthBook.clientKey ?: throw FeatureToggleInitializationException("tally.growthbook.client-key must be set")
        return GrowthBookFeatureProviderConfiguration(
            clientKey = key,
            apiHost = growthBook.apiHost ?: GrowthBookFeatureProviderConfiguration.DEFAULT_API_HOST,
            decryptionKey = growthBook.decryptionKey,
            refreshInterval = growthBook.refreshInterval ?: GrowthBookFeatureProviderConfiguration.DEFAULT_REFRESH_INTERVAL,
            requestTimeout = growthBook.requestTimeout ?: GrowthBookFeatureProviderConfiguration.DEFAULT_REQUEST_TIMEOUT,
        )
    }
}
