package io.github.kdanzoff.tally.openfeature

import dev.openfeature.sdk.Reason

/**
 * What a successful evaluation means, for the DEBUG trace. Both outcomes are values returned by the provider; neither is the
 * caller default (that one is only used after a failure, which is logged as a WARN instead).
 */
internal enum class EvaluationOutcome(
    val description: String,
) {
    PROVIDER_VALUE("the provider returned the flag's value (a targeting rule, experiment or static value applied)"),
    PROVIDER_FLAG_DEFAULT("the provider returned the flag's own default value (no targeting rule matched); not the caller default"),
    ;

    companion object {
        fun of(reason: String?): EvaluationOutcome = if (reason == Reason.DEFAULT.name) PROVIDER_FLAG_DEFAULT else PROVIDER_VALUE
    }
}
