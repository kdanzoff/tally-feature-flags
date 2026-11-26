package io.github.kdanzoff.tally.openfeature.contract

import dev.openfeature.sdk.ErrorCode
import dev.openfeature.sdk.EvaluationContext
import dev.openfeature.sdk.FeatureProvider
import dev.openfeature.sdk.Metadata
import dev.openfeature.sdk.ProviderEvaluation
import dev.openfeature.sdk.Reason
import dev.openfeature.sdk.Value
import io.github.kdanzoff.tally.openfeature.contract.ContractFlags.Companion.ATTRIBUTE_PLAN
import io.github.kdanzoff.tally.openfeature.contract.ContractFlags.Companion.KEY_COLOR
import io.github.kdanzoff.tally.openfeature.contract.ContractFlags.Companion.KEY_ENABLED
import io.github.kdanzoff.tally.openfeature.contract.ContractFlags.Companion.KEY_LIMIT
import io.github.kdanzoff.tally.openfeature.contract.ContractFlags.Companion.KEY_PAYLOAD
import io.github.kdanzoff.tally.openfeature.contract.ContractFlags.Companion.KEY_PLAN
import io.github.kdanzoff.tally.openfeature.contract.ContractFlags.Companion.KEY_RATIO
import java.util.concurrent.atomic.AtomicBoolean

/**
 * In-memory OpenFeature provider implementing the [ContractFlags] semantics. It is the test double backend that proves the
 * contract suite itself before the provider modules use it. [initFailure] simulates an unreachable backend and
 * [broken] a backend lost after start-up (every evaluation then reports a GENERAL error).
 */
class ContractFlagsProvider(
    private val flags: ContractFlags,
    private val initFailure: Boolean = false,
) : FeatureProvider {
    val broken = AtomicBoolean(false)

    override fun getMetadata(): Metadata = Metadata { "contract-double" }

    override fun initialize(
        evaluationContext: EvaluationContext?,
        domain: String?,
    ) {
        check(!initFailure) { "backend unreachable" }
    }

    private fun <T : Any> resolve(
        default: T,
        value: T?,
    ): ProviderEvaluation<T> =
        when {
            broken.get() -> failure(default, ErrorCode.GENERAL)
            value == null -> failure(default, ErrorCode.FLAG_NOT_FOUND)
            else ->
                ProviderEvaluation
                    .builder<T>()
                    .value(value)
                    .reason(Reason.TARGETING_MATCH.name)
                    .build()
        }

    private fun <T : Any> failure(
        default: T,
        code: ErrorCode,
    ): ProviderEvaluation<T> =
        ProviderEvaluation
            .builder<T>()
            .value(default)
            .reason(Reason.ERROR.name)
            .errorCode(code)
            .errorMessage("double")
            .build()

    override fun getBooleanEvaluation(
        key: String,
        default: Boolean,
        ctx: EvaluationContext?,
    ) = resolve(default, if (key == KEY_ENABLED) flags.enabled else null)

    override fun getStringEvaluation(
        key: String,
        default: String,
        ctx: EvaluationContext?,
    ) = resolve(
        default,
        when (key) {
            KEY_COLOR -> flags.color
            KEY_PLAN -> flags.planValueFor(ctx?.getValue(ATTRIBUTE_PLAN)?.asString())
            else -> null
        },
    )

    override fun getIntegerEvaluation(
        key: String,
        default: Int,
        ctx: EvaluationContext?,
    ) = resolve(default, if (key == KEY_LIMIT) flags.limit else null)

    override fun getDoubleEvaluation(
        key: String,
        default: Double,
        ctx: EvaluationContext?,
    ) = resolve(
        default,
        when (key) {
            KEY_LIMIT -> flags.limit.toDouble()
            KEY_RATIO -> flags.ratio
            else -> null
        },
    )

    override fun getObjectEvaluation(
        key: String,
        default: Value,
        ctx: EvaluationContext?,
    ) = resolve(default, if (key == KEY_PAYLOAD) Value.objectToValue(flags.payload) else null)
}
