package io.github.kdanzoff.tally.openfeature.contract

/**
 * Neutral, vendor-independent description of the flags a contract backend must serve (docs/design/e5-providers.md P2).
 * The provider test turns this into a PostHog/GrowthBook specific payload in `startBackend`.
 *
 * Every flag is addressed by one of the fixed keys in the companion object. Flags that are not listed here
 * (notably [KEY_MISSING]) must NOT exist on the backend.
 *
 * Semantics a backend must implement:
 * - [KEY_ENABLED]: boolean flag, constant [enabled] for every context.
 * - [KEY_COLOR]: string flag, constant [color].
 * - [KEY_LIMIT]: whole-number flag [limit]; read as Int, Long and Double.
 * - [KEY_RATIO]: fractional number flag [ratio]; read as Double.
 * - [KEY_PAYLOAD]: object flag whose value equals [payload] (strings, whole/fractional numbers, booleans, nested lists/maps).
 * - [KEY_PLAN]: string flag depending on the evaluation-context attribute [ATTRIBUTE_PLAN]: `planValues[plan]` when the
 *   attribute is present and a key of [planValues], otherwise [planFallback]. The targeting key never influences it.
 *   Two different plans must be resolvable concurrently without cross-talk.
 */
public data class ContractFlags(
    val enabled: Boolean = true,
    val color: String = "blue",
    val limit: Int = 42,
    val ratio: Double = 2.5,
    val payload: Map<String, Any> = mapOf("tier" to "gold", "seats" to 5, "ratio" to 0.5, "tags" to listOf("a", "b")),
    val planValues: Map<String, String> = mapOf("free" to "free-tier", "pro" to "pro-tier"),
    val planFallback: String = "other-tier",
) {
    /** Expected value of [KEY_PLAN] for the given `plan` attribute (`null` = attribute absent). */
    public fun planValueFor(plan: String?): String = plan?.let(planValues::get) ?: planFallback

    public companion object {
        /** Boolean flag. */
        public const val KEY_ENABLED: String = "contract-enabled"

        /** String flag. */
        public const val KEY_COLOR: String = "contract-color"

        /** Whole-number flag. */
        public const val KEY_LIMIT: String = "contract-limit"

        /** Fractional number flag. */
        public const val KEY_RATIO: String = "contract-ratio"

        /** Object flag. */
        public const val KEY_PAYLOAD: String = "contract-payload"

        /** Attribute-dependent string flag. */
        public const val KEY_PLAN: String = "contract-plan"

        /** A key that exists on no backend. */
        public const val KEY_MISSING: String = "contract-missing"

        /** Evaluation-context attribute driving [KEY_PLAN]. */
        public const val ATTRIBUTE_PLAN: String = "plan"
    }
}
