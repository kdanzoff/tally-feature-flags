package io.github.kdanzoff.togglebox.core.application.api

import io.github.kdanzoff.togglebox.core.domain.model.FeatureContext
import io.github.kdanzoff.togglebox.core.domain.model.FeatureKey
import io.github.kdanzoff.togglebox.core.domain.value.FeatureValue

/**
 * Primary port: evaluates feature flags.
 *
 * Contract:
 * - The caller-supplied default value is authoritative: if evaluation fails for any provider or runtime reason
 *   (flag missing, type mismatch, provider error, runtime not ready or closed) the default is returned.
 * - Evaluation never throws for provider/runtime problems. Invalid input is rejected earlier, when
 *   [FeatureKey] and [FeatureContext] are constructed.
 * - A per-call [context] takes precedence over the runtime's default context.
 *
 * Java callers cannot use Kotlin default arguments on interface methods and must pass all arguments
 * (use `null` for the context).
 */
public interface FeatureToggle {
    /** Evaluates a boolean flag. */
    public fun isEnabled(
        key: FeatureKey,
        defaultValue: Boolean = false,
        context: FeatureContext? = null,
    ): Boolean

    /** Evaluates a string flag. */
    public fun getString(
        key: FeatureKey,
        defaultValue: String = "",
        context: FeatureContext? = null,
    ): String

    /** Evaluates an integer flag. */
    public fun getInt(
        key: FeatureKey,
        defaultValue: Int = 0,
        context: FeatureContext? = null,
    ): Int

    /** Evaluates a long flag. */
    public fun getLong(
        key: FeatureKey,
        defaultValue: Long = 0L,
        context: FeatureContext? = null,
    ): Long

    /** Evaluates a double flag. */
    public fun getDouble(
        key: FeatureKey,
        defaultValue: Double = 0.0,
        context: FeatureContext? = null,
    ): Double

    /** Evaluates a structured (JSON-like) flag. */
    public fun getObject(
        key: FeatureKey,
        defaultValue: FeatureValue,
        context: FeatureContext? = null,
    ): FeatureValue
}
