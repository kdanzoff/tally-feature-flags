package io.github.kdanzoff.tally.provider.posthog.contract

import io.github.kdanzoff.tally.core.application.api.FeatureToggleRuntime
import io.github.kdanzoff.tally.core.configuration.FeatureToggleConfiguration
import io.github.kdanzoff.tally.core.configuration.InitializationSettings
import io.github.kdanzoff.tally.core.domain.model.FeatureContext
import io.github.kdanzoff.tally.openfeature.configuration.FeatureToggleRuntimeFactory
import io.github.kdanzoff.tally.openfeature.contract.ContractBackend
import io.github.kdanzoff.tally.openfeature.contract.ContractFlags
import io.github.kdanzoff.tally.openfeature.contract.Deviation
import io.github.kdanzoff.tally.openfeature.contract.FeatureToggleProviderContract
import io.github.kdanzoff.tally.provider.posthog.MockPostHogServer
import io.github.kdanzoff.tally.provider.posthog.configuration.PostHogProviderConfiguration
import io.github.kdanzoff.tally.provider.posthog.configuration.PostHogProviderFactory
import java.net.ServerSocket
import java.time.Duration

/**
 * Shared provider contract against the real PostHog provider and a mock PostHog server (see [MockPostHogServer] for how each
 * ContractFlags key is encoded). Deviations are declared, not hidden: numbers only exist as variant keys, and an unreachable
 * PostHog host does not fail initialization (the SDK reports a missing flag and the caller default is returned).
 */
class PostHogContractTest : FeatureToggleProviderContract() {
    override val deviations = setOf(Deviation.NUMBER_ONLY_FROM_VARIANT, Deviation.TRANSPORT_FAILURE_AS_FLAG_NOT_FOUND)

    private val factory = FeatureToggleRuntimeFactory.builder().register(PostHogProviderFactory()).build()

    override fun startBackend(flags: ContractFlags): ContractBackend = MockPostHogServer(flags)

    private fun runtime(
        host: String,
        failFast: Boolean,
    ): FeatureToggleRuntime =
        factory.create(
            FeatureToggleConfiguration("contract-posthog", FeatureContext.EMPTY, InitializationSettings(failFast, Duration.ofSeconds(5))),
            PostHogProviderConfiguration(projectApiKey = "phc_contract", host = host, defaultDistinctId = "anonymous"),
        )

    override fun newRuntime(backend: ContractBackend): FeatureToggleRuntime = runtime((backend as MockPostHogServer).host, failFast = true)

    override fun newUnreachableRuntime(failFast: Boolean): FeatureToggleRuntime {
        val closedPort = ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress()).use { it.localPort }
        return runtime("http://127.0.0.1:$closedPort", failFast)
    }
}
