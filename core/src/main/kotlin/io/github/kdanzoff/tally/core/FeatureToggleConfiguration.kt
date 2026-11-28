package io.github.kdanzoff.tally.core

import java.time.Duration

/**
 * Provider-independent runtime configuration (mirrors the `tally.*` properties).
 *
 * @property name unique name of the runtime (used to derive its OpenFeature domain): non-blank, at most [MAX_NAME_LENGTH]
 *   chars, `[A-Za-z0-9._-]+`.
 * @property defaultContext base context merged under each invocation context.
 * @property initialization start-up behaviour.
 * @throws FeatureToggleInitializationException if the name is invalid.
 */
public data class FeatureToggleConfiguration(
    val name: String,
    val defaultContext: FeatureContext = FeatureContext.EMPTY,
    val initialization: InitializationSettings = InitializationSettings(),
) {
    init {
        if (name.length > MAX_NAME_LENGTH || !NAME_PATTERN.matches(name)) {
            throw FeatureToggleInitializationException(
                "Name must be 1..$MAX_NAME_LENGTH characters of [A-Za-z0-9._-]",
            )
        }
    }

    public companion object {
        /** Maximum name length. */
        public const val MAX_NAME_LENGTH: Int = 128

        private val NAME_PATTERN = Regex("[A-Za-z0-9._-]+")
    }
}

/**
 * Start-up behaviour.
 *
 * @property failFast if `true` (default) a failed initialization throws; configuration failures fail fast by default.
 * @property timeout maximum time to wait for initialization; must be positive.
 * @throws FeatureToggleInitializationException if [timeout] is zero or negative.
 */
public data class InitializationSettings(
    val failFast: Boolean = true,
    val timeout: Duration = Duration.ofSeconds(DEFAULT_TIMEOUT_SECONDS),
) {
    init {
        if (timeout.isZero || timeout.isNegative) {
            throw FeatureToggleInitializationException("Initialization timeout must be positive")
        }
    }

    public companion object {
        private const val DEFAULT_TIMEOUT_SECONDS: Long = 10
    }
}
