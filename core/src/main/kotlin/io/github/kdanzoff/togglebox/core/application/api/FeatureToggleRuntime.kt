package io.github.kdanzoff.togglebox.core.application.api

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
     * Initializes the runtime. A second call while READY is a no-op.
     *
     * @throws io.github.kdanzoff.togglebox.core.domain.exception.FeatureToggleInitializationException if start-up fails;
     *   the runtime then releases its resources and ends up CLOSED.
     * @throws io.github.kdanzoff.togglebox.core.domain.exception.FeatureToggleStateException if CLOSING or CLOSED.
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
