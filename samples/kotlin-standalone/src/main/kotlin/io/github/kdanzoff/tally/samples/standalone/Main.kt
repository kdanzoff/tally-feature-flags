package io.github.kdanzoff.tally.samples.standalone

import io.github.kdanzoff.tally.core.FeatureContext
import io.github.kdanzoff.tally.core.FeatureKey
import io.github.kdanzoff.tally.core.FeatureToggle
import io.github.kdanzoff.tally.core.FeatureToggleConfiguration
import io.github.kdanzoff.tally.openfeature.OpenFeatureToggleRuntimeFactory
import io.github.kdanzoff.tally.provider.posthog.PostHogFeatureProviderConfiguration
import io.github.kdanzoff.tally.provider.posthog.PostHogFeatureProviderFactory

/** Key and host come from the environment; the defaults are harmless (no real key, unreachable local host). */
private fun env(
    name: String,
    default: String,
): String = System.getenv(name)?.takeIf { it.isNotBlank() } ?: default

/** Evaluates the demo flag; the caller default is returned whenever evaluation cannot succeed. */
fun checkoutEnabled(toggle: FeatureToggle): Boolean =
    toggle.isEnabled(FeatureKey("new-checkout"), defaultValue = false, context = FeatureContext("user-42"))

fun main() {
    val factory = OpenFeatureToggleRuntimeFactory.builder().register(PostHogFeatureProviderFactory()).build()
    val runtime =
        factory.create(
            FeatureToggleConfiguration(name = "sample-standalone"),
            PostHogFeatureProviderConfiguration(
                projectApiKey = env("POSTHOG_PROJECT_API_KEY", "phc_sample_not_a_real_key"),
                host = env("POSTHOG_HOST", "http://127.0.0.1:9"),
            ),
        )
    runtime.use {
        it.initialize()
        println("new-checkout enabled: ${checkoutEnabled(it.featureToggle)}")
    }
}
