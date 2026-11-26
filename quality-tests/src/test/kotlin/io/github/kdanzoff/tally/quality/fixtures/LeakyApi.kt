package io.github.kdanzoff.tally.quality.fixtures

import dev.openfeature.sdk.Client
import dev.openfeature.sdk.FeatureProvider
import dev.openfeature.sdk.OpenFeatureAPI

/**
 * Deliberately rule-breaking classes. They are NOT part of any module: the architecture tests feed them to the same rule
 * implementations the real checks use and assert that every rule reports a violation (proof that each rule can fail).
 */
class LeakyApi {
    /** Exposes an infrastructure (OpenFeature) type in a public signature. */
    fun client(): Client = OpenFeatureAPI.getInstance().getClient()

    fun accept(provider: FeatureProvider) = provider.metadata

    /** Global shutdown. */
    fun stop() = OpenFeatureAPI.getInstance().shutdown()

    /** Sets the default provider (no domain). */
    fun bind(provider: FeatureProvider) = OpenFeatureAPI.getInstance().setProvider(provider)

    /** Sets the global evaluation context. */
    fun globalContext() = OpenFeatureAPI.getInstance().setEvaluationContext(dev.openfeature.sdk.ImmutableContext())

    companion object {
        /** Mutable static state. */
        var counter: Int = 0

        /** Static final but mutable container. */
        val cache: HashMap<String, String> = HashMap()
    }
}
