package io.github.kdanzoff.tally.openfeature.contract

import io.github.kdanzoff.tally.core.application.api.FeatureToggleRuntime
import io.github.kdanzoff.tally.core.configuration.FeatureToggleConfiguration
import io.github.kdanzoff.tally.core.configuration.InitializationSettings
import io.github.kdanzoff.tally.core.domain.model.FeatureContext
import io.github.kdanzoff.tally.openfeature.TestManaged
import io.github.kdanzoff.tally.openfeature.lifecycle.OpenFeatureRuntime
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap

/**
 * Runs the shared provider contract suite against an in-memory test double, so the suite is proven (and its harness API
 * demonstrated) before PostHog and GrowthBook use it.
 */
class InMemoryBackendContractTest : FeatureToggleProviderContract() {
    private val providers = ConcurrentHashMap<ContractBackend, ContractFlagsProvider>()

    private class Backend(
        private val provider: ContractFlagsProvider,
    ) : ContractBackend {
        override fun breakTransport() = provider.broken.set(true)

        override fun close() = Unit
    }

    override fun startBackend(flags: ContractFlags): ContractBackend {
        val provider = ContractFlagsProvider(flags)
        return Backend(provider).also { providers[it] = provider }
    }

    private fun runtime(
        provider: ContractFlagsProvider,
        failFast: Boolean,
    ): FeatureToggleRuntime =
        OpenFeatureRuntime(
            FeatureToggleConfiguration("contract", FeatureContext.EMPTY, InitializationSettings(failFast, Duration.ofSeconds(5))),
            TestManaged(provider),
        )

    override fun newRuntime(backend: ContractBackend): FeatureToggleRuntime = runtime(providers.getValue(backend), failFast = true)

    override fun newUnreachableRuntime(failFast: Boolean): FeatureToggleRuntime =
        runtime(ContractFlagsProvider(ContractFlags(), initFailure = true), failFast)
}
