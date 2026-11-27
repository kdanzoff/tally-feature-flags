package io.github.kdanzoff.tally.core.application

import io.github.kdanzoff.tally.core.application.spi.EvaluationReason
import io.github.kdanzoff.tally.core.application.spi.EvaluationRequest
import io.github.kdanzoff.tally.core.application.spi.EvaluationResult
import io.github.kdanzoff.tally.core.application.spi.FeatureEvaluation
import io.github.kdanzoff.tally.core.application.spi.FeatureType
import io.github.kdanzoff.tally.core.domain.model.FeatureContext
import io.github.kdanzoff.tally.core.domain.model.FeatureKey

/** Hand-written fake: records calls; returns [answer] (default: echoes `defaultValue` * marker) or throws [failure]. */
class FakeFeatureEvaluation : FeatureEvaluation {
    data class Call(
        val method: String,
        val key: FeatureKey,
        val defaultValue: Any?,
        val context: FeatureContext,
    )

    val calls = mutableListOf<Call>()
    var failure: Throwable? = null
    var overrides: Map<String, Any?> = emptyMap()

    @Suppress("UNCHECKED_CAST")
    override fun <T : Any> evaluate(request: EvaluationRequest<T>): EvaluationResult<T> {
        val method =
            when (request.type) {
                FeatureType.BooleanType -> "boolean"
                FeatureType.StringType -> "string"
                FeatureType.IntType -> "int"
                FeatureType.LongType -> "long"
                FeatureType.DoubleType -> "double"
                FeatureType.ObjectType -> "object"
            }
        calls += Call(method, request.key, request.defaultValue, request.context)
        failure?.let { throw it }
        return if (method in overrides) {
            EvaluationResult(overrides[method] as T, EvaluationReason.RESOLVED)
        } else {
            EvaluationResult(request.defaultValue, EvaluationReason.DEFAULTED)
        }
    }
}
