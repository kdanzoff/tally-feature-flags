package io.github.kdanzoff.tally.openfeature.mapper

import dev.openfeature.sdk.ImmutableStructure
import dev.openfeature.sdk.Structure
import dev.openfeature.sdk.Value
import io.github.kdanzoff.tally.core.domain.value.FeatureValue

/**
 * Converts between Tally's [FeatureValue] and OpenFeature's [Value].
 *
 * OpenFeature kinds without a [FeatureValue] equivalent (an `Instant`) become a string in ISO-8601 form.
 * Every number becomes a [FeatureValue.NumberValue] (double), as in JSON.
 */
internal object ValueMapper {
    /** [FeatureValue] to OpenFeature [Value]. */
    fun toOpenFeature(value: FeatureValue): Value =
        when (value) {
            is FeatureValue.NullValue -> Value()
            is FeatureValue.StringValue -> Value(value.value)
            is FeatureValue.BooleanValue -> Value(value.value)
            is FeatureValue.NumberValue -> Value(value.value)
            is FeatureValue.ArrayValue -> Value(value.value.map { toOpenFeature(it) })
            is FeatureValue.ObjectValue ->
                Value(ImmutableStructure(value.value.mapValues { toOpenFeature(it.value) }))
        }

    /** OpenFeature [Value] to [FeatureValue]. */
    fun toFeatureValue(value: Value): FeatureValue =
        when {
            value.isNull -> FeatureValue.NullValue
            value.isBoolean -> FeatureValue.BooleanValue(value.asBoolean())
            value.isString -> FeatureValue.StringValue(value.asString())
            value.isNumber -> FeatureValue.NumberValue((value.asObject() as Number).toDouble())
            value.isInstant -> FeatureValue.StringValue(value.asInstant().toString())
            value.isList -> FeatureValue.ArrayValue(value.asList().map { toFeatureValue(it) })
            value.isStructure -> fromStructure(value.asStructure())
            else -> FeatureValue.NullValue
        }

    private fun fromStructure(structure: Structure): FeatureValue =
        FeatureValue.ObjectValue(structure.asMap().mapValues { toFeatureValue(it.value) })
}
