package io.github.kdanzoff.tally.openfeature

import dev.openfeature.sdk.Client
import dev.openfeature.sdk.EvaluationContext
import dev.openfeature.sdk.FlagEvaluationDetails
import dev.openfeature.sdk.Reason
import dev.openfeature.sdk.exceptions.OpenFeatureError
import io.github.kdanzoff.tally.core.FeatureContext
import io.github.kdanzoff.tally.core.FeatureKey
import io.github.kdanzoff.tally.core.FeatureToggle
import io.github.kdanzoff.tally.core.FeatureValue
import io.github.kdanzoff.tally.core.RuntimeState
import kotlin.math.abs
import kotlin.math.round

/**
 * The single [FeatureToggle] implementation, on top of an OpenFeature [Client] (see ADR 0005).
 *
 * - While the [lifecycle] is not READY (before initialization, while closing, after close) the caller default is
 *   returned without touching the client: vendor SDKs keep evaluating after close, so the library enforces it.
 * - The [defaultContext] is merged with the invocation context (invocation wins) and passed as the OpenFeature
 *   invocation context only; the client and global contexts are never touched.
 * - Always uses the `*Details` methods. A result with an error code, a `null` value or reason `ERROR` yields the
 *   caller default, which is authoritative on failure. OpenFeature already converts provider exceptions into error
 *   details, so nothing is blanket-caught: only an [OpenFeatureError] that escapes the SDK yields the caller default;
 *   any other exception propagates.
 * - `Long` is evaluated through a double evaluation and converted exactly (integral and `|v| <= 2^53`), otherwise
 *   the caller default is returned.
 *
 * Nothing is logged and no message ever contains context values or provider-supplied text.
 */
internal class OpenFeatureAdapter(
    private val client: Client,
    private val defaultContext: FeatureContext,
    private val lifecycle: RuntimeLifecycle,
) : FeatureToggle {
    override fun isEnabled(
        key: FeatureKey,
        defaultValue: Boolean,
        context: FeatureContext?,
    ): Boolean = resolve(defaultValue, context) { ctx -> client.getBooleanDetails(key.value, defaultValue, ctx) }

    override fun getString(
        key: FeatureKey,
        defaultValue: String,
        context: FeatureContext?,
    ): String = resolve(defaultValue, context) { ctx -> client.getStringDetails(key.value, defaultValue, ctx) }

    override fun getInt(
        key: FeatureKey,
        defaultValue: Int,
        context: FeatureContext?,
    ): Int = resolve(defaultValue, context) { ctx -> client.getIntegerDetails(key.value, defaultValue, ctx) }

    override fun getLong(
        key: FeatureKey,
        defaultValue: Long,
        context: FeatureContext?,
    ): Long {
        val v =
            resolveOrNull(context) { ctx -> client.getDoubleDetails(key.value, defaultValue.toDouble(), ctx) }
                ?: return defaultValue
        return if (v == round(v) && abs(v) <= MAX_SAFE_LONG) v.toLong() else defaultValue
    }

    override fun getDouble(
        key: FeatureKey,
        defaultValue: Double,
        context: FeatureContext?,
    ): Double = resolve(defaultValue, context) { ctx -> client.getDoubleDetails(key.value, defaultValue, ctx) }

    override fun getObject(
        key: FeatureKey,
        defaultValue: FeatureValue,
        context: FeatureContext?,
    ): FeatureValue {
        val value =
            resolveOrNull(context) { ctx ->
                client.getObjectDetails(key.value, defaultValue.asOpenFeatureValue(), ctx)
            } ?: return defaultValue
        return value.asFeatureValue()
    }

    private inline fun <T : Any> resolve(
        defaultValue: T,
        context: FeatureContext?,
        call: (EvaluationContext) -> FlagEvaluationDetails<T>,
    ): T = resolveOrNull(context, call) ?: defaultValue

    /** The resolved value, or `null` when the caller default must be used (not ready, error, no value). */
    private inline fun <T : Any> resolveOrNull(
        context: FeatureContext?,
        call: (EvaluationContext) -> FlagEvaluationDetails<T>,
    ): T? {
        if (lifecycle.state != RuntimeState.READY) return null
        val details =
            try {
                call(defaultContext.merge(context).asEvaluationContext())
            } catch (
                @Suppress("SwallowedException") _: OpenFeatureError,
            ) {
                return null
            }
        val failed = details.errorCode != null || details.reason == Reason.ERROR.name
        return if (failed) null else details.value
    }

    private companion object {
        const val MAX_SAFE_LONG: Double = 9_007_199_254_740_992.0
    }
}
