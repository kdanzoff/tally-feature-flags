package io.github.kdanzoff.togglebox.core.domain.model

import io.github.kdanzoff.togglebox.core.domain.exception.InvalidFeatureKeyException

/**
 * Identifier of a feature flag (value object).
 *
 * Rules: non-blank, no leading/trailing whitespace, no control characters, at most [MAX_LENGTH] characters.
 * Any other character is allowed (dots, dashes and colons are common in flag keys).
 *
 * @throws InvalidFeatureKeyException if the value violates the rules.
 */
public data class FeatureKey(
    val value: String,
) {
    init {
        if (value.isBlank()) throw InvalidFeatureKeyException("Feature key must not be blank")
        if (value.length > MAX_LENGTH) {
            throw InvalidFeatureKeyException("Feature key must not be longer than $MAX_LENGTH characters")
        }
        if (value.first().isWhitespace() || value.last().isWhitespace()) {
            throw InvalidFeatureKeyException("Feature key must not have leading or trailing whitespace")
        }
        if (value.any { it.isISOControl() }) {
            throw InvalidFeatureKeyException("Feature key must not contain control characters")
        }
    }

    override fun toString(): String = value

    public companion object {
        /** Maximum number of characters in a key. */
        public const val MAX_LENGTH: Int = 256
    }
}
