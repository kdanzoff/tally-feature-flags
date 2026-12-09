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
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicReference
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
 * - With an evaluation timeout ([BoundedEvaluator]) each evaluation runs on a bounded worker pool; a timeout, a saturated pool
 *   or an interrupt yields the caller default (ADR 0009).
 * - `Long` is evaluated through a double evaluation and converted exactly (integral and `|v| <= 2^53`), otherwise
 *   the caller default is returned.
 *
 * Failures are logged through SLF4J (ADR 0007): the first failure with a given error code since the last successful
 * evaluation at WARN, repeats at DEBUG; an evaluation requested while the runtime is not READY only at DEBUG. Each evaluation
 * is traced at DEBUG (key, runtime name and outcome only, guarded by `isDebugEnabled`). Logged are the
 * flag key, the OpenFeature error code and the provider's error message; never flag values, context values, targeting keys
 * or the context's `toString()`.
 */
internal class OpenFeatureAdapter(
    private val client: Client,
    private val defaultContext: FeatureContext,
    private val lifecycle: RuntimeLifecycle,
    private val runtimeName: String = "unnamed",
    private val bounded: BoundedEvaluator? = null,
) : FeatureToggle {
    /** The failure kind already logged at WARN since the last success; `null` after a success (or before any failure). */
    private val lastWarned = AtomicReference<String?>(null)

    override fun isEnabled(
        key: FeatureKey,
        defaultValue: Boolean,
        context: FeatureContext?,
    ): Boolean = resolve(key, defaultValue, context) { ctx -> client.getBooleanDetails(key.value, defaultValue, ctx) }

    override fun getString(
        key: FeatureKey,
        defaultValue: String,
        context: FeatureContext?,
    ): String = resolve(key, defaultValue, context) { ctx -> client.getStringDetails(key.value, defaultValue, ctx) }

    override fun getInt(
        key: FeatureKey,
        defaultValue: Int,
        context: FeatureContext?,
    ): Int = resolve(key, defaultValue, context) { ctx -> client.getIntegerDetails(key.value, defaultValue, ctx) }

    override fun getLong(
        key: FeatureKey,
        defaultValue: Long,
        context: FeatureContext?,
    ): Long {
        val v =
            resolveOrNull(key, context) { ctx -> client.getDoubleDetails(key.value, defaultValue.toDouble(), ctx) }
                ?: return defaultValue
        return if (v == round(v) && abs(v) <= MAX_SAFE_LONG) v.toLong() else defaultValue
    }

    override fun getDouble(
        key: FeatureKey,
        defaultValue: Double,
        context: FeatureContext?,
    ): Double = resolve(key, defaultValue, context) { ctx -> client.getDoubleDetails(key.value, defaultValue, ctx) }

    override fun getObject(
        key: FeatureKey,
        defaultValue: FeatureValue,
        context: FeatureContext?,
    ): FeatureValue {
        val value =
            resolveOrNull(key, context) { ctx ->
                client.getObjectDetails(key.value, defaultValue.asOpenFeatureValue(), ctx)
            } ?: return defaultValue
        return value.asFeatureValue()
    }

    private fun <T : Any> resolve(
        key: FeatureKey,
        defaultValue: T,
        context: FeatureContext?,
        call: (EvaluationContext) -> FlagEvaluationDetails<T>,
    ): T = resolveOrNull(key, context, call) ?: defaultValue

    /** The resolved value, or `null` when the caller default must be used (not ready, error, no value). */
    private fun <T : Any> resolveOrNull(
        key: FeatureKey,
        context: FeatureContext?,
        call: (EvaluationContext) -> FlagEvaluationDetails<T>,
    ): T? {
        if (lifecycle.state != RuntimeState.READY) {
            logger.debug(
                "Feature '{}' requested while runtime '{}' is {}; returning the caller default",
                key.value,
                runtimeName,
                lifecycle.state,
            )
            return null
        }
        val details = evaluate(key, context, call) ?: return null
        val code = details.errorCode
        val failed = code != null || details.reason == Reason.ERROR.name
        val value = if (failed) null else details.value
        if (value != null) {
            if (lastWarned.get() != null) lastWarned.set(null)
            if (logger.isDebugEnabled) {
                // Outcome only, never the flag value, the context or the targeting key.
                val outcome = EvaluationOutcome.of(details.reason)
                logger.debug("Feature '{}' evaluated by runtime '{}': {} ({})", key.value, runtimeName, outcome, outcome.description)
            }
        } else {
            logFailure(key, code?.name ?: NO_VALUE, details.errorMessage, null)
        }
        return value
    }

    /** Runs [call] (bounded when an evaluation timeout is configured); `null` when it failed and the failure was logged. */
    private fun <T : Any> evaluate(
        key: FeatureKey,
        context: FeatureContext?,
        call: (EvaluationContext) -> FlagEvaluationDetails<T>,
    ): FlagEvaluationDetails<T>? {
        val evaluationContext = defaultContext.merge(context).asEvaluationContext()
        return try {
            if (bounded == null) call(evaluationContext) else bounded.run { call(evaluationContext) }
        } catch (e: OpenFeatureError) {
            logFailure(key, e.errorCode.name, e.message, e)
            null
        } catch (
            @Suppress("SwallowedException") _: TimeoutException,
        ) {
            logFailure(key, TIMEOUT, "evaluation exceeded the configured evaluation timeout", null)
            null
        } catch (
            @Suppress("SwallowedException") _: RejectedExecutionException,
        ) {
            logFailure(key, REJECTED, "too many evaluations in flight (provider slow or hung) or runtime closed", null)
            null
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            logFailure(key, INTERRUPTED, "evaluating thread was interrupted", e)
            null
        }
    }

    private fun logFailure(
        key: FeatureKey,
        kind: String,
        providerMessage: String?,
        error: Throwable?,
    ) {
        val first = lastWarned.getAndSet(kind) != kind
        val message = providerMessage ?: "no provider message"
        // Some providers (PostHog) report an unreachable backend or a rejected API key as a missing flag.
        val hint = if (kind == FLAG_NOT_FOUND) NOT_FOUND_HINT else ""
        val text = "Feature '{}' could not be evaluated ({}: {}); returning the caller default.$hint"
        when {
            first && error != null -> logger.warn("$text Repeats of this error are logged at DEBUG.", key.value, kind, message, error)
            first -> logger.warn("$text Repeats of this error are logged at DEBUG.", key.value, kind, message)
            error != null -> logger.debug(text, key.value, kind, message, error)
            else -> logger.debug(text, key.value, kind, message)
        }
    }

    private companion object {
        const val MAX_SAFE_LONG: Double = 9_007_199_254_740_992.0
        const val NO_VALUE: String = "NO_VALUE"
        const val TIMEOUT: String = "TIMEOUT"
        const val REJECTED: String = "REJECTED"
        const val INTERRUPTED: String = "INTERRUPTED"
        const val FLAG_NOT_FOUND: String = "FLAG_NOT_FOUND"
        const val NOT_FOUND_HINT: String =
            " The flag may not exist, or the provider's backend rejected or did not answer the request " +
                "(invalid API key, wrong host, network); the provider does not say which."
        val logger: Logger = LoggerFactory.getLogger(OpenFeatureAdapter::class.java)
    }
}
