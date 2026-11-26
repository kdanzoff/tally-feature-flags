package io.github.kdanzoff.tally.samples.framework

import io.github.kdanzoff.tally.core.application.api.FeatureToggle
import io.github.kdanzoff.tally.core.application.port.ProviderConfiguration
import io.github.kdanzoff.tally.core.configuration.FeatureToggleConfiguration
import io.github.kdanzoff.tally.core.domain.model.FeatureContext
import io.github.kdanzoff.tally.core.domain.model.FeatureKey
import io.github.kdanzoff.tally.openfeature.configuration.FeatureToggleRuntimeFactory
import io.github.kdanzoff.tally.provider.posthog.configuration.PostHogProviderConfiguration
import io.github.kdanzoff.tally.provider.posthog.configuration.PostHogProviderFactory
import io.github.kdanzoff.tally.spring.EnableTally
import org.springframework.context.annotation.AnnotationConfigApplicationContext
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

private fun env(
    name: String,
    default: String,
): String = System.getenv(name)?.takeIf { it.isNotBlank() } ?: default

/** Small service that uses the injected [FeatureToggle]; the caller default wins on any failure. */
class CheckoutService(
    private val toggle: FeatureToggle,
) {
    fun newCheckoutEnabled(userId: String): Boolean =
        toggle.isEnabled(FeatureKey("new-checkout"), defaultValue = false, context = FeatureContext(userId))
}

/** Framework has no conditions: the application supplies configuration, provider configuration and factory itself. */
@Configuration(proxyBeanMethods = false)
@EnableTally
class AppConfig {
    @Bean
    fun featureToggleConfiguration(): FeatureToggleConfiguration = FeatureToggleConfiguration(domain = "sample-framework")

    @Bean
    fun providerConfiguration(): ProviderConfiguration =
        PostHogProviderConfiguration(
            projectApiKey = env("POSTHOG_PROJECT_API_KEY", "phc_sample_not_a_real_key"),
            host = env("POSTHOG_HOST", "http://127.0.0.1:9"),
        )

    @Bean
    fun runtimeFactory(): FeatureToggleRuntimeFactory = FeatureToggleRuntimeFactory.builder().register(PostHogProviderFactory()).build()

    @Bean
    fun checkoutService(toggle: FeatureToggle): CheckoutService = CheckoutService(toggle)
}

fun main() {
    AnnotationConfigApplicationContext(AppConfig::class.java).use { ctx ->
        println("new-checkout enabled: ${ctx.getBean(CheckoutService::class.java).newCheckoutEnabled("user-42")}")
    }
}
