package io.github.kdanzoff.togglebox.core.domain.value

import io.github.kdanzoff.togglebox.core.domain.exception.UnsupportedFeatureValueException
import java.util.Collections

/**
 * Library-owned, JSON-compatible value returned by structured flags. Independent of OpenFeature's `Value`.
 *
 * All variants are immutable; [ObjectValue] and [ArrayValue] defensively copy their input.
 */
public sealed interface FeatureValue {
    /** Converts back to plain Kotlin values: `null`, `String`, `Boolean`, `Double`, `Map<String, Any?>`, `List<Any?>`. */
    public fun toPlain(): Any?

    /** A string. */
    public data class StringValue(
        val value: String,
    ) : FeatureValue {
        override fun toPlain(): Any = value
    }

    /** A boolean. */
    public data class BooleanValue(
        val value: Boolean,
    ) : FeatureValue {
        override fun toPlain(): Any = value
    }

    /** A number (JSON numbers are doubles). */
    public data class NumberValue(
        val value: Double,
    ) : FeatureValue {
        override fun toPlain(): Any = value
    }

    /** A JSON object. Not a data class because it defensively copies [value]. */
    public class ObjectValue(
        value: Map<String, FeatureValue>,
    ) : FeatureValue {
        /** Unmodifiable copy of the entries, in insertion order. */
        public val value: Map<String, FeatureValue> = Collections.unmodifiableMap(LinkedHashMap(value))

        override fun toPlain(): Any = value.mapValuesTo(LinkedHashMap()) { it.value.toPlain() }

        override fun equals(other: Any?): Boolean = this === other || (other is ObjectValue && value == other.value)

        override fun hashCode(): Int = value.hashCode()

        override fun toString(): String = "ObjectValue($value)"
    }

    /** A JSON array. Not a data class because it defensively copies [value]. */
    public class ArrayValue(
        value: List<FeatureValue>,
    ) : FeatureValue {
        /** Unmodifiable copy of the elements. */
        public val value: List<FeatureValue> = Collections.unmodifiableList(ArrayList(value))

        override fun toPlain(): Any = value.map { it.toPlain() }

        override fun equals(other: Any?): Boolean = this === other || (other is ArrayValue && value == other.value)

        override fun hashCode(): Int = value.hashCode()

        override fun toString(): String = "ArrayValue($value)"
    }

    /** JSON `null`. */
    public data object NullValue : FeatureValue {
        override fun toPlain(): Any? = null
    }

    public companion object {
        /**
         * Converts a plain value: `null`, [FeatureValue] (returned as is), `String`, `Boolean`, any `Number`
         * (converted to `Double`), `Map` with `String` keys and `Iterable`, recursively.
         *
         * @throws UnsupportedFeatureValueException for any other type or a non-`String` map key.
         */
        @JvmStatic
        public fun of(value: Any?): FeatureValue =
            when (value) {
                null -> NullValue
                is FeatureValue -> value
                is String -> StringValue(value)
                is Boolean -> BooleanValue(value)
                is Number -> NumberValue(value.toDouble())
                is Map<*, *> -> ObjectValue(convertMap(value))
                is Iterable<*> -> ArrayValue(value.map { of(it) })
                else -> throw UnsupportedFeatureValueException("Unsupported value type ${value.javaClass.name}")
            }

        private fun convertMap(map: Map<*, *>): Map<String, FeatureValue> {
            val result = LinkedHashMap<String, FeatureValue>(map.size)
            for ((k, v) in map) {
                if (k !is String) throw UnsupportedFeatureValueException("Object keys must be strings")
                result[k] = of(v)
            }
            return result
        }
    }
}
