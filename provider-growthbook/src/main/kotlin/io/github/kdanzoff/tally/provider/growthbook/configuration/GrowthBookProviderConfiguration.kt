package io.github.kdanzoff.tally.provider.growthbook.configuration

import io.github.kdanzoff.tally.core.application.port.ProviderConfiguration
import io.github.kdanzoff.tally.core.domain.exception.FeatureToggleInitializationException
import java.net.URI
import java.time.Duration

/**
 * Configuration of the GrowthBook provider. Validation failures throw [FeatureToggleInitializationException]; messages never
 * contain the keys. [toString] redacts [clientKey] and [decryptionKey].
 *
 * @property clientKey GrowthBook SDK client key (non blank). Features are fetched from `<apiHost>/api/features/<clientKey>`.
 * @property apiHost base URL of the GrowthBook CDN / API, an absolute `http` or `https` URL.
 * @property decryptionKey key for encrypted feature payloads, or `null` when the payload is not encrypted.
 * @property refreshInterval how often features are refreshed in the background (the SDK's stale-while-revalidate TTL). The SDK
 *   works in whole seconds: at least one second, fractions are truncated.
 * @property requestTimeout upper bound for the initial feature fetch performed by `initialize`. The GrowthBook SDK offers no
 *   per-request socket timeout, so this bounds the wait (including the SDK's own retries); background refreshes are not bounded by it.
 */
public data class GrowthBookProviderConfiguration
    @JvmOverloads
    constructor(
        val clientKey: String,
        val apiHost: String = DEFAULT_API_HOST,
        val decryptionKey: String? = null,
        val refreshInterval: Duration = DEFAULT_REFRESH_INTERVAL,
        val requestTimeout: Duration = DEFAULT_REQUEST_TIMEOUT,
    ) : ProviderConfiguration {
        init {
            validate(clientKey.isNotBlank()) { "GrowthBook clientKey must not be blank" }
            validate(decryptionKey == null || decryptionKey.isNotBlank()) { "GrowthBook decryptionKey must be null or non blank" }
            validate(isHttpUrl(apiHost)) { "GrowthBook apiHost must be an absolute http or https URL" }
            validate(refreshInterval >= MIN_REFRESH_INTERVAL && refreshInterval.seconds <= Int.MAX_VALUE) {
                "GrowthBook refreshInterval must be between 1 second and ${Int.MAX_VALUE} seconds"
            }
            validate(!requestTimeout.isZero && !requestTimeout.isNegative) { "GrowthBook requestTimeout must be positive" }
        }

        /** Never prints the client key or the decryption key. */
        override fun toString(): String {
            val decryption = if (decryptionKey == null) "null" else "***"
            return "GrowthBookProviderConfiguration(clientKey=***, apiHost=$apiHost, decryptionKey=$decryption, " +
                "refreshInterval=$refreshInterval, requestTimeout=$requestTimeout)"
        }

        public companion object {
            /** Default GrowthBook cloud CDN. */
            public const val DEFAULT_API_HOST: String = "https://cdn.growthbook.io"

            /** Default background refresh interval (the SDK default of 60 seconds). */
            public val DEFAULT_REFRESH_INTERVAL: Duration = Duration.ofSeconds(60)

            /** Default bound for the initial fetch. */
            public val DEFAULT_REQUEST_TIMEOUT: Duration = Duration.ofSeconds(10)

            private val MIN_REFRESH_INTERVAL: Duration = Duration.ofSeconds(1)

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
