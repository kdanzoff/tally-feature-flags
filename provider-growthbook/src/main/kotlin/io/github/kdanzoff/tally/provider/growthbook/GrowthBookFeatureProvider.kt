package io.github.kdanzoff.tally.provider.growthbook

import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import dev.openfeature.sdk.ErrorCode
import dev.openfeature.sdk.EvaluationContext
import dev.openfeature.sdk.FeatureProvider
import dev.openfeature.sdk.Metadata
import dev.openfeature.sdk.MutableStructure
import dev.openfeature.sdk.ProviderEvaluation
import dev.openfeature.sdk.Reason
import dev.openfeature.sdk.Value
import dev.openfeature.sdk.exceptions.GeneralError
import growthbook.sdk.java.model.FeatureResultSource
import growthbook.sdk.java.multiusermode.GrowthBookClient
import growthbook.sdk.java.multiusermode.configurations.UserContext
import org.slf4j.LoggerFactory
import java.time.Duration
import java.time.Instant
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.round

/**
 * OpenFeature Java [FeatureProvider] over ONE shared stateless [GrowthBookClient]. Internal: the SDK types never leave this module.
 *
 * Every evaluation builds a fresh [UserContext] and calls `GrowthBookClient.evalFeature(key, type, userContext)`; shared mutable
 * attributes (`setAttributes`, `setGlobalAttributes`) are never used, so concurrent evaluations cannot influence each other.
 *
 * - The targeting key becomes the GrowthBook attribute `id`; all other context entries become attributes of the same name.
 * - The SDK erases value types: numbers always arrive as `Double`. Integer evaluations accept only whole numbers within `Int`.
 * - Unknown feature -> `FLAG_NOT_FOUND`; wrong type -> `TYPE_MISMATCH`; not initialized, failed or closed -> `PROVIDER_NOT_READY`;
 *   any other failure -> `GENERAL`. The caller default is always returned together with an error.
 *
 * Logging (SLF4J API, ADR 0007): INFO when features are loaded, ERROR (with the cause) when initialization fails, WARN for the
 * first evaluation failure of a kind since the last success and DEBUG for repeats and for each evaluation outcome. Never the
 * client key, the decryption key, attribute values or the targeting key.
 */
internal class GrowthBookFeatureProvider(
    private val client: GrowthBookClient,
    private val initializationTimeout: Duration,
) : FeatureProvider {
    private val gson = Gson()
    private val closed = AtomicBoolean(false)

    @Volatile
    private var ready = false

    /** The failure kind already logged at WARN since the last success. */
    private val lastWarned = AtomicReference<String?>(null)

    override fun getMetadata(): Metadata = Metadata { PROVIDER_NAME }

    override fun isDomainScoped(): Boolean = true

    /**
     * Fetches the first feature payload and starts the background refresh, waiting at most [initializationTimeout]. On any
     * failure the client is shut down (its polling thread stops) and a [GeneralError] is thrown.
     */
    override fun initialize(
        evaluationContext: EvaluationContext?,
        domain: String?,
    ) {
        if (closed.get()) throw GeneralError("GrowthBook provider is closed")
        logger.debug("Loading GrowthBook features (timeout {})", initializationTimeout)
        val future = client.initializeAsync()
        val initialized =
            try {
                future.get(initializationTimeout.toMillis(), TimeUnit.MILLISECONDS)
            } catch (
                @Suppress("SwallowedException") _: TimeoutException,
            ) {
                future.cancel(true)
                fail(GeneralError("GrowthBook initialization timed out after $initializationTimeout"))
            } catch (e: ExecutionException) {
                fail(GeneralError("GrowthBook initialization failed: ${(e.cause ?: e).javaClass.simpleName}", e.cause ?: e))
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                future.cancel(true)
                fail(GeneralError("GrowthBook initialization interrupted", e))
            }
        // GrowthBookClient.initialize never throws; it reports an unreachable or invalid feature endpoint as `false`.
        if (initialized != true) fail(GeneralError("GrowthBook features could not be loaded (endpoint unreachable or payload invalid)"))
        ready = !closed.get()
        if (ready) logger.info("GrowthBook features loaded; background refresh started")
        if (!ready) throw GeneralError("GrowthBook provider was closed during initialization")
    }

    private fun fail(error: GeneralError): Nothing {
        logger.error("GrowthBook initialization failed: {}", error.message, error.cause)
        shutdown()
        throw error
    }

    /** Idempotent. Stops the SDK client, including its background polling thread. */
    override fun shutdown() {
        if (closed.compareAndSet(false, true)) {
            ready = false
            logger.debug("Shutting down the GrowthBook client (stops its refresh thread)")
            client.shutdown()
            logger.info("GrowthBook client shut down")
        }
    }

    override fun getBooleanEvaluation(
        key: String,
        default: Boolean,
        ctx: EvaluationContext?,
    ): ProviderEvaluation<Boolean> = evaluate(key, default, ctx) { it as? Boolean }

    override fun getStringEvaluation(
        key: String,
        default: String,
        ctx: EvaluationContext?,
    ): ProviderEvaluation<String> = evaluate(key, default, ctx) { it as? String }

    override fun getIntegerEvaluation(
        key: String,
        default: Int,
        ctx: EvaluationContext?,
    ): ProviderEvaluation<Int> = evaluate(key, default, ctx) { (it as? Number)?.toDouble()?.let(::wholeInt) }

    override fun getDoubleEvaluation(
        key: String,
        default: Double,
        ctx: EvaluationContext?,
    ): ProviderEvaluation<Double> = evaluate(key, default, ctx) { (it as? Number)?.toDouble() }

    override fun getObjectEvaluation(
        key: String,
        default: Value,
        ctx: EvaluationContext?,
    ): ProviderEvaluation<Value> = evaluate(key, default, ctx) { gson.toJsonTree(it).toValue() }

    /** [convert] returns `null` when the raw SDK value does not have the requested type. */
    private fun <R : Any> evaluate(
        key: String,
        default: R,
        ctx: EvaluationContext?,
        convert: (Any) -> R?,
    ): ProviderEvaluation<R> {
        if (closed.get() || !ready) {
            logger.debug("Feature '{}' requested while the GrowthBook provider is not ready", key)
            return error(default, ErrorCode.PROVIDER_NOT_READY, "provider not ready")
        }
        return try {
            // The requested Class is not validated by the SDK and the value is erased anyway: ask for Any and convert ourselves.
            val result = client.evalFeature(key, Any::class.java, ctx.asUserContext())
            val raw: Any? = result.value
            val converted = raw?.let(convert)
            when {
                result.source == FeatureResultSource.UNKNOWN_FEATURE -> error(default, ErrorCode.FLAG_NOT_FOUND, "unknown feature")
                converted == null -> error(default, ErrorCode.TYPE_MISMATCH, "value is ${raw?.javaClass?.simpleName ?: "null"}")
                else -> {
                    lastWarned.set(null)
                    logger.debug("GrowthBook evaluated feature '{}': source {}", key, result.source)
                    ProviderEvaluation
                        .builder<R>()
                        .value(converted)
                        .reason(reason(result.source))
                        .build()
                }
            }
        } catch (
            @Suppress("TooGenericExceptionCaught") e: RuntimeException,
        ) {
            // Provider contract: never throw from an evaluation; the caller default is authoritative. No message detail (may hold data).
            if (lastWarned.getAndSet(e.javaClass.name) != e.javaClass.name) {
                logger.warn(
                    "GrowthBook evaluation of feature '{}' failed; returning the caller default. Repeats are logged at DEBUG.",
                    key,
                    e,
                )
            } else {
                logger.debug("GrowthBook evaluation of feature '{}' failed; returning the caller default", key, e)
            }
            error(default, ErrorCode.GENERAL, e.javaClass.simpleName)
        }
    }

    private fun wholeInt(value: Double): Int? = value.takeIf { it == round(it) && it >= Int.MIN_VALUE && it <= Int.MAX_VALUE }?.toInt()

    private fun reason(source: FeatureResultSource?): String =
        when (source) {
            FeatureResultSource.FORCE -> Reason.TARGETING_MATCH.name
            FeatureResultSource.EXPERIMENT -> Reason.SPLIT.name
            else -> Reason.DEFAULT.name
        }

    private fun <R : Any> error(
        default: R,
        code: ErrorCode,
        message: String,
    ): ProviderEvaluation<R> =
        ProviderEvaluation
            .builder<R>()
            .value(default)
            .reason(Reason.ERROR.name)
            .errorCode(code)
            .errorMessage(message)
            .build()

    private fun EvaluationContext?.asUserContext(): UserContext {
        val attributes = JsonObject()
        this?.asObjectMap()?.forEach { (name, value) -> attributes.add(name, gson.toJsonTree(plain(value))) }
        this?.targetingKey?.let { attributes.addProperty(TARGETING_ATTRIBUTE, it) }
        return UserContext.builder().attributes(attributes).build()
    }

    private fun plain(value: Any?): Any? =
        when (value) {
            is Instant -> value.toString()
            is Map<*, *> -> value.mapValues { plain(it.value) }
            is List<*> -> value.map { plain(it) }
            else -> value
        }

    private fun JsonElement.toValue(): Value =
        when {
            isJsonNull -> Value()
            isJsonPrimitive && asJsonPrimitive.isBoolean -> Value(asBoolean)
            isJsonPrimitive && asJsonPrimitive.isNumber -> Value(asDouble)
            isJsonPrimitive -> Value(asString)
            isJsonArray -> Value(asJsonArray.map { it.toValue() })
            else -> Value(MutableStructure(asJsonObject.entrySet().associate { it.key to it.value.toValue() }))
        }

    internal companion object {
        private val logger = LoggerFactory.getLogger(GrowthBookFeatureProvider::class.java)

        const val PROVIDER_NAME: String = "growthbook"

        /** GrowthBook's conventional identifier attribute, receives the OpenFeature targeting key. */
        const val TARGETING_ATTRIBUTE: String = "id"
    }
}
