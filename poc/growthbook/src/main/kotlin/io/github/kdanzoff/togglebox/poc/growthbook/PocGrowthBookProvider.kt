package io.github.kdanzoff.togglebox.poc.growthbook

import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import dev.openfeature.sdk.ErrorCode
import dev.openfeature.sdk.EvaluationContext
import dev.openfeature.sdk.FeatureProvider
import dev.openfeature.sdk.Metadata
import dev.openfeature.sdk.ProviderEvaluation
import dev.openfeature.sdk.Reason
import dev.openfeature.sdk.Value
import growthbook.sdk.java.model.FeatureResult
import growthbook.sdk.java.model.FeatureResultSource
import growthbook.sdk.java.multiusermode.GrowthBookClient
import growthbook.sdk.java.multiusermode.configurations.UserContext
import java.time.Instant
import java.util.concurrent.atomic.AtomicBoolean

/**
 * THROWAWAY POC provider (E2 #21): OpenFeature Java FeatureProvider on top of the stateless multi-user
 * GrowthBook Java SDK client. Evaluation never mutates shared state: a fresh [UserContext] is built per call.
 * The provider owns [client] and shuts it down (idempotently) in [shutdown].
 */
class PocGrowthBookProvider(
    private val client: GrowthBookClient,
    private val name: String = "growthbook-poc",
    private val initTimeoutNote: String = "blocking initialize()",
) : FeatureProvider {
    private val closed = AtomicBoolean(false)

    @Volatile
    private var ready = false

    override fun getMetadata(): Metadata = Metadata { name }

    override fun isDomainScoped(): Boolean = true

    override fun initialize(
        evaluationContext: EvaluationContext?,
        domain: String?,
    ) {
        // GrowthBookClient.initialize() blocks on the first fetch and returns false (never throws) on failure.
        if (!client.initialize()) {
            error("GrowthBook client failed to initialize ($initTimeoutNote)")
        }
        ready = true
    }

    override fun shutdown() {
        if (closed.compareAndSet(false, true)) {
            client.shutdown()
            ready = false
        }
    }

    override fun getBooleanEvaluation(
        key: String,
        default: Boolean,
        ctx: EvaluationContext?,
    ) = eval(key, Boolean::class.javaObjectType, default, ctx) { it }

    override fun getStringEvaluation(
        key: String,
        default: String,
        ctx: EvaluationContext?,
    ) = eval(key, String::class.java, default, ctx) { it }

    override fun getIntegerEvaluation(
        key: String,
        default: Int,
        ctx: EvaluationContext?,
    ) = eval(key, Number::class.java, default, ctx) { it.toInt() }

    override fun getDoubleEvaluation(
        key: String,
        default: Double,
        ctx: EvaluationContext?,
    ) = eval(key, Number::class.java, default, ctx) { it.toDouble() }

    override fun getObjectEvaluation(
        key: String,
        default: Value,
        ctx: EvaluationContext?,
    ) = eval(key, Any::class.java, default, ctx) { toValue(it) }

    private fun <T : Any, R : Any> eval(
        key: String,
        type: Class<T>,
        default: R,
        ctx: EvaluationContext?,
        map: (T) -> R,
    ): ProviderEvaluation<R> {
        if (closed.get() || !ready) {
            return error(default, ErrorCode.PROVIDER_NOT_READY, "provider not ready")
        }
        return try {
            // FeatureResult.value is erased: numbers arrive as Double whatever Class<T> is requested.
            val result: FeatureResult<Any> = client.evalFeature(key, Any::class.java, toUserContext(ctx))
            val raw = result.value
            if (result.source == FeatureResultSource.UNKNOWN_FEATURE) {
                error(default, ErrorCode.FLAG_NOT_FOUND, "unknown feature")
            } else if (!typeMatches(raw, type, default)) {
                error(default, ErrorCode.TYPE_MISMATCH, "got ${raw?.javaClass?.simpleName}")
            } else {
                ProviderEvaluation
                    .builder<R>()
                    .value(map(type.cast(raw)))
                    .reason(reason(result.source))
                    .build()
            }
        } catch (
            @Suppress("TooGenericExceptionCaught") e: RuntimeException,
        ) {
            // Provider contract: never throw from an evaluation; the caller default is authoritative.
            error(default, ErrorCode.GENERAL, e.javaClass.simpleName)
        }
    }

    private fun typeMatches(
        raw: Any?,
        type: Class<*>,
        default: Any,
    ): Boolean = raw != null && type.isInstance(raw) && (type != Number::class.java || integralOk(raw, default))

    /** For Int evaluations, a fractional number is a type mismatch rather than silent truncation. */
    private fun integralOk(
        raw: Any,
        default: Any,
    ): Boolean = default !is Int || (raw as Number).toDouble().let { it == Math.rint(it) && Math.abs(it) <= Int.MAX_VALUE }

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

    private fun toUserContext(ctx: EvaluationContext?): UserContext {
        val attrs = JsonObject()
        ctx?.asObjectMap()?.forEach { (k, v) -> attrs.add(k, GSON.toJsonTree(plain(v))) }
        ctx?.targetingKey?.let { attrs.addProperty("id", it) }
        return UserContext.builder().attributes(attrs).build()
    }

    private fun plain(v: Any?): Any? =
        when (v) {
            is Instant -> v.toString()
            is Map<*, *> -> v.mapValues { plain(it.value) }
            is List<*> -> v.map { plain(it) }
            else -> v
        }

    private fun toValue(raw: Any): Value {
        val json: JsonElement = GSON.toJsonTree(raw)
        return fromJson(json)
    }

    private fun fromJson(e: JsonElement): Value =
        when {
            e.isJsonNull -> Value()
            e.isJsonPrimitive && e.asJsonPrimitive.isBoolean -> Value(e.asBoolean)
            e.isJsonPrimitive && e.asJsonPrimitive.isNumber -> Value(e.asDouble)
            e.isJsonPrimitive -> Value(e.asString)
            e.isJsonArray -> Value(e.asJsonArray.map { fromJson(it) })
            else ->
                Value(
                    dev.openfeature.sdk.MutableStructure(
                        e.asJsonObject.entrySet().associate { it.key to fromJson(it.value) },
                    ),
                )
        }

    private companion object {
        val GSON = Gson()
    }
}
