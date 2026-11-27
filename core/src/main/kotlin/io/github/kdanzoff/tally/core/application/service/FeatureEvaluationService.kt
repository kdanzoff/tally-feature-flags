package io.github.kdanzoff.tally.core.application.service

import com.github.michaelbull.result.getOrThrow
import com.github.michaelbull.result.recoverIf
import com.github.michaelbull.result.runCatching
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
    ): Boolean = resolve(key, defaultValue, context)

    override fun getString(
        key: FeatureKey,
        defaultValue: String,
        context: FeatureContext?,
    ): String = resolve(key, defaultValue, context)

    override fun getInt(
        key: FeatureKey,
        defaultValue: Int,
        context: FeatureContext?,
    ): Int = resolve(key, defaultValue, context)

    override fun getLong(
        key: FeatureKey,
        defaultValue: Long,
        context: FeatureContext?,
    ): Long = resolve(key, defaultValue, context)

    override fun getDouble(
        key: FeatureKey,
        defaultValue: Double,
        context: FeatureContext?,
    ): Double = resolve(key, defaultValue, context)

    override fun getObject(
        key: FeatureKey,
        defaultValue: FeatureValue,
        context: FeatureContext?,
    ): FeatureValue = resolve<FeatureValue>(key, defaultValue, context)

    private inline fun <reified T : Any> resolve(
        key: FeatureKey,
        defaultValue: T,
        context: FeatureContext?,
    ): T =
        runCatching { evaluation.evaluate(key, defaultValue, defaultContext.merge(context)).value }
            .recoverIf({ it is FeatureProviderException }, { defaultValue })
            .getOrThrow()
}
