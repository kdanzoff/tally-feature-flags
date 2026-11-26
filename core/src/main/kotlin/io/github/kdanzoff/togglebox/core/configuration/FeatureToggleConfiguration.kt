package io.github.kdanzoff.togglebox.core.configuration

import io.github.kdanzoff.togglebox.core.domain.exception.FeatureToggleInitializationException
import io.github.kdanzoff.togglebox.core.domain.model.FeatureContext
import java.time.Duration

/**
 * Provider-independent runtime configuration (mirrors the `togglebox.*` properties).
 *
 * @property domain unique OpenFeature domain of the runtime: non-blank, at most [MAX_DOMAIN_LENGTH] chars, `[A-Za-z0-9._-]+`.
 * @property defaultContext base context merged under each invocation context.
 * @property initialization start-up behaviour.
 * @throws FeatureToggleInitializationException if the domain is invalid.
 */
public data class FeatureToggleConfiguration(
    val domain: String,
    val defaultContext: FeatureContext = FeatureContext.EMPTY,
    val initialization: InitializationSettings = InitializationSettings(),
) {
    init {
        if (domain.length > MAX_DOMAIN_LENGTH || !DOMAIN_PATTERN.matches(domain)) {
            throw FeatureToggleInitializationException(
                "Domain must be 1..$MAX_DOMAIN_LENGTH characters of [A-Za-z0-9._-]",
            )
        }
    }

    public companion object {
        /** Maximum domain length. */
        public const val MAX_DOMAIN_LENGTH: Int = 128

        private val DOMAIN_PATTERN = Regex("[A-Za-z0-9._-]+")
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
