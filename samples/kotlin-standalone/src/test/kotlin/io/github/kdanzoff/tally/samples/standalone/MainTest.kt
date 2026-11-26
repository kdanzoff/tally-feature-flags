package io.github.kdanzoff.tally.samples.standalone

import io.github.kdanzoff.tally.core.application.api.RuntimeState
import io.github.kdanzoff.tally.core.configuration.FeatureToggleConfiguration
import io.github.kdanzoff.tally.openfeature.configuration.FeatureToggleRuntimeFactory
import io.github.kdanzoff.tally.provider.posthog.configuration.PostHogProviderConfiguration
import io.github.kdanzoff.tally.provider.posthog.configuration.PostHogProviderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class MainTest {
    @Test
    fun `unreachable host returns the caller default and the runtime closes`() {
        val runtime =
            FeatureToggleRuntimeFactory
                .builder()
                .register(PostHogProviderFactory())
                .build()
                .create(
                    FeatureToggleConfiguration(domain = "sample-standalone-test"),
                    PostHogProviderConfiguration(projectApiKey = "phc_test_not_real", host = "http://127.0.0.1:9"),
                )
        runtime.initialize()
        assertFalse(checkoutEnabled(runtime.featureToggle))
        runtime.close()
        assertEquals(RuntimeState.CLOSED, runtime.state)
    }
}
