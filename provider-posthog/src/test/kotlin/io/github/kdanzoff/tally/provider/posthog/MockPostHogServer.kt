package io.github.kdanzoff.tally.provider.posthog

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import io.github.kdanzoff.tally.openfeature.contract.ContractBackend
import io.github.kdanzoff.tally.openfeature.contract.ContractFlags
import io.github.kdanzoff.tally.openfeature.contract.ContractFlags.Companion.ATTRIBUTE_PLAN
import io.github.kdanzoff.tally.openfeature.contract.ContractFlags.Companion.KEY_COLOR
import io.github.kdanzoff.tally.openfeature.contract.ContractFlags.Companion.KEY_ENABLED
import io.github.kdanzoff.tally.openfeature.contract.ContractFlags.Companion.KEY_LIMIT
import io.github.kdanzoff.tally.openfeature.contract.ContractFlags.Companion.KEY_PAYLOAD
import io.github.kdanzoff.tally.openfeature.contract.ContractFlags.Companion.KEY_PLAN
import io.github.kdanzoff.tally.openfeature.contract.ContractFlags.Companion.KEY_RATIO
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.GZIPInputStream

/**
 * PostHog server double serving one [ContractFlags] set. Endpoints verified from the SDK (posthog 6.49.1 / 7.1.1 PostHogApi):
 * `POST /flags/?v=2` (evaluation), `POST /batch/` (events); everything else answers `{}`.
 *
 * How each [ContractFlags] key is encoded as a PostHog flag (PostHog can only express numbers as variant keys and objects as
 * payloads, see the `NUMBER_ONLY_FROM_VARIANT` deviation):
 * - [KEY_ENABLED]: `enabled = flags.enabled`, no variant.
 * - [KEY_COLOR]: enabled, variant key = `flags.color`.
 * - [KEY_LIMIT] / [KEY_RATIO]: enabled, variant key = the number rendered as text (`"42"`, `"2.5"`); the provider parses it.
 * - [KEY_PAYLOAD]: enabled, no variant, flag payload = `flags.payload` serialised as a JSON object.
 * - [KEY_PLAN]: enabled, variant key = `flags.planValueFor(person_properties.plan)`. The distinct id never influences it.
 * - `contract-missing` (and any other key) is simply absent from the response, which the SDK reports as flag not found.
 *
 * [breakTransport] makes every further request answer HTTP 500.
 */
class MockPostHogServer(
    private val flags: ContractFlags = ContractFlags(),
) : ContractBackend {
    private val gson = Gson()
    private val executor = Executors.newFixedThreadPool(THREADS)
    private val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
    private val failureStatus = AtomicInteger(0)
    private val stopped = AtomicBoolean(false)

    /** Bodies of every `/flags` request, in arrival order. */
    val flagRequests = CopyOnWriteArrayList<JsonObject>()

    val host: String get() = "http://127.0.0.1:${server.address.port}"

    init {
        server.executor = executor
        server.createContext("/") { ex ->
            try {
                handle(ex)
            } finally {
                ex.close()
            }
        }
        server.start()
    }

    override fun breakTransport() {
        failureStatus.set(HTTP_SERVER_ERROR)
    }

    /** Every further request answers HTTP 401, like PostHog does for an unknown project API key. */
    fun rejectCredentials() {
        failureStatus.set(HTTP_UNAUTHORIZED)
    }

    override fun close() {
        if (stopped.compareAndSet(false, true)) {
            server.stop(0)
            executor.shutdownNow()
        }
    }

    private fun readBody(ex: HttpExchange): String {
        val raw = ex.requestBody.use { it.readBytes() }
        val bytes = if (ex.requestHeaders.getFirst("Content-Encoding") == "gzip") GZIPInputStream(raw.inputStream()).readBytes() else raw
        return String(bytes, Charsets.UTF_8)
    }

    private fun handle(ex: HttpExchange) {
        val path = ex.requestURI.path
        val request = readBody(ex)
        val failure = failureStatus.get()
        if (failure != 0) {
            ex.sendResponseHeaders(failure, -1)
            return
        }
        val body =
            if (path.startsWith("/flags")) {
                val req = gson.fromJson(request, JsonObject::class.java)
                flagRequests.add(req)
                gson.toJson(flagsResponse(req))
            } else if (path.startsWith("/batch")) {
                """{"status":1}"""
            } else {
                "{}"
            }
        val bytes = body.toByteArray()
        ex.responseHeaders.add("Content-Type", "application/json")
        ex.sendResponseHeaders(HTTP_OK, bytes.size.toLong())
        ex.responseBody.use { it.write(bytes) }
    }

    private fun flag(
        key: String,
        enabled: Boolean = true,
        variant: String? = null,
        payload: String? = null,
    ): Map<String, Any?> =
        mapOf(
            "key" to key,
            "enabled" to enabled,
            "variant" to variant,
            "metadata" to mapOf("id" to 1, "version" to 1, "payload" to payload),
            "reason" to mapOf("code" to "condition_match", "description" to "mock", "condition_index" to 0),
        )

    private fun flagsResponse(req: JsonObject): Map<String, Any?> {
        val plan = req.getAsJsonObject("person_properties")?.get(ATTRIBUTE_PLAN)?.asString
        val all =
            listOf(
                flag(KEY_ENABLED, enabled = flags.enabled),
                flag(KEY_COLOR, variant = flags.color),
                flag(KEY_LIMIT, variant = flags.limit.toString()),
                flag(KEY_RATIO, variant = flags.ratio.toString()),
                flag(KEY_PAYLOAD, payload = gson.toJson(flags.payload)),
                flag(KEY_PLAN, variant = flags.planValueFor(plan)),
            )
        val requested = req.getAsJsonArray("flag_keys_to_evaluate")?.map { it.asString }?.toSet()
        val selected = all.filter { requested == null || it["key"] in requested }
        return mapOf(
            "flags" to selected.associateBy { it["key"] as String },
            "errorsWhileComputingFlags" to false,
            "requestId" to "req-1",
            "evaluatedAt" to System.currentTimeMillis(),
        )
    }

    private companion object {
        const val THREADS = 16
        const val HTTP_OK = 200
        const val HTTP_SERVER_ERROR = 500
        const val HTTP_UNAUTHORIZED = 401
    }
}
