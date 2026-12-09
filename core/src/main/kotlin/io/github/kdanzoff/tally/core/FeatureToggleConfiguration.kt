package io.github.kdanzoff.tally.core

import org.slf4j.LoggerFactory
import java.time.Duration

/**
 * Provider-independent runtime configuration (mirrors the `tally.*` properties).
 *
 * A final class, not a data class: new settings can be added without breaking binary compatibility. Create instances with
 * `FeatureToggleConfiguration("name")` for the defaults, or with [builder] / [toBuilder] to change settings.
 *
 * @property name unique name of the runtime (used to derive its OpenFeature domain): non-blank, at most [MAX_NAME_LENGTH]
 *   chars, `[A-Za-z0-9._-]+`.
 * @property defaultContext base context merged under each invocation context.
 * @property initialization start-up behaviour.
 * @property evaluation per-evaluation behaviour (optional timeout).
 * @throws FeatureToggleInitializationException if the name or a setting is invalid.
 */
public class FeatureToggleConfiguration internal constructor(
    public val name: String,
    public val defaultContext: FeatureContext,
    public val initialization: InitializationSettings,
    public val evaluation: EvaluationSettings,
) {
    /** A configuration named [name] with all other settings at their defaults. */
    public constructor(
        name: String,
    ) : this(name, FeatureContext.EMPTY, InitializationSettings(true, InitializationSettings.DEFAULT_TIMEOUT), EvaluationSettings(null))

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

    /** A builder pre-filled with this configuration's values. */
    public fun toBuilder(): Builder =
        Builder(name)
            .defaultContext(defaultContext)
            .failFast(initialization.failFast)
            .initializationTimeout(initialization.timeout)
            .evaluationTimeout(evaluation.timeout)

    override fun equals(other: Any?): Boolean =
        this === other ||
            (
                other is FeatureToggleConfiguration &&
                    name == other.name &&
                    defaultContext == other.defaultContext &&
                    initialization == other.initialization &&
                    evaluation == other.evaluation
            )

    override fun hashCode(): Int = listOf(name, defaultContext, initialization, evaluation).hashCode()

    /** Never prints the default context's content. */
    override fun toString(): String =
        "FeatureToggleConfiguration(name=$name, defaultContext=$defaultContext, initialization=$initialization, evaluation=$evaluation)"

    /** Mutable, single-use-per-thread builder; [build] validates. */
    public class Builder internal constructor(
        private val name: String,
    ) {
        private var defaultContext: FeatureContext = FeatureContext.EMPTY
        private var failFast: Boolean = true
        private var initializationTimeout: Duration = InitializationSettings.DEFAULT_TIMEOUT
        private var evaluationTimeout: Duration? = null

        /** Base context merged under each invocation context. Default: empty. */
        public fun defaultContext(defaultContext: FeatureContext): Builder = apply { this.defaultContext = defaultContext }

        /** Whether a failed initialization throws (default `true`). */
        public fun failFast(failFast: Boolean): Builder = apply { this.failFast = failFast }

        /** Maximum time to wait for initialization; must be positive. Default: 10 seconds. */
        public fun initializationTimeout(timeout: Duration): Builder = apply { this.initializationTimeout = timeout }

        /** Maximum time one evaluation may take; `null` (default) means unbounded. Must be positive when set. */
        public fun evaluationTimeout(timeout: Duration?): Builder = apply { this.evaluationTimeout = timeout }

        /** @throws FeatureToggleInitializationException if the name or a setting is invalid. */
        public fun build(): FeatureToggleConfiguration =
            FeatureToggleConfiguration(
                name,
                defaultContext,
                InitializationSettings(failFast, initializationTimeout),
                EvaluationSettings(evaluationTimeout),
            )
    }

    public companion object {
        private val logger = LoggerFactory.getLogger(FeatureToggleConfiguration::class.java)

        /** Maximum name length. */
        public const val MAX_NAME_LENGTH: Int = 128

        private val NAME_PATTERN = Regex("[A-Za-z0-9._-]+")

        /** Starts a builder for a runtime called [name]. */
        @JvmStatic
        public fun builder(name: String): Builder = Builder(name)
    }
}

/**
 * Start-up behaviour. Read-only; set through [FeatureToggleConfiguration.Builder].
 *
 * @property failFast if `true` (default) a failed initialization throws; configuration failures fail fast by default.
 * @property timeout maximum time to wait for initialization; must be positive.
 */
public class InitializationSettings internal constructor(
    public val failFast: Boolean,
    public val timeout: Duration,
) {
    init {
        if (timeout.isZero || timeout.isNegative) {
            LoggerFactory.getLogger(InitializationSettings::class.java).debug("Rejected initialization settings: timeout must be positive")
            throw FeatureToggleInitializationException("Initialization timeout must be positive")
        }
    }

    override fun equals(other: Any?): Boolean =
        this === other || (other is InitializationSettings && failFast == other.failFast && timeout == other.timeout)

    override fun hashCode(): Int = 31 * failFast.hashCode() + timeout.hashCode()

    override fun toString(): String = "InitializationSettings(failFast=$failFast, timeout=$timeout)"

    internal companion object {
        val DEFAULT_TIMEOUT: Duration = Duration.ofSeconds(10)
    }
}

/**
 * Per-evaluation behaviour. Read-only; set through [FeatureToggleConfiguration.Builder.evaluationTimeout].
 *
 * @property timeout maximum time a single evaluation may take before the caller default is returned; `null` (default) means
 *   evaluations are not bounded and run on the caller's thread. Remote-evaluating providers (PostHog) block the caller for the
 *   duration of a network call, so set a timeout when evaluating on a latency-sensitive path. Must be positive when set.
 */
public class EvaluationSettings internal constructor(
    public val timeout: Duration?,
) {
    init {
        if (timeout != null && (timeout.isZero || timeout.isNegative)) {
            LoggerFactory.getLogger(EvaluationSettings::class.java).debug("Rejected evaluation settings: timeout must be positive")
            throw FeatureToggleInitializationException("Evaluation timeout must be positive")
        }
    }

    override fun equals(other: Any?): Boolean = this === other || (other is EvaluationSettings && timeout == other.timeout)

    override fun hashCode(): Int = timeout.hashCode()

    override fun toString(): String = "EvaluationSettings(timeout=$timeout)"
}
