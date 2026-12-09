package io.github.kdanzoff.tally.core

/**
 * An explicitly managed unit owning one provider and its resources, exposing a [FeatureToggle].
 *
 * Lifecycle: `CREATED -> INITIALIZING -> READY -> CLOSING -> CLOSED` (see [RuntimeState]).
 * [initialize] is explicit and deterministic; [close] is idempotent and thread-safe, and releases only resources
 * owned by this runtime (never a global shutdown).
 */
public interface FeatureToggleRuntime : AutoCloseable {
    /** The evaluation entry point. Outside [RuntimeState.READY] it returns caller defaults. */
    public val featureToggle: FeatureToggle

    /** Current lifecycle state. */
    public val state: RuntimeState

    /**
     * Whether evaluations can currently reach the provider. With `failFast = false` a runtime whose initialization failed is
     * [RuntimeState.READY] but [RuntimeHealth.DEGRADED]: every evaluation returns the caller default.
     */
    public val health: RuntimeHealth

    /**
     * Initializes the runtime. A second call while READY is a no-op.
     *
     * @throws FeatureToggleInitializationException if start-up fails;
     *   the runtime then releases its resources and ends up CLOSED.
     * @throws FeatureToggleStateException if CLOSING or CLOSED.
     */
    public fun initialize()

    /** Idempotent, thread-safe close. */
    override fun close()
}

/** Lifecycle states of a [FeatureToggleRuntime]. */
public enum class RuntimeState {
    /** Constructed, not initialized. */
    CREATED,

    /** [FeatureToggleRuntime.initialize] is running. */
    INITIALIZING,

    /** Evaluating. */
    READY,

    /** [FeatureToggleRuntime.close] is releasing resources. */
    CLOSING,

    /** Terminal. */
    CLOSED,
}

/** Whether a [FeatureToggleRuntime] is actually serving provider values. */
public enum class RuntimeHealth {
    /** READY and initialized successfully: evaluations reach the provider. */
    UP,

    /** READY, but initialization failed (`failFast = false`): evaluations return the caller defaults. */
    DEGRADED,

    /** Not READY (created, initializing, closing or closed): evaluations return the caller defaults. */
    DOWN,
}
