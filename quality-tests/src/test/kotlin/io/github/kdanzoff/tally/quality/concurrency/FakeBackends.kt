package io.github.kdanzoff.tally.quality.concurrency

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.GZIPInputStream

internal const val ECHO_USER = "echo-user"
internal const val ECHO_TENANT = "echo-tenant"
internal const val USERS = 64
internal const val TENANTS = 8

internal fun tenantName(index: Int) = "tenant-${Math.floorMod(index, TENANTS)}"

/** Value a backend with [prefix] must return for the user flag of the targeting key [user]. */
internal fun expectedUser(
    prefix: String,
    user: String,
) = "$prefix:u:$user"

/** Value a backend with [prefix] must return for the tenant flag of the attribute value [tenant]. */
internal fun expectedTenant(
    prefix: String,
    tenant: String,
) = "$prefix:t:$tenant"

private const val HTTP_OK = 200
private const val SERVER_THREADS = 32

/**
 * In-process PostHog `/flags` endpoint (same wire format as the provider module's `MockPostHogServer`, which lives in that
 * module's test sources and is not reachable from here). Every response is a pure function of the request, so any value that
 * does not match the caller's identity is proof of cross-talk:
 * - [ECHO_USER] answers `"<prefix>:u:<distinct_id>"`,
 * - [ECHO_TENANT] answers `"<prefix>:t:<person_properties.tenant>"`.
 */
internal class FakePostHog(
    private val prefix: String,
) : AutoCloseable {
    private val gson = Gson()
    private val executor = Executors.newFixedThreadPool(SERVER_THREADS)
    private val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
    val flagRequests = AtomicInteger()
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

    private fun body(ex: HttpExchange): String {
        val raw = ex.requestBody.use { it.readBytes() }
        val bytes = if (ex.requestHeaders.getFirst("Content-Encoding") == "gzip") GZIPInputStream(raw.inputStream()).readBytes() else raw
        return String(bytes, Charsets.UTF_8)
    }

    private fun handle(ex: HttpExchange) {
        val path = ex.requestURI.path
        val request = body(ex)
        val response =
            when {
                path.startsWith("/flags") -> {
                    flagRequests.incrementAndGet()
                    gson.toJson(flagsResponse(gson.fromJson(request, JsonObject::class.java)))
                }
                path.startsWith("/batch") -> """{"status":1}"""
                else -> "{}"
            }.toByteArray()
        ex.responseHeaders.add("Content-Type", "application/json")
        ex.sendResponseHeaders(HTTP_OK, response.size.toLong())
        ex.responseBody.use { it.write(response) }
    }

    private fun flag(
        key: String,
        variant: String,
    ) = mapOf(
        "key" to key,
        "enabled" to true,
        "variant" to variant,
        "metadata" to mapOf("id" to 1, "version" to 1, "payload" to null),
        "reason" to mapOf("code" to "condition_match", "description" to "fake", "condition_index" to 0),
    )

    private fun flagsResponse(req: JsonObject): Map<String, Any?> {
        val user = req.get("distinct_id")?.asString.orEmpty()
        val tenant =
            req
                .getAsJsonObject("person_properties")
                ?.get("tenant")
                ?.asString
                .orEmpty()
        val all = listOf(flag(ECHO_USER, expectedUser(prefix, user)), flag(ECHO_TENANT, expectedTenant(prefix, tenant)))
        val requested = req.getAsJsonArray("flag_keys_to_evaluate")?.map { it.asString }?.toSet()
        val selected = all.filter { requested == null || it["key"] in requested }
        return mapOf(
            "flags" to selected.associateBy { it["key"] as String },
            "errorsWhileComputingFlags" to false,
            "requestId" to "req-$prefix",
            "evaluatedAt" to System.currentTimeMillis(),
        )
    }

    override fun close() {
        server.stop(0)
        executor.shutdownNow()
    }
}

/**
 * In-process GrowthBook CDN (`/api/features/<key>`), the same approach as the provider module's `FeatureServer`. GrowthBook
 * cannot echo an attribute, so the features carry one forced rule per user id ([USERS] rules on `id`) and per tenant
 * ([TENANTS] rules on `tenant`); the unmatched default is `"<prefix>:none"`.
 */
internal class FakeGrowthBook(
    private val prefix: String,
    private val clientKey: String = "sdk-quality",
) : AutoCloseable {
    private val server: HttpServer =
        HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply {
            val payload = Gson().toJson(mapOf("status" to HTTP_OK, "features" to features())).toByteArray()
            executor = Executors.newFixedThreadPool(SERVER_THREADS)
            createContext("/api/features/$clientKey") { ex ->
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.sendResponseHeaders(HTTP_OK, payload.size.toLong())
                ex.responseBody.use { it.write(payload) }
            }
            start()
        }

    val key: String get() = clientKey
    val apiHost: String get() = "http://127.0.0.1:${server.address.port}"

    private fun features(): Map<String, Any> {
        val users = (0 until USERS).map { "user-$it" }
        val tenants = (0 until TENANTS).map { tenantName(it) }
        return mapOf(
            ECHO_USER to
                mapOf(
                    "defaultValue" to "$prefix:none",
                    "rules" to users.map { mapOf("condition" to mapOf("id" to it), "force" to expectedUser(prefix, it)) },
                ),
            ECHO_TENANT to
                mapOf(
                    "defaultValue" to "$prefix:none",
                    "rules" to tenants.map { mapOf("condition" to mapOf("tenant" to it), "force" to expectedTenant(prefix, it)) },
                ),
        )
    }

    override fun close() {
        (server.executor as java.util.concurrent.ExecutorService).shutdownNow()
        server.stop(0)
    }
}
