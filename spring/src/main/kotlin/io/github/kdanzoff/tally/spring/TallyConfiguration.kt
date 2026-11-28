package io.github.kdanzoff.tally.spring

import io.github.kdanzoff.tally.core.FeatureToggle
import io.github.kdanzoff.tally.core.FeatureToggleConfiguration
import io.github.kdanzoff.tally.core.FeatureToggleRuntime
import io.github.kdanzoff.tally.core.spi.FeatureProviderConfiguration
import io.github.kdanzoff.tally.openfeature.OpenFeatureToggleRuntimeFactory
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/**
 * Plain Spring Framework wiring (no Spring Boot): import it with [EnableTally] or `@Import(TallyConfiguration::class)`.
 *
 * The application supplies three beans (Framework has no conditions, so nothing is defaulted):
 * - a [FeatureToggleConfiguration],
 * - one [FeatureProviderConfiguration] (provider-specific),
 * - a [OpenFeatureToggleRuntimeFactory] with the provider factory registered explicitly.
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
        factory: OpenFeatureToggleRuntimeFactory,
        configuration: FeatureToggleConfiguration,
        provider: FeatureProviderConfiguration,
    ): FeatureToggleRuntime = factory.create(configuration, provider)

    /** The evaluation entry point of [runtime]. */
    @Bean
    public fun tallyFeatureToggle(runtime: FeatureToggleRuntime): FeatureToggle = runtime.featureToggle
}
