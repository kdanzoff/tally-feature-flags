package io.github.kdanzoff.togglebox.core.domain.model

import io.github.kdanzoff.togglebox.core.domain.exception.InvalidFeatureContextException
import java.time.Instant
import java.util.Collections

/**
 * Immutable evaluation context: an optional targeting key plus targeting attributes.
 *
 * The constructor validates and deep-copies [attributes]; later mutation of the caller's collections has no effect,
 * and the exposed collections are unmodifiable.
 *
 * Supported attribute values: `String`, `Boolean`, `Int`, `Long`, `Float`, `Double`, [Instant],
 * `List` of supported values and `Map<String, supported>` (nested to any depth). `null` and any other type are rejected
 * with [InvalidFeatureContextException] naming the attribute path (never the value).
 *
 * [toString] deliberately prints no attribute names or values, so that contexts are never leaked into logs.
 *
 * @throws InvalidFeatureContextException on a blank targeting key, a blank attribute name or an unsupported value.
 */
public class FeatureContext
    @JvmOverloads
    public constructor(
        targetingKey: String? = null,
        attributes: Map<String, Any> = emptyMap(),
    ) {
        /** Targeting key (user/entity identifier), or `null`. */
        public val targetingKey: String? = targetingKey

        /** Unmodifiable, deeply immutable attributes. */
        public val attributes: Map<String, Any>

        init {
            if (targetingKey != null && targetingKey.isBlank()) {
                throw InvalidFeatureContextException("Targeting key must not be blank")
            }
            val copy = LinkedHashMap<String, Any>(attributes.size)
            for ((name, value) in attributes) {
                copy[checkName(name, name)] = copyValue(value, name)
            }
            this.attributes = Collections.unmodifiableMap(copy)
        }

        /**
         * Returns a context where [overrides] win: its targeting key (when non-null) and every attribute it defines
         * replace those of this context (top-level replacement, nested maps are not merged).
         * Use as `base.merge(invocation)` to give the invocation context precedence.
         */
        public fun merge(overrides: FeatureContext?): FeatureContext {
            if (overrides == null || overrides.isEmpty()) return this
            if (isEmpty()) return overrides
            return FeatureContext(overrides.targetingKey ?: targetingKey, attributes + overrides.attributes)
        }

        /** `true` if there is no targeting key and no attribute. */
        public fun isEmpty(): Boolean = targetingKey == null && attributes.isEmpty()

        override fun equals(other: Any?): Boolean =
            this === other || (other is FeatureContext && targetingKey == other.targetingKey && attributes == other.attributes)

        override fun hashCode(): Int = 31 * (targetingKey?.hashCode() ?: 0) + attributes.hashCode()

        /** Privacy-safe: prints only whether a targeting key is present and the attribute count. */
        override fun toString(): String {
            val key = if (targetingKey == null) "absent" else "present"
            return "FeatureContext(targetingKey=$key, attributes=${attributes.size})"
        }

        public companion object {
            /** The empty context. */
            @JvmField
            public val EMPTY: FeatureContext = FeatureContext()

            private fun checkName(
                name: Any?,
                path: String,
            ): String {
                if (name !is String || name.isBlank()) {
                    throw InvalidFeatureContextException("Attribute name must be a non-blank string (at '$path')")
                }
                return name
            }

            private fun copyValue(
                value: Any?,
                path: String,
            ): Any =
                when (value) {
                    is String, is Boolean, is Int, is Long, is Float, is Double, is Instant -> value
                    is List<*> ->
                        Collections.unmodifiableList(
                            value.mapIndexed { index, element -> copyValue(element, "$path[$index]") },
                        )
                    is Map<*, *> -> {
                        val nested = LinkedHashMap<String, Any>(value.size)
                        for ((k, v) in value) {
                            val name = checkName(k, path)
                            nested[name] = copyValue(v, "$path.$name")
                        }
                        Collections.unmodifiableMap(nested)
                    }
                    null -> throw InvalidFeatureContextException("Attribute '$path' must not be null")
                    else -> throw InvalidFeatureContextException(
                        "Attribute '$path' has unsupported type ${value.javaClass.name}",
                    )
                }
        }
    }
