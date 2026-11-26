package io.github.kdanzoff.tally.spring.boot3

import dev.openfeature.sdk.EvaluationContext
import dev.openfeature.sdk.FeatureProvider
import dev.openfeature.sdk.Metadata
import dev.openfeature.sdk.OpenFeatureAPI
import dev.openfeature.sdk.ProviderEvaluation
import dev.openfeature.sdk.Reason
import dev.openfeature.sdk.Value
import io.github.kdanzoff.tally.core.application.port.FeatureProviderFactory
import io.github.kdanzoff.tally.core.application.port.ManagedFeatureProvider
import io.github.kdanzoff.tally.core.application.port.ProviderConfiguration
import io.github.kdanzoff.tally.openfeature.adapter.OpenFeatureManagedProvider
import io.github.kdanzoff.tally.openfeature.configuration.FeatureToggleRuntimeFactory
import java.util.concurrent.atomic.AtomicInteger

class FakeConfig : ProviderConfiguration

/** Minimal OpenFeature provider: every boolean flag is `true`, everything else resolves to the default. */
class FakeOpenFeatureProvider : FeatureProvider {
    override fun getMetadata(): Metadata = Metadata { "fake" }

    private fun <T : Any> resolved(value: T) =
        ProviderEvaluation
            .builder<T>()
            .value(value)
            .reason(Reason.STATIC.name)
            .build()

    override fun getBooleanEvaluation(
        key: String,
        default: Boolean,
        ctx: EvaluationContext?,
    ) = resolved(true)

    override fun getStringEvaluation(
        key: String,
        default: String,
        ctx: EvaluationContext?,
    ) = resolved(default)

    override fun getIntegerEvaluation(
        key: String,
        default: Int,
        ctx: EvaluationContext?,
    ) = resolved(default)

    override fun getDoubleEvaluation(
        key: String,
        default: Double,
        ctx: EvaluationContext?,
    ) = resolved(default)

    override fun getObjectEvaluation(
        key: String,
        default: Value,
        ctx: EvaluationContext?,
    ) = resolved(default)
}

class FakeManaged : OpenFeatureManagedProvider {
    override val featureProvider: FeatureProvider = FakeOpenFeatureProvider()
    override val providerId: String = "fake"
    val closes = AtomicInteger()

    override fun close() {
        closes.incrementAndGet()
    }
}

class FakeFactory : FeatureProviderFactory<FakeConfig> {
    val created = mutableListOf<FakeManaged>()

    override fun create(configuration: FakeConfig): ManagedFeatureProvider = FakeManaged().also { created += it }
}

fun runtimeFactory(factory: FakeFactory): FeatureToggleRuntimeFactory =
    FeatureToggleRuntimeFactory
        .builder()
        .register(factory)
        .openFeatureApi(OpenFeatureAPI.createIsolated())
        .build()
