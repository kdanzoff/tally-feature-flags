package io.github.kdanzoff.tally.openfeature

import dev.openfeature.sdk.ErrorCode
import dev.openfeature.sdk.EvaluationContext
import dev.openfeature.sdk.FeatureProvider
import dev.openfeature.sdk.Metadata
import dev.openfeature.sdk.ProviderEvaluation
import dev.openfeature.sdk.Reason
import dev.openfeature.sdk.Value
import io.github.kdanzoff.tally.openfeature.adapter.OpenFeatureManagedProvider
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Scriptable OpenFeature provider for tests. */
class ScriptedProvider(
    private val name: String = "scripted",
    private val initDelayMillis: Long = 0,
    private val initFailure: Exception? = null,
    private val errorCode: ErrorCode? = null,
    private val resolver: (String, EvaluationContext?) -> Any? = { _, _ -> null },
) : FeatureProvider {
    val shutdowns = AtomicInteger()
    val shutdownLatch = CountDownLatch(1)

    override fun getMetadata(): Metadata = Metadata { name }

    override fun initialize(
        evaluationContext: EvaluationContext?,
        domain: String?,
    ) {
        if (initDelayMillis > 0) Thread.sleep(initDelayMillis)
        initFailure?.let { throw it }
    }

    override fun shutdown() {
        shutdowns.incrementAndGet()
        shutdownLatch.countDown()
    }

    private fun <T : Any> eval(
        key: String,
        default: T,
        ctx: EvaluationContext?,
        convert: (Any) -> T?,
    ): ProviderEvaluation<T> {
        if (errorCode != null) {
            return ProviderEvaluation
                .builder<T>()
                .value(default)
                .reason(Reason.ERROR.name)
                .errorCode(errorCode)
                .errorMessage("secret-provider-text")
                .build()
        }
        val raw = resolver(key, ctx)
        val converted = raw?.let(convert)
        return if (converted == null) {
            ProviderEvaluation
                .builder<T>()
                .value(default)
                .reason(Reason.DEFAULT.name)
                .build()
        } else {
            ProviderEvaluation
                .builder<T>()
                .value(converted)
                .reason(Reason.TARGETING_MATCH.name)
                .build()
        }
    }

    override fun getBooleanEvaluation(
        key: String,
        default: Boolean,
        ctx: EvaluationContext?,
    ) = eval(key, default, ctx) { it as? Boolean }

    override fun getStringEvaluation(
        key: String,
        default: String,
        ctx: EvaluationContext?,
    ) = eval(key, default, ctx) { it as? String }

    override fun getIntegerEvaluation(
        key: String,
        default: Int,
        ctx: EvaluationContext?,
    ) = eval(key, default, ctx) { (it as? Number)?.toInt() }

    override fun getDoubleEvaluation(
        key: String,
        default: Double,
        ctx: EvaluationContext?,
    ) = eval(key, default, ctx) { (it as? Number)?.toDouble() }

    override fun getObjectEvaluation(
        key: String,
        default: Value,
        ctx: EvaluationContext?,
    ) = eval(key, default, ctx) { it as? Value }
}

/** Managed provider counting closes. */
class TestManaged(
    override val featureProvider: FeatureProvider,
    private val closeFailure: RuntimeException? = null,
) : OpenFeatureManagedProvider {
    override val providerId: String = "test"
    val closes = AtomicInteger()

    override fun close() {
        closes.incrementAndGet()
        closeFailure?.let { throw it }
    }
}

fun CountDownLatch.awaitOk(): Boolean = await(10, TimeUnit.SECONDS)
