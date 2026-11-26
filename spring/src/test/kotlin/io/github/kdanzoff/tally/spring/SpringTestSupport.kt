package io.github.kdanzoff.tally.spring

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

/** Provider configuration of the fake provider. */
class FakeConfig(
    val initFailure: Exception? = null,
) : ProviderConfiguration

/** Minimal OpenFeature provider: every boolean flag is `true`, everything else resolves to the default. */
class FakeOpenFeatureProvider(
    private val initFailure: Exception?,
) : FeatureProvider {
    override fun getMetadata(): Metadata = Metadata { "fake" }

    override fun initialize(
        evaluationContext: EvaluationContext?,
        domain: String?,
    ) {
        initFailure?.let { throw it }
    }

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

/** Managed wrapper that counts closes. */
class FakeManaged(
    override val featureProvider: FeatureProvider,
) : OpenFeatureManagedProvider {
    override val providerId: String = "fake"
    val closes = AtomicInteger()

    override fun close() {
        closes.incrementAndGet()
    }
}

/** Factory that remembers every provider it created. */
class FakeFactory : FeatureProviderFactory<FakeConfig> {
    val created = mutableListOf<FakeManaged>()

    override fun create(configuration: FakeConfig): ManagedFeatureProvider =
        FakeManaged(FakeOpenFeatureProvider(configuration.initFailure)).also { created += it }
}

/** A runtime factory bound to its own isolated OpenFeature API. */
fun runtimeFactory(factory: FakeFactory): FeatureToggleRuntimeFactory =
    FeatureToggleRuntimeFactory
        .builder()
        .register(factory)
        .openFeatureApi(OpenFeatureAPI.createIsolated())
        .build()
