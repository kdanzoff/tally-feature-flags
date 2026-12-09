package io.github.kdanzoff.tally.provider.growthbook.contract

import com.google.gson.GsonBuilder
import io.github.kdanzoff.tally.core.FeatureToggleConfiguration
import io.github.kdanzoff.tally.core.FeatureToggleRuntime
import io.github.kdanzoff.tally.openfeature.OpenFeatureToggleRuntimeFactory
import io.github.kdanzoff.tally.openfeature.contract.ContractBackend
import io.github.kdanzoff.tally.openfeature.contract.ContractFlags
import io.github.kdanzoff.tally.openfeature.contract.Deviation
import io.github.kdanzoff.tally.openfeature.contract.FeatureProviderContract
import io.github.kdanzoff.tally.provider.growthbook.FeatureServer
import io.github.kdanzoff.tally.provider.growthbook.GrowthBookFeatureProviderConfiguration
import io.github.kdanzoff.tally.provider.growthbook.GrowthBookFeatureProviderFactory
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap

/**
 * Runs the shared provider contract suite against the real GrowthBook SDK talking to a loopback "CDN".
 *
 * How the [ContractFlags] keys are encoded in the GrowthBook features payload (see [featuresPayload]):
 * - `contract-enabled`, `contract-color`, `contract-limit`, `contract-ratio`: feature with only a `defaultValue` (boolean, string,
 *   whole number, fractional number). The SDK returns every number as a `Double`; the provider converts.
 * - `contract-payload`: feature whose `defaultValue` is the JSON object of [ContractFlags.payload].
 * - `contract-plan`: `defaultValue` = `planFallback` plus one rule per plan `{"condition":{"plan":"<plan>"},"force":"<value>"}`.
 *   The condition is evaluated on the per-call user attribute `plan`; the targeting key (attribute `id`) never matters.
 * - `contract-missing`: not present in the payload at all.
 *
 * Declared deviations: none. An unreachable endpoint makes `initialize` fail (no [Deviation.TRANSPORT_FAILURE_AS_FLAG_NOT_FOUND]) and
 * numbers are plain JSON numbers (no [Deviation.NUMBER_ONLY_FROM_VARIANT]).
 */
class GrowthBookContractTest : FeatureProviderContract() {
    private val servers = ConcurrentHashMap<ContractBackend, FeatureServer>()
    private val gson = GsonBuilder().serializeNulls().create()

    override val deviations: Set<Deviation> get() = emptySet()

    private class Backend(
        private val server: FeatureServer,
    ) : ContractBackend {
        override fun close() = server.close()
    }

    override fun startBackend(flags: ContractFlags): ContractBackend {
        val server = FeatureServer(featuresPayload(flags))
        return Backend(server).also { servers[it] = server }
    }

    private fun featuresPayload(flags: ContractFlags): String {
        val features =
            mapOf(
                ContractFlags.KEY_ENABLED to mapOf("defaultValue" to flags.enabled),
                ContractFlags.KEY_COLOR to mapOf("defaultValue" to flags.color),
                ContractFlags.KEY_LIMIT to mapOf("defaultValue" to flags.limit),
                ContractFlags.KEY_RATIO to mapOf("defaultValue" to flags.ratio),
                ContractFlags.KEY_PAYLOAD to mapOf("defaultValue" to flags.payload),
                ContractFlags.KEY_PLAN to
                    mapOf(
                        "defaultValue" to flags.planFallback,
                        "rules" to
                            flags.planValues.map { (plan, value) ->
                                mapOf("condition" to mapOf(ContractFlags.ATTRIBUTE_PLAN to plan), "force" to value)
                            },
                    ),
            )
        return gson.toJson(mapOf("status" to 200, "features" to features))
    }

    private fun runtime(
        configuration: GrowthBookFeatureProviderConfiguration,
        failFast: Boolean,
    ): FeatureToggleRuntime =
        OpenFeatureToggleRuntimeFactory
            .builder()
            .register(GrowthBookFeatureProviderFactory())
            .build()
            .create(
                FeatureToggleConfiguration
                    .builder("contract")
                    .failFast(failFast)
                    .initializationTimeout(Duration.ofSeconds(5))
                    .build(),
                configuration,
            )

    override fun newRuntime(backend: ContractBackend): FeatureToggleRuntime {
        val server = servers.getValue(backend)
        return runtime(
            GrowthBookFeatureProviderConfiguration
                .builder(
                    server.key,
                ).apiHost(server.apiHost)
                .requestTimeout(Duration.ofSeconds(4))
                .build(),
            failFast = true,
        )
    }

    override fun newUnreachableRuntime(failFast: Boolean): FeatureToggleRuntime {
        val dead = FeatureServer("{}").also { it.close() }
        return runtime(
            GrowthBookFeatureProviderConfiguration
                .builder(dead.key)
                .apiHost(dead.apiHost)
                .requestTimeout(Duration.ofSeconds(2))
                .build(),
            failFast,
        )
    }
}
