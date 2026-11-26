package io.github.kdanzoff.tally.provider.posthog.configuration

import io.github.kdanzoff.tally.core.application.api.RuntimeState
import io.github.kdanzoff.tally.core.configuration.FeatureToggleConfiguration
import io.github.kdanzoff.tally.core.domain.exception.FeatureToggleInitializationException
import io.github.kdanzoff.tally.core.domain.model.FeatureKey
import io.github.kdanzoff.tally.openfeature.adapter.OpenFeatureManagedProvider
import io.github.kdanzoff.tally.openfeature.configuration.FeatureToggleRuntimeFactory
import io.github.kdanzoff.tally.openfeature.contract.ContractFlags
import io.github.kdanzoff.tally.provider.posthog.MockPostHogServer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class PostHogProviderFactoryTest {
    @Test
    fun `creates an OpenFeature managed provider with the posthog id and closes idempotently`() {
        MockPostHogServer().use { server ->
            val managed = PostHogProviderFactory().create(PostHogProviderConfiguration("phc_x", server.host))
            assertTrue(managed is OpenFeatureManagedProvider)
            assertEquals("posthog", managed.providerId)
            managed.close()
            managed.close()
        }
    }

    @Test
    fun `is usable through the explicit-registration runtime factory`() {
        MockPostHogServer(ContractFlags(color = "teal")).use { server ->
            val factory = FeatureToggleRuntimeFactory.builder().register(PostHogProviderFactory()).build()
            val runtime =
                factory.create(FeatureToggleConfiguration("posthog-factory"), PostHogProviderConfiguration("phc_x", server.host, "anon"))
            assertEquals(RuntimeState.CREATED, runtime.state)
            runtime.initialize()
            assertEquals("teal", runtime.featureToggle.getString(FeatureKey(ContractFlags.KEY_COLOR), "d"))
            runtime.close()
            assertEquals(RuntimeState.CLOSED, runtime.state)
        }
    }

    @Test
    fun `unregistered configuration type is rejected by the runtime factory`() {
        val factory = FeatureToggleRuntimeFactory.builder().register(PostHogProviderFactory()).build()
        assertFailsWith<FeatureToggleInitializationException> {
            factory.create(
                FeatureToggleConfiguration("x"),
                object : io.github.kdanzoff.tally.core.application.port.ProviderConfiguration {},
            )
        }
    }
}
