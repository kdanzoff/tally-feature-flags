package io.github.kdanzoff.tally.samples.standalone

import io.github.kdanzoff.tally.core.application.api.FeatureToggle
import io.github.kdanzoff.tally.core.configuration.FeatureToggleConfiguration
import io.github.kdanzoff.tally.core.domain.model.FeatureContext
import io.github.kdanzoff.tally.core.domain.model.FeatureKey
import io.github.kdanzoff.tally.openfeature.configuration.FeatureToggleRuntimeFactory
import io.github.kdanzoff.tally.provider.posthog.configuration.PostHogProviderConfiguration
import io.github.kdanzoff.tally.provider.posthog.configuration.PostHogProviderFactory

/** Key and host come from the environment; the defaults are harmless (no real key, unreachable local host). */
private fun env(
    name: String,
    default: String,
): String = System.getenv(name)?.takeIf { it.isNotBlank() } ?: default

/** Evaluates the demo flag; the caller default is returned whenever evaluation cannot succeed. */
fun checkoutEnabled(toggle: FeatureToggle): Boolean =
    toggle.isEnabled(FeatureKey("new-checkout"), defaultValue = false, context = FeatureContext("user-42"))

fun main() {
    val factory = FeatureToggleRuntimeFactory.builder().register(PostHogProviderFactory()).build()
    val runtime =
        factory.create(
            FeatureToggleConfiguration(domain = "sample-standalone"),
            PostHogProviderConfiguration(
                projectApiKey = env("POSTHOG_PROJECT_API_KEY", "phc_sample_not_a_real_key"),
                host = env("POSTHOG_HOST", "http://127.0.0.1:9"),
            ),
        )
    runtime.use {
        it.initialize()
        println("new-checkout enabled: ${checkoutEnabled(it.featureToggle)}")
    }
}
