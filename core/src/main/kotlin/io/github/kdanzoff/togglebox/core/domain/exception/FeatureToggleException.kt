package io.github.kdanzoff.togglebox.core.domain.exception

/**
 * Root of all Togglebox errors. Unchecked; the original technical [cause] is always preserved
 * and never a vendor type exposed through the core API contract.
 */
public open class FeatureToggleException(
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)

/** A [io.github.kdanzoff.togglebox.core.domain.model.FeatureKey] failed validation. */
public class InvalidFeatureKeyException(
    message: String,
) : FeatureToggleException(message)

/**
 * A [io.github.kdanzoff.togglebox.core.domain.model.FeatureContext] failed validation.
 * The message names the offending attribute path, never its value.
 */
public class InvalidFeatureContextException(
    message: String,
) : FeatureToggleException(message)

/** A plain value could not be represented as a [io.github.kdanzoff.togglebox.core.domain.value.FeatureValue]. */
public class UnsupportedFeatureValueException(
    message: String,
) : FeatureToggleException(message)

/** Configuration or start-up failure of a runtime. Fail-fast by default. */
public class FeatureToggleInitializationException(
    message: String,
    cause: Throwable? = null,
) : FeatureToggleException(message, cause)

/** An evaluation provider failed. The evaluation service maps this to the caller-supplied default. */
public class FeatureProviderException(
    message: String,
    cause: Throwable? = null,
) : FeatureToggleException(message, cause)

/** An illegal runtime lifecycle transition or an operation requiring a different lifecycle state. */
public class FeatureToggleStateException(
    message: String,
) : FeatureToggleException(message)
