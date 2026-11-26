package io.github.kdanzoff.tally.spring

import io.github.kdanzoff.tally.core.application.api.FeatureToggle
import io.github.kdanzoff.tally.core.application.api.FeatureToggleRuntime
import io.github.kdanzoff.tally.core.application.port.ProviderConfiguration
import io.github.kdanzoff.tally.core.configuration.FeatureToggleConfiguration
import io.github.kdanzoff.tally.openfeature.configuration.FeatureToggleRuntimeFactory
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/**
 * Plain Spring Framework wiring (no Spring Boot): import it with [EnableTally] or `@Import(TallyConfiguration::class)`.
 *
 * The application supplies three beans (Framework has no conditions, so nothing is defaulted):
 * - a [FeatureToggleConfiguration],
 * - one [ProviderConfiguration] (provider-specific),
 * - a [FeatureToggleRuntimeFactory] with the provider factory registered explicitly.
 *
 * This configuration contributes the [FeatureToggleRuntime] and the [FeatureToggle]. The runtime is initialized as the
 * bean's init method (with `failFast=true` a failure aborts the context refresh, the original
 * `FeatureToggleInitializationException` stays in the cause chain) and closed as its destroy method. Closing never touches
 * the global OpenFeature API.
 */
@Configuration(proxyBeanMethods = false)
public class TallyConfiguration {
    /** The runtime: `initialize()` on bean creation, `close()` when the context closes. */
    @Bean(initMethod = "initialize", destroyMethod = "close")
    public fun tallyFeatureToggleRuntime(
        factory: FeatureToggleRuntimeFactory,
        configuration: FeatureToggleConfiguration,
        provider: ProviderConfiguration,
    ): FeatureToggleRuntime = factory.create(configuration, provider)

    /** The evaluation entry point of [runtime]. */
    @Bean
    public fun tallyFeatureToggle(runtime: FeatureToggleRuntime): FeatureToggle = runtime.featureToggle
}
