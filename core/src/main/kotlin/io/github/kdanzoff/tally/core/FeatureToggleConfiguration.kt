package io.github.kdanzoff.tally.core

import org.slf4j.LoggerFactory
import java.time.Duration

/**
 * Provider-independent runtime configuration (mirrors the `tally.*` properties).
 *
 * @property name unique name of the runtime (used to derive its OpenFeature domain): non-blank, at most [MAX_NAME_LENGTH]
 *   chars, `[A-Za-z0-9._-]+`.
 * @property defaultContext base context merged under each invocation context.
 * @property initialization start-up behaviour.
 * @property evaluation per-evaluation behaviour (optional timeout).
 * @throws FeatureToggleInitializationException if the name is invalid.
 */
public data class FeatureToggleConfiguration(
    val name: String,
    val defaultContext: FeatureContext = FeatureContext.EMPTY,
    val initialization: InitializationSettings = InitializationSettings(),
    val evaluation: EvaluationSettings = EvaluationSettings(),
) {
    init {
        if (name.length > MAX_NAME_LENGTH || !NAME_PATTERN.matches(name)) {
            // The rule that failed, never the offending value.
            logger.debug("Rejected configuration: name must be 1..{} characters of [A-Za-z0-9._-]", MAX_NAME_LENGTH)
            throw FeatureToggleInitializationException(
                "Name must be 1..$MAX_NAME_LENGTH characters of [A-Za-z0-9._-]",
            )
        }
        logger.debug(
            "Feature toggle configuration '{}' built (failFast={}, initialization timeout={}, default context {})",
            name,
            initialization.failFast,
            initialization.timeout,
            if (defaultContext == FeatureContext.EMPTY) "empty" else "set",
        )
    }

    public companion object {
        private val logger = LoggerFactory.getLogger(FeatureToggleConfiguration::class.java)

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
            LoggerFactory.getLogger(InitializationSettings::class.java).debug("Rejected initialization settings: timeout must be positive")
            throw FeatureToggleInitializationException("Initialization timeout must be positive")
        }
    }

    public companion object {
        private const val DEFAULT_TIMEOUT_SECONDS: Long = 10
    }
}

/**
 * Per-evaluation behaviour.
 *
 * @property timeout maximum time a single evaluation may take before the caller default is returned; `null` (default) means
 *   evaluations are not bounded and run on the caller's thread. Remote-evaluating providers (PostHog) block the caller for the
 *   duration of a network call, so set a timeout when evaluating on a latency-sensitive path. Must be positive when set.
 * @throws FeatureToggleInitializationException if [timeout] is zero or negative.
 */
public data class EvaluationSettings(
    val timeout: Duration? = null,
) {
    init {
        if (timeout != null && (timeout.isZero || timeout.isNegative)) {
            LoggerFactory.getLogger(EvaluationSettings::class.java).debug("Rejected evaluation settings: timeout must be positive")
            throw FeatureToggleInitializationException("Evaluation timeout must be positive")
        }
    }
}
