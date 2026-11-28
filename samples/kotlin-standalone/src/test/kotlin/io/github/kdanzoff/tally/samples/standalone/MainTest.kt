package io.github.kdanzoff.tally.samples.standalone

import io.github.kdanzoff.tally.core.FeatureToggleConfiguration
import io.github.kdanzoff.tally.core.RuntimeState
import io.github.kdanzoff.tally.openfeature.OpenFeatureToggleRuntimeFactory
import io.github.kdanzoff.tally.provider.posthog.PostHogFeatureProviderConfiguration
import io.github.kdanzoff.tally.provider.posthog.PostHogFeatureProviderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class MainTest {
    @Test
    fun `unreachable host returns the caller default and the runtime closes`() {
        val runtime =
            OpenFeatureToggleRuntimeFactory
                .builder()
                .register(PostHogFeatureProviderFactory())
                .build()
                .create(
                    FeatureToggleConfiguration(name = "sample-standalone-test"),
                    PostHogFeatureProviderConfiguration(projectApiKey = "phc_test_not_real", host = "http://127.0.0.1:9"),
                )
        runtime.initialize()
        assertFalse(checkoutEnabled(runtime.featureToggle))
        runtime.close()
        assertEquals(RuntimeState.CLOSED, runtime.state)
    }
}
