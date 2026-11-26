package io.github.kdanzoff.togglebox.core.application

import io.github.kdanzoff.togglebox.core.application.port.EvaluationReason
import io.github.kdanzoff.togglebox.core.application.port.EvaluationResult
import io.github.kdanzoff.togglebox.core.application.port.FeatureEvaluationPort
import io.github.kdanzoff.togglebox.core.domain.model.FeatureContext
import io.github.kdanzoff.togglebox.core.domain.model.FeatureKey
import io.github.kdanzoff.togglebox.core.domain.value.FeatureValue

/** Hand-written fake: records calls; returns [answer] (default: echoes `defaultValue` * marker) or throws [failure]. */
class FakePort : FeatureEvaluationPort {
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
    private fun <T> respond(
        method: String,
        key: FeatureKey,
        defaultValue: T,
        context: FeatureContext,
    ): EvaluationResult<T> {
        calls += Call(method, key, defaultValue, context)
        failure?.let { throw it }
        return if (method in overrides) {
            EvaluationResult(overrides[method] as T, EvaluationReason.RESOLVED)
        } else {
            EvaluationResult(defaultValue, EvaluationReason.DEFAULTED)
        }
    }

    override fun evaluateBoolean(
        key: FeatureKey,
        defaultValue: Boolean,
        context: FeatureContext,
    ) = respond("boolean", key, defaultValue, context)

    override fun evaluateString(
        key: FeatureKey,
        defaultValue: String,
        context: FeatureContext,
    ) = respond("string", key, defaultValue, context)

    override fun evaluateInt(
        key: FeatureKey,
        defaultValue: Int,
        context: FeatureContext,
    ) = respond("int", key, defaultValue, context)

    override fun evaluateLong(
        key: FeatureKey,
        defaultValue: Long,
        context: FeatureContext,
    ) = respond("long", key, defaultValue, context)

    override fun evaluateDouble(
        key: FeatureKey,
        defaultValue: Double,
        context: FeatureContext,
    ) = respond("double", key, defaultValue, context)

    override fun evaluateObject(
        key: FeatureKey,
        defaultValue: FeatureValue,
        context: FeatureContext,
    ) = respond("object", key, defaultValue, context)
}
