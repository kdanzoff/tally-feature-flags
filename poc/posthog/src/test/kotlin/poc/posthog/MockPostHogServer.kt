package poc.posthog

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.zip.GZIPInputStream

/**
 * Minimal PostHog server double. Endpoints verified from the SDK sources (posthog 7.1.1 PostHogApi):
 * `POST /flags/?v=2` (evaluation), `POST /batch/` (events), `GET /array/{token}/config`,
 * `GET /api/feature_flag/local_evaluation/` (local evaluation, must never be hit here).
 */
class MockPostHogServer(
    private val name: String,
) : AutoCloseable {
    private val gson = Gson()
    private val executor = Executors.newFixedThreadPool(16)
    private val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)

    val flagRequests = CopyOnWriteArrayList<JsonObject>()
    val eventBodies = CopyOnWriteArrayList<String>()
    val otherPaths = CopyOnWriteArrayList<String>()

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

    private fun readBody(ex: HttpExchange): String {
        val raw = ex.requestBody.use { it.readBytes() }
        val bytes =
            if (ex.requestHeaders.getFirst("Content-Encoding") == "gzip") {
                GZIPInputStream(raw.inputStream()).readBytes()
            } else {
                raw
            }
        return String(bytes, Charsets.UTF_8)
    }

    private fun handle(ex: HttpExchange) {
        val path = ex.requestURI.path
        val body =
            when {
                path.startsWith("/flags") -> {
                    val req = gson.fromJson(readBody(ex), JsonObject::class.java)
                    flagRequests.add(req)
                    gson.toJson(flagsResponse(req))
                }
                path.startsWith("/batch") || path.startsWith("/i/v0") || path.startsWith("/capture") -> {
                    eventBodies.add(readBody(ex))
                    """{"status":1}"""
                }
                else -> {
                    otherPaths.add(ex.requestMethod + " " + ex.requestURI)
                    "{}"
                }
            }
        val bytes = body.toByteArray()
        ex.responseHeaders.add("Content-Type", "application/json")
        ex.sendResponseHeaders(200, bytes.size.toLong())
        ex.responseBody.use { it.write(bytes) }
    }

    private fun flag(
        key: String,
        enabled: Boolean,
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
        val distinct = req.get("distinct_id").asString
        val groups = req.getAsJsonObject("groups")
        val groupProps = req.getAsJsonObject("group_properties")
        val personProps = req.getAsJsonObject("person_properties")
        val company = groups?.get("company")?.asString
        val tier = groupProps?.getAsJsonObject("company")?.get("tier")?.asString
        val plan = personProps?.get("plan")?.asString
        val all =
            listOf(
                flag("bool-on", true),
                flag("bool-off", false),
                flag("multi", true, "blue"),
                flag("who", true, "u:$distinct"),
                flag("tenant", true, "t:$name"),
                flag("num-int", true, "42"),
                flag("num-hex", true, "0x10"),
                flag("num-dbl", true, "3.5"),
                flag("num-bad", true, "abc"),
                flag("obj", true, null, """{"a":1,"b":[1,2,3],"c":{"d":"x"},"e":true,"f":null,"g":1.5,"h":9999999999}"""),
                flag("obj-with-variant", true, "v1", """{"who":"$distinct"}"""),
                flag("num-payload", true, null, "7"),
                flag("bad-payload", true, null, "{not json"),
                flag("group-flag", true, "g:$company|$tier"),
                flag("person-flag", true, "p:$plan"),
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

    override fun close() {
        server.stop(0)
        executor.shutdownNow()
    }
}
