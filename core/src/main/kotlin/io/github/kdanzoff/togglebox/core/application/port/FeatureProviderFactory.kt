package io.github.kdanzoff.togglebox.core.application.port

/**
 * Lets the composition layer select one provider implementation. Provider-specific configuration and
 * implementation live in the provider modules; no vendor type may appear in these contracts.
 */
public interface FeatureProviderFactory<C : ProviderConfiguration> {
    /** Creates a provider owning its own resources. */
    public fun create(configuration: C): ManagedFeatureProvider
}

/** Marker for provider-specific configuration objects. */
public interface ProviderConfiguration

/**
 * A provider with a closable lifecycle. The actual OpenFeature provider object lives in the openfeature module's own
 * subtype of this interface, never in core.
 */
public interface ManagedFeatureProvider : AutoCloseable {
    /** Stable identifier, e.g. `growthbook` or `posthog`. */
    public val providerId: String

    /** Releases this provider's resources. Must be idempotent. */
    override fun close()
}
