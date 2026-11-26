package io.github.kdanzoff.togglebox.core.application.port

import io.github.kdanzoff.togglebox.core.domain.model.FeatureContext
import io.github.kdanzoff.togglebox.core.domain.model.FeatureKey
import io.github.kdanzoff.togglebox.core.domain.value.FeatureValue

/**
 * Secondary (driven) port implemented by adapters (e.g. the OpenFeature module).
 *
 * Adapters translate vendor errors into [EvaluationResult]s: on any failure the result's `value` is the supplied
 * default, `reason` is [EvaluationReason.ERROR] or [EvaluationReason.DEFAULTED] and `errorCode` is set when known.
 * Adapters may throw [io.github.kdanzoff.togglebox.core.domain.exception.FeatureProviderException] for
 * unrecoverable provider failures; the evaluation service maps it to the default.
 * The `context` is already the merged (default + invocation) context.
 */
public interface FeatureEvaluationPort {
    /** Evaluates a boolean flag. */
    public fun evaluateBoolean(
        key: FeatureKey,
        defaultValue: Boolean,
        context: FeatureContext,
    ): EvaluationResult<Boolean>

    /** Evaluates a string flag. */
    public fun evaluateString(
        key: FeatureKey,
        defaultValue: String,
        context: FeatureContext,
    ): EvaluationResult<String>

    /** Evaluates an integer flag. */
    public fun evaluateInt(
        key: FeatureKey,
        defaultValue: Int,
        context: FeatureContext,
    ): EvaluationResult<Int>

    /** Evaluates a long flag. */
    public fun evaluateLong(
        key: FeatureKey,
        defaultValue: Long,
        context: FeatureContext,
    ): EvaluationResult<Long>

    /** Evaluates a double flag. */
    public fun evaluateDouble(
        key: FeatureKey,
        defaultValue: Double,
        context: FeatureContext,
    ): EvaluationResult<Double>

    /** Evaluates a structured flag. */
    public fun evaluateObject(
        key: FeatureKey,
        defaultValue: FeatureValue,
        context: FeatureContext,
    ): EvaluationResult<FeatureValue>
}

/**
 * Outcome of one evaluation. [value] is already the caller default when evaluation failed.
 * [errorMessage] must never contain context values.
 */
public data class EvaluationResult<T>(
    val value: T,
    val reason: EvaluationReason,
    val errorCode: EvaluationErrorCode? = null,
    val errorMessage: String? = null,
)

/** Why a value was returned. */
public enum class EvaluationReason {
    /** Provider resolved the flag. */
    RESOLVED,

    /** The caller default was returned without an error. */
    DEFAULTED,

    /** Evaluation failed; the caller default was returned. */
    ERROR,
}

/** Library-level error codes; adapters translate vendor errors to these. */
public enum class EvaluationErrorCode {
    FLAG_NOT_FOUND,
    TYPE_MISMATCH,
    PARSE_ERROR,
    TARGETING_KEY_MISSING,
    PROVIDER_NOT_READY,
    GENERAL,
}
