package io.github.kdanzoff.tally.samples.framework

import io.github.kdanzoff.tally.core.FeatureContext
import io.github.kdanzoff.tally.core.FeatureKey
import io.github.kdanzoff.tally.core.FeatureToggle
import io.github.kdanzoff.tally.core.FeatureToggleConfiguration
import io.github.kdanzoff.tally.core.spi.FeatureProviderConfiguration
import io.github.kdanzoff.tally.openfeature.OpenFeatureToggleRuntimeFactory
import io.github.kdanzoff.tally.provider.posthog.PostHogFeatureProviderConfiguration
import io.github.kdanzoff.tally.provider.posthog.PostHogFeatureProviderFactory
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
    private val featureToggle: FeatureToggle,
) {
    fun newCheckoutEnabled(userId: String): Boolean =
        featureToggle.isEnabled(FeatureKey("new-checkout"), defaultValue = false, context = FeatureContext(userId))
}

/** Framework has no conditions: the application supplies configuration, provider configuration and factory itself. */
@Configuration(proxyBeanMethods = false)
@EnableTally
class AppConfig {
    @Bean
    fun featureToggleConfiguration(): FeatureToggleConfiguration = FeatureToggleConfiguration(name = "sample-framework")

    @Bean
    fun providerConfiguration(): FeatureProviderConfiguration =
        PostHogFeatureProviderConfiguration(
            projectApiKey = env("POSTHOG_PROJECT_API_KEY", "phc_sample_not_a_real_key"),
            host = env("POSTHOG_HOST", "http://127.0.0.1:9"),
        )

    @Bean
    fun runtimeFactory(): OpenFeatureToggleRuntimeFactory =
        OpenFeatureToggleRuntimeFactory.builder().register(PostHogFeatureProviderFactory()).build()

    @Bean
    fun checkoutService(feature: FeatureToggle): CheckoutService = CheckoutService(feature)
}

fun main() {
    AnnotationConfigApplicationContext(AppConfig::class.java).use { ctx ->
        println("new-checkout enabled: ${ctx.getBean(CheckoutService::class.java).newCheckoutEnabled("user-42")}")
    }
}
