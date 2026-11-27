package io.github.kdanzoff.tally.openfeature.adapter

import dev.openfeature.sdk.Client
import dev.openfeature.sdk.ErrorCode
import dev.openfeature.sdk.FlagEvaluationDetails
import dev.openfeature.sdk.Reason
import dev.openfeature.sdk.exceptions.OpenFeatureError
import io.github.kdanzoff.tally.core.application.spi.EvaluationErrorCode
import io.github.kdanzoff.tally.core.application.spi.EvaluationReason
import io.github.kdanzoff.tally.core.application.spi.EvaluationRequest
import io.github.kdanzoff.tally.core.application.spi.EvaluationResult
import io.github.kdanzoff.tally.core.application.spi.FeatureEvaluation
import io.github.kdanzoff.tally.core.application.spi.FeatureType
import io.github.kdanzoff.tally.core.domain.exception.FeatureProviderException
import io.github.kdanzoff.tally.core.domain.model.FeatureContext
import io.github.kdanzoff.tally.core.domain.model.FeatureKey
import io.github.kdanzoff.tally.core.domain.value.FeatureValue
import io.github.kdanzoff.tally.openfeature.mapper.ContextMapper
import io.github.kdanzoff.tally.openfeature.mapper.ValueMapper
import kotlin.math.abs
import kotlin.math.round

/**
 * [FeatureEvaluation] on top of an OpenFeature [Client], always using the `*Details` methods.
 *
 * The [FeatureContext] is passed as the invocation context only; the client and global contexts are never touched.
 * OpenFeature already converts provider exceptions into error details, so nothing is blanket-caught: only an
 * [OpenFeatureError] that escapes the SDK is translated into a [FeatureProviderException] (cause preserved).
 * Error messages never contain context values or provider-supplied text.
 *
 * `Long` is evaluated through a double evaluation and converted exactly (integral and `|v| <= 2^53`), otherwise the
 * caller default is returned with [EvaluationErrorCode.TYPE_MISMATCH].
 */
public class OpenFeatureEvaluationAdapter(
    private val client: Client,
) : FeatureEvaluation {
    @Suppress("UNCHECKED_CAST") // each branch returns EvaluationResult<X> for exactly the X that request.type names
    override fun <T : Any> evaluate(request: EvaluationRequest<T>): EvaluationResult<T> {
        val key = request.key
        val default = request.defaultValue
        val context = request.context
        val result: EvaluationResult<*> =
            when (request.type) {
                FeatureType.BooleanType -> bool(key, default as Boolean, context)
                FeatureType.StringType -> string(key, default as String, context)
                FeatureType.IntType -> int(key, default as Int, context)
                FeatureType.LongType -> long(key, default as Long, context)
                FeatureType.DoubleType -> double(key, default as Double, context)
                FeatureType.ObjectType -> obj(key, default as FeatureValue, context)
            }
        return result as EvaluationResult<T>
    }

    private fun bool(
        key: FeatureKey,
        defaultValue: Boolean,
        context: FeatureContext,
    ): EvaluationResult<Boolean> =
        evaluate(key, defaultValue) { client.getBooleanDetails(key.value, defaultValue, ContextMapper.toOpenFeature(context)) }

    private fun string(
        key: FeatureKey,
        defaultValue: String,
        context: FeatureContext,
    ): EvaluationResult<String> =
        evaluate(key, defaultValue) { client.getStringDetails(key.value, defaultValue, ContextMapper.toOpenFeature(context)) }

    private fun int(
        key: FeatureKey,
        defaultValue: Int,
        context: FeatureContext,
    ): EvaluationResult<Int> =
        evaluate(key, defaultValue) { client.getIntegerDetails(key.value, defaultValue, ContextMapper.toOpenFeature(context)) }

    private fun long(
        key: FeatureKey,
        defaultValue: Long,
        context: FeatureContext,
    ): EvaluationResult<Long> {
        val result =
            evaluate(key, defaultValue.toDouble()) {
                client.getDoubleDetails(key.value, defaultValue.toDouble(), ContextMapper.toOpenFeature(context))
            }
        if (result.reason == EvaluationReason.ERROR) {
            return EvaluationResult(defaultValue, result.reason, result.errorCode, result.errorMessage)
        }
        val v = result.value
        return if (v == round(v) && abs(v) <= MAX_SAFE_LONG) {
            EvaluationResult(v.toLong(), result.reason)
        } else {
            failure(key, defaultValue, EvaluationErrorCode.TYPE_MISMATCH)
        }
    }

    private fun double(
        key: FeatureKey,
        defaultValue: Double,
        context: FeatureContext,
    ): EvaluationResult<Double> =
        evaluate(key, defaultValue) { client.getDoubleDetails(key.value, defaultValue, ContextMapper.toOpenFeature(context)) }

    private fun obj(
        key: FeatureKey,
        defaultValue: FeatureValue,
        context: FeatureContext,
    ): EvaluationResult<FeatureValue> {
        val of =
            evaluate(key, ValueMapper.toOpenFeature(defaultValue)) {
                client.getObjectDetails(key.value, ValueMapper.toOpenFeature(defaultValue), ContextMapper.toOpenFeature(context))
            }
        return if (of.reason == EvaluationReason.ERROR) {
            EvaluationResult(defaultValue, of.reason, of.errorCode, of.errorMessage)
        } else {
            EvaluationResult(ValueMapper.toFeatureValue(of.value), of.reason)
        }
    }

    private inline fun <T : Any> evaluate(
        key: FeatureKey,
        defaultValue: T,
        call: () -> FlagEvaluationDetails<T>,
    ): EvaluationResult<T> {
        val details =
            try {
                call()
            } catch (e: OpenFeatureError) {
                throw FeatureProviderException("OpenFeature evaluation of '${key.value}' failed", e)
            }
        val code = details.errorCode
        val value: T? = details.value
        return when {
            code != null -> failure(key, defaultValue, map(code))
            value == null -> failure(key, defaultValue, EvaluationErrorCode.GENERAL)
            details.reason == Reason.ERROR.name -> failure(key, defaultValue, EvaluationErrorCode.GENERAL)
            details.reason == Reason.DEFAULT.name -> EvaluationResult(value, EvaluationReason.DEFAULTED)
            else -> EvaluationResult(value, EvaluationReason.RESOLVED)
        }
    }

    private fun <T> failure(
        key: FeatureKey,
        defaultValue: T,
        code: EvaluationErrorCode,
    ): EvaluationResult<T> = EvaluationResult(defaultValue, EvaluationReason.ERROR, code, "Evaluation of '${key.value}' failed: $code")

    private companion object {
        const val MAX_SAFE_LONG: Double = 9_007_199_254_740_992.0

        fun map(code: ErrorCode): EvaluationErrorCode =
            when (code) {
                ErrorCode.FLAG_NOT_FOUND -> EvaluationErrorCode.FLAG_NOT_FOUND
                ErrorCode.TYPE_MISMATCH -> EvaluationErrorCode.TYPE_MISMATCH
                ErrorCode.PARSE_ERROR -> EvaluationErrorCode.PARSE_ERROR
                ErrorCode.TARGETING_KEY_MISSING -> EvaluationErrorCode.TARGETING_KEY_MISSING
                ErrorCode.PROVIDER_NOT_READY -> EvaluationErrorCode.PROVIDER_NOT_READY
                ErrorCode.PROVIDER_FATAL, ErrorCode.INVALID_CONTEXT, ErrorCode.GENERAL -> EvaluationErrorCode.GENERAL
            }
    }
}
