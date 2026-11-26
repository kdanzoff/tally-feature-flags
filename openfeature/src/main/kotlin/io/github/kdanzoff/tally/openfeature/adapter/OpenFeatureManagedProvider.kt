package io.github.kdanzoff.tally.openfeature.adapter

import dev.openfeature.sdk.FeatureProvider
import io.github.kdanzoff.tally.core.application.port.ManagedFeatureProvider

/**
 * A [ManagedFeatureProvider] that exposes the OpenFeature [FeatureProvider] it owns. This is the one intentional
 * "advanced integration" type where an OpenFeature type is part of the contract; provider modules implement it.
 *
 * Contract: [featureProvider] is bound to exactly one runtime. [close] releases the vendor resources (for example the
 * vendor client) that OpenFeature's `shutdown()` does not release, and must be idempotent.
 */
public interface OpenFeatureManagedProvider : ManagedFeatureProvider {
    /** The OpenFeature provider to bind to the runtime's domain. */
    public val featureProvider: FeatureProvider
}
