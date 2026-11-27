package io.github.kdanzoff.tally.core.application.service

import io.github.kdanzoff.tally.core.application.api.FeatureToggle
import io.github.kdanzoff.tally.core.application.spi.FeatureEvaluation
import io.github.kdanzoff.tally.core.application.spi.evaluate
import io.github.kdanzoff.tally.core.domain.exception.FeatureProviderException
import io.github.kdanzoff.tally.core.domain.model.FeatureContext
import io.github.kdanzoff.tally.core.domain.model.FeatureKey
import io.github.kdanzoff.tally.core.domain.value.FeatureValue

/**
 * [FeatureToggle] implementation: merges [defaultContext] with the invocation context (invocation wins),
 * delegates to the [evaluation] and returns the result value. A [FeatureProviderException] yields the caller default;
 * any other exception propagates. Performs no logging and no vendor-specific logic.
 */
public class FeatureEvaluationService(
    private val evaluation: FeatureEvaluation,
    private val defaultContext: FeatureContext = FeatureContext.EMPTY,
) : FeatureToggle {
    override fun isEnabled(
        key: FeatureKey,
        defaultValue: Boolean,
        context: FeatureContext?,
    ): Boolean = evaluate(defaultValue) { evaluation.evaluate(key, defaultValue, merged(context)).value }

    override fun getString(
        key: FeatureKey,
        defaultValue: String,
        context: FeatureContext?,
    ): String = evaluate(defaultValue) { evaluation.evaluate(key, defaultValue, merged(context)).value }

    override fun getInt(
        key: FeatureKey,
        defaultValue: Int,
        context: FeatureContext?,
    ): Int = evaluate(defaultValue) { evaluation.evaluate(key, defaultValue, merged(context)).value }

    override fun getLong(
        key: FeatureKey,
        defaultValue: Long,
        context: FeatureContext?,
    ): Long = evaluate(defaultValue) { evaluation.evaluate(key, defaultValue, merged(context)).value }

    override fun getDouble(
        key: FeatureKey,
        defaultValue: Double,
        context: FeatureContext?,
    ): Double = evaluate(defaultValue) { evaluation.evaluate(key, defaultValue, merged(context)).value }

    override fun getObject(
        key: FeatureKey,
        defaultValue: FeatureValue,
        context: FeatureContext?,
    ): FeatureValue = evaluate(defaultValue) { evaluation.evaluate<FeatureValue>(key, defaultValue, merged(context)).value }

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
