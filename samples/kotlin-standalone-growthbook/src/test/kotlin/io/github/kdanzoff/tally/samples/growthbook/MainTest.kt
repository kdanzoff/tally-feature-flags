package io.github.kdanzoff.tally.samples.growthbook

import io.github.kdanzoff.tally.core.FeatureToggleConfiguration
import io.github.kdanzoff.tally.core.InitializationSettings
import io.github.kdanzoff.tally.core.RuntimeState
import io.github.kdanzoff.tally.openfeature.OpenFeatureToggleRuntimeFactory
import io.github.kdanzoff.tally.provider.growthbook.GrowthBookFeatureProviderConfiguration
import io.github.kdanzoff.tally.provider.growthbook.GrowthBookFeatureProviderFactory
import java.time.Duration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class MainTest {
    @Test
    fun `unreachable host returns the caller default and the runtime closes`() {
        val runtime =
            OpenFeatureToggleRuntimeFactory
                .builder()
                .register(GrowthBookFeatureProviderFactory())
                .build()
                .create(
                    FeatureToggleConfiguration(
                        name = "sample-growthbook-test",
                        initialization = InitializationSettings(failFast = false, timeout = Duration.ofSeconds(5)),
                    ),
                    GrowthBookFeatureProviderConfiguration(
                        clientKey = "sdk_test_not_real",
                        apiHost = "http://127.0.0.1:9",
                        requestTimeout = Duration.ofSeconds(2),
                    ),
                )
        runtime.initialize()
        assertFalse(checkoutEnabled(runtime.featureToggle))
        runtime.close()
        assertEquals(RuntimeState.CLOSED, runtime.state)
    }
}
