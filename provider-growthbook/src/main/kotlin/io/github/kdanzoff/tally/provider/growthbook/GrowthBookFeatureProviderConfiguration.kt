package io.github.kdanzoff.tally.provider.growthbook

import io.github.kdanzoff.tally.core.FeatureToggleInitializationException
import io.github.kdanzoff.tally.core.spi.FeatureProviderConfiguration
import java.net.URI
import java.time.Duration

/**
 * Configuration of the GrowthBook provider. A final class (not a data class) so settings can be added compatibly: use the
 * constructors for the common cases or [builder] / [toBuilder]. Validation failures throw
 * [FeatureToggleInitializationException]; messages never contain the keys. [toString] redacts [clientKey] and [decryptionKey].
 *
 * @property clientKey GrowthBook SDK client key (non blank). Features are fetched from `<apiHost>/api/features/<clientKey>`.
 * @property apiHost base URL of the GrowthBook CDN / API, an absolute `http` or `https` URL.
 * @property decryptionKey key for encrypted feature payloads, or `null` when the payload is not encrypted.
 * @property refreshInterval how often features are refreshed in the background (the SDK's stale-while-revalidate TTL). The SDK
 *   works in whole seconds: at least one second, fractions are truncated.
 * @property requestTimeout upper bound for the initial feature fetch performed by `initialize`. The GrowthBook SDK offers no
 *   per-request socket timeout, so this bounds the wait (including the SDK's own retries); background refreshes are not bounded by it.
 */
public class GrowthBookFeatureProviderConfiguration internal constructor(
    public val clientKey: String,
    public val apiHost: String,
    public val decryptionKey: String?,
    public val refreshInterval: Duration,
    public val requestTimeout: Duration,
) : FeatureProviderConfiguration {
    init {
        validate(clientKey.isNotBlank()) { "GrowthBook clientKey must not be blank" }
        validate(decryptionKey == null || decryptionKey.isNotBlank()) { "GrowthBook decryptionKey must be null or non blank" }
        validate(isHttpUrl(apiHost)) { "GrowthBook apiHost must be an absolute http or https URL" }
        validate(refreshInterval >= MIN_REFRESH_INTERVAL && refreshInterval.seconds <= Int.MAX_VALUE) {
            "GrowthBook refreshInterval must be between 1 second and ${Int.MAX_VALUE} seconds"
        }
        validate(!requestTimeout.isZero && !requestTimeout.isNegative) { "GrowthBook requestTimeout must be positive" }
    }

    /** Uses the GrowthBook cloud CDN ([DEFAULT_API_HOST]) and default settings. */
    public constructor(clientKey: String) : this(clientKey, DEFAULT_API_HOST)

    /** Uses the API host [apiHost] and default settings. */
    public constructor(clientKey: String, apiHost: String) :
        this(clientKey, apiHost, null, DEFAULT_REFRESH_INTERVAL, DEFAULT_REQUEST_TIMEOUT)

    /** A builder pre-filled with this configuration's values. */
    public fun toBuilder(): Builder =
        Builder(clientKey)
            .apiHost(apiHost)
            .decryptionKey(decryptionKey)
            .refreshInterval(refreshInterval)
            .requestTimeout(requestTimeout)

    override fun equals(other: Any?): Boolean =
        this === other ||
            (
                other is GrowthBookFeatureProviderConfiguration &&
                    clientKey == other.clientKey &&
                    apiHost == other.apiHost &&
                    decryptionKey == other.decryptionKey &&
                    refreshInterval == other.refreshInterval &&
                    requestTimeout == other.requestTimeout
            )

    override fun hashCode(): Int = listOf(clientKey, apiHost, decryptionKey, refreshInterval, requestTimeout).hashCode()

    /** Never prints the client key or the decryption key. */
    override fun toString(): String {
        val decryption = if (decryptionKey == null) "null" else "***"
        return "GrowthBookFeatureProviderConfiguration(clientKey=***, apiHost=$apiHost, decryptionKey=$decryption, " +
            "refreshInterval=$refreshInterval, requestTimeout=$requestTimeout)"
    }

    /** Mutable builder; [build] validates. */
    public class Builder internal constructor(
        private val clientKey: String,
    ) {
        private var apiHost: String = DEFAULT_API_HOST
        private var decryptionKey: String? = null
        private var refreshInterval: Duration = DEFAULT_REFRESH_INTERVAL
        private var requestTimeout: Duration = DEFAULT_REQUEST_TIMEOUT

        /** Base URL of the GrowthBook CDN / API (default [DEFAULT_API_HOST]). */
        public fun apiHost(apiHost: String): Builder = apply { this.apiHost = apiHost }

        /** Key for encrypted feature payloads; `null` (default) when the payload is not encrypted. */
        public fun decryptionKey(decryptionKey: String?): Builder = apply { this.decryptionKey = decryptionKey }

        /** Background refresh interval, at least one second (default 60 s). */
        public fun refreshInterval(refreshInterval: Duration): Builder = apply { this.refreshInterval = refreshInterval }

        /** Upper bound for the initial feature fetch (default 10 s). */
        public fun requestTimeout(requestTimeout: Duration): Builder = apply { this.requestTimeout = requestTimeout }

        /** @throws FeatureToggleInitializationException if a value is invalid (the message never contains the keys). */
        public fun build(): GrowthBookFeatureProviderConfiguration =
            GrowthBookFeatureProviderConfiguration(clientKey, apiHost, decryptionKey, refreshInterval, requestTimeout)
    }

    public companion object {
        /** Default GrowthBook cloud CDN. */
        public const val DEFAULT_API_HOST: String = "https://cdn.growthbook.io"

        /** Default background refresh interval (the SDK default of 60 seconds). */
        public val DEFAULT_REFRESH_INTERVAL: Duration = Duration.ofSeconds(60)

        /** Default bound for the initial fetch. */
        public val DEFAULT_REQUEST_TIMEOUT: Duration = Duration.ofSeconds(10)

        private val MIN_REFRESH_INTERVAL: Duration = Duration.ofSeconds(1)

        /** Starts a builder for the client key [clientKey]. */
        @JvmStatic
        public fun builder(clientKey: String): Builder = Builder(clientKey)

        private fun isHttpUrl(value: String): Boolean =
            runCatching { URI(value) }
                .getOrNull()
                ?.let { it.scheme?.lowercase() in setOf("http", "https") && !it.host.isNullOrBlank() } == true
    }
}

private inline fun validate(
    condition: Boolean,
    message: () -> String,
) {
    if (!condition) throw FeatureToggleInitializationException(message())
}
