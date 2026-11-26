package io.github.kdanzoff.togglebox.core.application.service

import io.github.kdanzoff.togglebox.core.application.api.FeatureToggle
import io.github.kdanzoff.togglebox.core.application.port.FeatureEvaluationPort
import io.github.kdanzoff.togglebox.core.domain.exception.FeatureProviderException
import io.github.kdanzoff.togglebox.core.domain.model.FeatureContext
import io.github.kdanzoff.togglebox.core.domain.model.FeatureKey
import io.github.kdanzoff.togglebox.core.domain.value.FeatureValue

/**
 * [FeatureToggle] implementation: merges [defaultContext] with the invocation context (invocation wins),
 * delegates to the [port] and returns the result value. A [FeatureProviderException] yields the caller default;
 * any other exception propagates. Performs no logging and no vendor-specific logic.
 */
public class FeatureEvaluationService(
    private val port: FeatureEvaluationPort,
    private val defaultContext: FeatureContext = FeatureContext.EMPTY,
) : FeatureToggle {
    override fun isEnabled(
        key: FeatureKey,
        defaultValue: Boolean,
        context: FeatureContext?,
    ): Boolean = evaluate(defaultValue) { port.evaluateBoolean(key, defaultValue, merged(context)).value }

    override fun getString(
        key: FeatureKey,
        defaultValue: String,
        context: FeatureContext?,
    ): String = evaluate(defaultValue) { port.evaluateString(key, defaultValue, merged(context)).value }

    override fun getInt(
        key: FeatureKey,
        defaultValue: Int,
        context: FeatureContext?,
    ): Int = evaluate(defaultValue) { port.evaluateInt(key, defaultValue, merged(context)).value }

    override fun getLong(
        key: FeatureKey,
        defaultValue: Long,
        context: FeatureContext?,
    ): Long = evaluate(defaultValue) { port.evaluateLong(key, defaultValue, merged(context)).value }

    override fun getDouble(
        key: FeatureKey,
        defaultValue: Double,
        context: FeatureContext?,
    ): Double = evaluate(defaultValue) { port.evaluateDouble(key, defaultValue, merged(context)).value }

    override fun getObject(
        key: FeatureKey,
        defaultValue: FeatureValue,
        context: FeatureContext?,
    ): FeatureValue = evaluate(defaultValue) { port.evaluateObject(key, defaultValue, merged(context)).value }

    private fun merged(context: FeatureContext?): FeatureContext = defaultContext.merge(context)

    private inline fun <T> evaluate(
        defaultValue: T,
        block: () -> T,
    ): T =
        try {
            block()
        } catch (
            @Suppress("SwallowedException") expected: FeatureProviderException,
        ) {
            defaultValue
        }
}
