package io.github.kdanzoff.togglebox.core.application.service

import io.github.kdanzoff.togglebox.core.application.api.FeatureToggle
import io.github.kdanzoff.togglebox.core.application.api.RuntimeState
import io.github.kdanzoff.togglebox.core.domain.model.FeatureContext
import io.github.kdanzoff.togglebox.core.domain.model.FeatureKey
import io.github.kdanzoff.togglebox.core.domain.value.FeatureValue

/**
 * Decorator that returns the caller default whenever the [lifecycle] is not READY, and delegates otherwise.
 * Needed because vendor SDKs keep evaluating after close; the library enforces CLOSED itself.
 */
public class ReadyGuardedFeatureToggle(
    private val delegate: FeatureToggle,
    private val lifecycle: RuntimeLifecycle,
) : FeatureToggle {
    override fun isEnabled(
        key: FeatureKey,
        defaultValue: Boolean,
        context: FeatureContext?,
    ): Boolean = if (ready()) delegate.isEnabled(key, defaultValue, context) else defaultValue

    override fun getString(
        key: FeatureKey,
        defaultValue: String,
        context: FeatureContext?,
    ): String = if (ready()) delegate.getString(key, defaultValue, context) else defaultValue

    override fun getInt(
        key: FeatureKey,
        defaultValue: Int,
        context: FeatureContext?,
    ): Int = if (ready()) delegate.getInt(key, defaultValue, context) else defaultValue

    override fun getLong(
        key: FeatureKey,
        defaultValue: Long,
        context: FeatureContext?,
    ): Long = if (ready()) delegate.getLong(key, defaultValue, context) else defaultValue

    override fun getDouble(
        key: FeatureKey,
        defaultValue: Double,
        context: FeatureContext?,
    ): Double = if (ready()) delegate.getDouble(key, defaultValue, context) else defaultValue

    override fun getObject(
        key: FeatureKey,
        defaultValue: FeatureValue,
        context: FeatureContext?,
    ): FeatureValue = if (ready()) delegate.getObject(key, defaultValue, context) else defaultValue

    private fun ready(): Boolean = lifecycle.state == RuntimeState.READY
}
