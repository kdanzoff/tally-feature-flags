package io.github.kdanzoff.togglebox.poc.growthbook

import com.sun.net.httpserver.HttpServer
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/** In-process stand-in for the GrowthBook CDN: serves `/api/features/{clientKey}` on loopback. No external network. */
class FeatureServer(
    initialPayload: String,
    private val clientKey: String = "sdk-poc",
) : AutoCloseable {
    private val payload = AtomicReference(initialPayload)
    val requests = AtomicInteger()

    @Volatile
    var delayMs: Long = 0
    private val server: HttpServer =
        HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply {
            createContext("/api/features/$clientKey") { ex ->
                requests.incrementAndGet()
                if (delayMs > 0) Thread.sleep(delayMs)
                val body = payload.get().toByteArray()
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.sendResponseHeaders(200, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
            start()
        }

    val apiHost: String get() = "http://127.0.0.1:${server.address.port}"
    val key: String get() = clientKey

    fun publish(newPayload: String) = payload.set(newPayload)

    override fun close() = server.stop(0)
}

object Payloads {
    /**
     * Rules make results depend on request attributes:
     * - plan-name: string by `plan` attribute
     * - plan-limit: int by `plan`;  plan-ratio: double by `plan`;  plan-enabled: boolean by `plan`
     * - plan-config: JSON object by `plan`
     * - rollout: 50% boolean rollout hashed on `id` (deterministic per targeting key)
     */
    val V1 =
        """
        {"status":200,"features":{
          "plan-name":{"defaultValue":"FREE","rules":[
            {"condition":{"plan":"pro"},"force":"PRO"},
            {"condition":{"plan":"team"},"force":"TEAM"}]},
          "plan-limit":{"defaultValue":10,"rules":[
            {"condition":{"plan":"pro"},"force":100},
            {"condition":{"plan":"team"},"force":500}]},
          "plan-ratio":{"defaultValue":0.1,"rules":[
            {"condition":{"plan":"pro"},"force":0.25},
            {"condition":{"plan":"team"},"force":0.75}]},
          "plan-enabled":{"defaultValue":false,"rules":[
            {"condition":{"plan":{"${'$'}in":["pro","team"]}},"force":true}]},
          "plan-config":{"defaultValue":{"tier":"free","seats":1,"tags":["a"]},"rules":[
            {"condition":{"plan":"pro"},"force":{"tier":"pro","seats":5,"tags":["a","b"]}}]},
          "rollout":{"defaultValue":false,"rules":[
            {"coverage":0.5,"hashAttribute":"id","seed":"poc-rollout","force":true}]}
        }}
        """.trimIndent()

    /** Same payload with changed defaults, to prove refresh/polling. */
    val V2 = V1.replace("\"defaultValue\":\"FREE\"", "\"defaultValue\":\"FREE-V2\"")

    val PLANS = listOf("free", "pro", "team")
    val EXPECTED_NAME = mapOf("free" to "FREE", "pro" to "PRO", "team" to "TEAM")
    val EXPECTED_LIMIT = mapOf("free" to 10, "pro" to 100, "team" to 500)
    val EXPECTED_RATIO = mapOf("free" to 0.1, "pro" to 0.25, "team" to 0.75)
    val EXPECTED_ENABLED = mapOf("free" to false, "pro" to true, "team" to true)
}
