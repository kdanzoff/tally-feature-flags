package io.github.kdanzoff.tally.provider.posthog

import io.github.kdanzoff.tally.core.FeatureKey
import io.github.kdanzoff.tally.core.FeatureToggleConfiguration
import io.github.kdanzoff.tally.core.FeatureToggleInitializationException
import io.github.kdanzoff.tally.core.RuntimeState
import io.github.kdanzoff.tally.core.spi.FeatureProviderConfiguration
import io.github.kdanzoff.tally.openfeature.OpenFeatureToggleRuntimeFactory
import io.github.kdanzoff.tally.openfeature.contract.ContractFlags
import io.github.kdanzoff.tally.openfeature.spi.OpenFeatureManagedProvider
import io.github.kdanzoff.tally.provider.posthog.MockPostHogServer
import io.github.kdanzoff.tally.provider.posthog.PostHogFeatureProviderConfiguration
import io.github.kdanzoff.tally.provider.posthog.PostHogFeatureProviderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class PostHogFeatureProviderFactoryTest {
    @Test
    fun `creates an OpenFeature managed provider with the posthog id and closes idempotently`() {
        MockPostHogServer().use { server ->
            val managed = PostHogFeatureProviderFactory().create(PostHogFeatureProviderConfiguration("phc_x", server.host))
            assertTrue(managed is OpenFeatureManagedProvider)
            assertEquals("posthog", managed.providerId)
            managed.close()
            managed.close()
        }
    }

    @Test
    fun `is usable through the explicit-registration runtime factory`() {
        MockPostHogServer(ContractFlags(color = "teal")).use { server ->
            val factory = OpenFeatureToggleRuntimeFactory.builder().register(PostHogFeatureProviderFactory()).build()
            val runtime =
                factory.create(
                    FeatureToggleConfiguration("posthog-factory"),
                    PostHogFeatureProviderConfiguration
                        .builder("phc_x")
                        .host(server.host)
                        .defaultDistinctId("anon")
                        .build(),
                )
            assertEquals(RuntimeState.CREATED, runtime.state)
            runtime.initialize()
            assertEquals("teal", runtime.featureToggle.getString(FeatureKey(ContractFlags.KEY_COLOR), "d"))
            runtime.close()
            assertEquals(RuntimeState.CLOSED, runtime.state)
        }
    }

    @Test
    fun `unregistered configuration type is rejected by the runtime factory`() {
        val factory = OpenFeatureToggleRuntimeFactory.builder().register(PostHogFeatureProviderFactory()).build()
        assertFailsWith<FeatureToggleInitializationException> {
            factory.create(
                FeatureToggleConfiguration("x"),
                object : FeatureProviderConfiguration {},
            )
        }
    }
}
