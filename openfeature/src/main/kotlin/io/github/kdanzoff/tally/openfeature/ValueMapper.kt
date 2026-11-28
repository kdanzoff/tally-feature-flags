package io.github.kdanzoff.tally.openfeature

import dev.openfeature.sdk.ImmutableStructure
import dev.openfeature.sdk.Structure
import dev.openfeature.sdk.Value
import io.github.kdanzoff.tally.core.FeatureValue

/**
 * Converts a [FeatureValue] to an OpenFeature [Value].
 */
internal fun FeatureValue.asOpenFeatureValue(): Value =
    when (this) {
        is FeatureValue.NullValue -> Value()
        is FeatureValue.StringValue -> Value(value)
        is FeatureValue.BooleanValue -> Value(value)
        is FeatureValue.NumberValue -> Value(value)
        is FeatureValue.ArrayValue -> Value(value.map { it.asOpenFeatureValue() })
        is FeatureValue.ObjectValue ->
            Value(ImmutableStructure(value.mapValues { it.value.asOpenFeatureValue() }))
    }

/**
 * Converts an OpenFeature [Value] to a [FeatureValue].
 *
 * OpenFeature kinds without a [FeatureValue] equivalent (an `Instant`) become a string in ISO-8601 form.
 * Every number becomes a [FeatureValue.NumberValue] (double), as in JSON.
 */
internal fun Value.asFeatureValue(): FeatureValue =
    when {
        isNull -> FeatureValue.NullValue
        isBoolean -> FeatureValue.BooleanValue(asBoolean())
        isString -> FeatureValue.StringValue(asString())
        isNumber -> FeatureValue.NumberValue((asObject() as Number).toDouble())
        isInstant -> FeatureValue.StringValue(asInstant().toString())
        isList -> FeatureValue.ArrayValue(asList().map { it.asFeatureValue() })
        isStructure -> fromStructure(asStructure())
        else -> FeatureValue.NullValue
    }

private fun fromStructure(structure: Structure): FeatureValue =
    FeatureValue.ObjectValue(structure.asMap().mapValues { it.value.asFeatureValue() })
