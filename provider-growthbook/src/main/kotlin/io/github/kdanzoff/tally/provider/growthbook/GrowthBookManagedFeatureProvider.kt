package io.github.kdanzoff.tally.provider.growthbook

import dev.openfeature.sdk.FeatureProvider
import growthbook.sdk.java.multiusermode.GrowthBookClient
import growthbook.sdk.java.multiusermode.configurations.Options
import growthbook.sdk.java.repository.FeatureRefreshStrategy
import io.github.kdanzoff.tally.openfeature.spi.OpenFeatureManagedProvider
import org.slf4j.LoggerFactory
import java.time.Duration

/**
 * Owns one [GrowthBookClient] and the OpenFeature provider evaluating on it (`providerId = "growthbook"`). Internal: created by
 * `GrowthBookFeatureProviderFactory`, never loaded unless the GrowthBook SDK is on the classpath.
 *
 * [close] is idempotent and stops the client together with its background polling thread.
 */
internal class GrowthBookManagedFeatureProvider(
    client: GrowthBookClient,
    initializationTimeout: Duration,
) : OpenFeatureManagedProvider {
    override val providerId: String = PROVIDER_ID

    override val featureProvider: FeatureProvider = GrowthBookFeatureProvider(client, initializationTimeout)

    override fun close() = featureProvider.shutdown()

    internal companion object {
        const val PROVIDER_ID: String = "growthbook"
        private val logger = LoggerFactory.getLogger(GrowthBookManagedFeatureProvider::class.java)

        /** Builds the SDK client (not yet fetching) for [configuration]. SDK types are touched only from this class. */
        fun create(configuration: GrowthBookFeatureProviderConfiguration): GrowthBookManagedFeatureProvider {
            val options =
                Options
                    .builder()
                    .apiHost(configuration.apiHost.trimEnd('/'))
                    .clientKey(configuration.clientKey)
                    .decryptionKey(configuration.decryptionKey)
                    .refreshStrategy(FeatureRefreshStrategy.STALE_WHILE_REVALIDATE)
                    .swrTtlSeconds(configuration.refreshInterval.seconds.toInt())
                    .isCacheDisabled(true)
                    .build()
            // Host and timings only: never the client key or the decryption key.
            logger.debug(
                "Creating the GrowthBook client (apiHost {}, refresh interval {}, request timeout {})",
                configuration.apiHost,
                configuration.refreshInterval,
                configuration.requestTimeout,
            )
            return GrowthBookManagedFeatureProvider(GrowthBookClient(options), configuration.requestTimeout)
        }
    }
}
