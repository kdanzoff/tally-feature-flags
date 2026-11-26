package io.github.kdanzoff.tally.spring.boot4

import io.github.kdanzoff.tally.openfeature.configuration.FeatureToggleRuntimeFactory

/**
 * Registers one provider factory on the runtime factory builder. The auto-configuration collects every such bean, which is how
 * the selected provider's factory reaches the `FeatureToggleRuntimeFactory` without the auto-configuration referencing provider
 * classes outside the guarded provider configurations. Applications may contribute their own registrations.
 */
public fun interface TallyProviderRegistration {
    /** Returns [builder] with this registration's factory added. */
    public fun register(builder: FeatureToggleRuntimeFactory.Builder): FeatureToggleRuntimeFactory.Builder
}
