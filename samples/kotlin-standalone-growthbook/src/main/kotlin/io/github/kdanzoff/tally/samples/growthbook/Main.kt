package io.github.kdanzoff.tally.samples.growthbook

import io.github.kdanzoff.tally.core.FeatureContext
import io.github.kdanzoff.tally.core.FeatureKey
import io.github.kdanzoff.tally.core.FeatureToggle
import io.github.kdanzoff.tally.core.FeatureToggleConfiguration
import io.github.kdanzoff.tally.core.InitializationSettings
import io.github.kdanzoff.tally.openfeature.OpenFeatureToggleRuntimeFactory
import io.github.kdanzoff.tally.provider.growthbook.GrowthBookFeatureProviderConfiguration
import io.github.kdanzoff.tally.provider.growthbook.GrowthBookFeatureProviderFactory
import java.time.Duration

private const val INIT_TIMEOUT_SECONDS = 5L
private const val FETCH_TIMEOUT_SECONDS = 2L
private val INIT_TIMEOUT: Duration = Duration.ofSeconds(INIT_TIMEOUT_SECONDS)
private val FETCH_TIMEOUT: Duration = Duration.ofSeconds(FETCH_TIMEOUT_SECONDS)

/** Client key and host come from the environment; the defaults are harmless (no real key, unreachable local host). */
private fun env(
    name: String,
    default: String,
): String = System.getenv(name)?.takeIf { it.isNotBlank() } ?: default

/** Evaluates the demo flag; the caller default is returned whenever evaluation cannot succeed. */
fun checkoutEnabled(toggle: FeatureToggle): Boolean =
    toggle.isEnabled(FeatureKey("new-checkout"), defaultValue = false, context = FeatureContext("user-42"))

fun main() {
    val factory = OpenFeatureToggleRuntimeFactory.builder().register(GrowthBookFeatureProviderFactory()).build()
    val runtime =
        factory.create(
            // failFast = false: an unreachable GrowthBook is logged at ERROR and the caller defaults are used, instead of failing.
            FeatureToggleConfiguration(
                name = "sample-growthbook",
                initialization = InitializationSettings(failFast = false, timeout = INIT_TIMEOUT),
            ),
            GrowthBookFeatureProviderConfiguration(
                clientKey = env("GROWTHBOOK_CLIENT_KEY", "sdk_sample_not_a_real_key"),
                apiHost = env("GROWTHBOOK_API_HOST", "http://127.0.0.1:9"),
                requestTimeout = FETCH_TIMEOUT,
            ),
        )
    runtime.use {
        it.initialize()
        println("new-checkout enabled: ${checkoutEnabled(it.featureToggle)}")
    }
}
