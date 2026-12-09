package io.github.kdanzoff.tally.openfeature.contract

/**
 * Documented, vendor-specific deviations a provider test declares in its harness. A deviation changes what the contract
 * suite expects; it never removes an assertion silently. Every deviation must also be documented in `docs/poc/` and in
 * the provider's KDoc.
 */
public enum class Deviation {
    /**
     * Numbers can only be read from variant keys (PostHog). Informational: the backend encodes numbers, the suite still
     * asserts the numeric values.
     */
    NUMBER_ONLY_FROM_VARIANT,

    /**
     * An unreachable backend does not fail initialization and is reported as a missing flag (PostHog). With this
     * deviation `newUnreachableRuntime(failFast = true).initialize()` must succeed and evaluate to the caller defaults;
     * without it, initialize must throw `FeatureToggleInitializationException` and leave the runtime CLOSED.
     */
    TRANSPORT_FAILURE_AS_FLAG_NOT_FOUND,
}
