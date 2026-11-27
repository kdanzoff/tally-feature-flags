package io.github.kdanzoff.tally.core.application.spi

import io.github.kdanzoff.tally.core.domain.model.FeatureContext
import io.github.kdanzoff.tally.core.domain.model.FeatureKey
import io.github.kdanzoff.tally.core.domain.value.FeatureValue
import kotlin.reflect.KClass

/**
 * Secondary (driven) interface implemented by adapters (e.g. the OpenFeature module).
 *
 * Adapters translate vendor errors into [EvaluationResult]s: on any failure the result's `value` is the supplied
 * default, `reason` is [EvaluationReason.ERROR] or [EvaluationReason.DEFAULTED] and `errorCode` is set when known.
 * Adapters may throw [io.github.kdanzoff.tally.core.domain.exception.FeatureProviderException] for
 * unrecoverable provider failures; the evaluation service maps it to the default.
 * The `context` is already the merged (default + invocation) context.
 */
public interface FeatureEvaluation {
    /**
     * Evaluates one flag of the type given by [EvaluationRequest.type]. On failure the result's `value` is
     * [EvaluationRequest.defaultValue] (see the class documentation).
     */
    public fun <T : Any> evaluate(request: EvaluationRequest<T>): EvaluationResult<T>
}

/**
 * Evaluates a flag whose type is taken from the reified [T] (`Boolean`, `String`, `Int`, `Long`, `Double` or
 * [FeatureValue]). [T] is inferred from [defaultValue], so pass an explicit type argument for structured flags:
 * `evaluate<FeatureValue>(key, FeatureValue.NullValue, context)`.
 *
 * @throws IllegalArgumentException if [T] is not a supported flag type
 */
public inline fun <reified T : Any> FeatureEvaluation.evaluate(
    key: FeatureKey,
    defaultValue: T,
    context: FeatureContext,
): EvaluationResult<T> = evaluate(EvaluationRequest(key, defaultValue, context, FeatureType.forClass(T::class)))

/**
 * One evaluation request: the flag [key], the caller [defaultValue] (authoritative on failure), the merged [context]
 * and the expected value [type].
 */
public data class EvaluationRequest<T : Any>(
    val key: FeatureKey,
    val defaultValue: T,
    val context: FeatureContext,
    val type: FeatureType<T>,
)

/** The closed set of flag value types an evaluation can request; [T] is the Kotlin type of the value. */
public sealed class FeatureType<T : Any> {
    /** `Boolean` flags. */
    public object BooleanType : FeatureType<Boolean>()

    /** `String` flags. */
    public object StringType : FeatureType<String>()

    /** `Int` flags. */
    public object IntType : FeatureType<Int>()

    /** `Long` flags. */
    public object LongType : FeatureType<Long>()

    /** `Double` flags. */
    public object DoubleType : FeatureType<Double>()

    /** Structured flags ([FeatureValue]). */
    public object ObjectType : FeatureType<FeatureValue>()

    public companion object {
        /**
         * Returns the [FeatureType] for [kClass].
         *
         * @throws IllegalArgumentException if [kClass] is not `Boolean`, `String`, `Int`, `Long`, `Double` or [FeatureValue]
         */
        @Suppress("UNCHECKED_CAST") // each branch returns the singleton whose type argument is exactly [kClass]
        public fun <T : Any> forClass(kClass: KClass<T>): FeatureType<T> =
            when (kClass) {
                Boolean::class -> BooleanType
                String::class -> StringType
                Int::class -> IntType
                Long::class -> LongType
                Double::class -> DoubleType
                FeatureValue::class -> ObjectType
                else -> throw IllegalArgumentException("Unsupported feature type: ${kClass.qualifiedName ?: kClass}")
            } as FeatureType<T>
    }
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
