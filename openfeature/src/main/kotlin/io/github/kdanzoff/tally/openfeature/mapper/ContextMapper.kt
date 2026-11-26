package io.github.kdanzoff.tally.openfeature.mapper

import dev.openfeature.sdk.EvaluationContext
import dev.openfeature.sdk.ImmutableContext
import dev.openfeature.sdk.ImmutableStructure
import dev.openfeature.sdk.Value
import io.github.kdanzoff.tally.core.domain.model.FeatureContext
import java.time.Instant

/**
 * Converts a [FeatureContext] to an immutable OpenFeature [EvaluationContext].
 *
 * Mapping: `String`, `Boolean`, `Double`, `Float` (as double), `Int` (integer), `Long` (integer when it fits an `Int`,
 * otherwise double: values beyond 2^53 lose precision), [Instant], `List` (list) and `Map` (structure), recursively.
 */
internal object ContextMapper {
    /** Maps [context] (targeting key and attributes). */
    fun toOpenFeature(context: FeatureContext): EvaluationContext =
        ImmutableContext(context.targetingKey, context.attributes.mapValues { toValue(it.value) })

    private fun toValue(raw: Any): Value =
        when (raw) {
            is String -> Value(raw)
            is Boolean -> Value(raw)
            is Int -> Value(raw)
            is Long -> if (raw in Int.MIN_VALUE..Int.MAX_VALUE) Value(raw.toInt()) else Value(raw.toDouble())
            is Float -> Value(raw.toDouble())
            is Double -> Value(raw)
            is Instant -> Value(raw)
            is List<*> -> Value(raw.map { toValue(requireNotNull(it)) })
            is Map<*, *> ->
                Value(ImmutableStructure(raw.entries.associate { (k, v) -> k as String to toValue(requireNotNull(v)) }))
            else -> error("Unsupported attribute type (FeatureContext validation should have rejected it)")
        }
}
