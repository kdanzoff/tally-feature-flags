package io.github.kdanzoff.tally.provider.growthbook.lifecycle

import dev.openfeature.sdk.FeatureProvider
import growthbook.sdk.java.multiusermode.GrowthBookClient
import growthbook.sdk.java.multiusermode.configurations.Options
import growthbook.sdk.java.repository.FeatureRefreshStrategy
import io.github.kdanzoff.tally.openfeature.adapter.OpenFeatureManagedProvider
import io.github.kdanzoff.tally.provider.growthbook.adapter.GrowthBookFeatureProvider
import io.github.kdanzoff.tally.provider.growthbook.configuration.GrowthBookProviderConfiguration
import java.time.Duration

/**
 * Owns one [GrowthBookClient] and the OpenFeature provider evaluating on it (`providerId = "growthbook"`). Internal: created by
 * `GrowthBookProviderFactory`, never loaded unless the GrowthBook SDK is on the classpath.
 *
 * [close] is idempotent and stops the client together with its background polling thread.
 */
internal class GrowthBookManagedProvider(
    client: GrowthBookClient,
    initializationTimeout: Duration,
) : OpenFeatureManagedProvider {
    override val providerId: String = PROVIDER_ID

    override val featureProvider: FeatureProvider = GrowthBookFeatureProvider(client, initializationTimeout)

    override fun close() = featureProvider.shutdown()

    internal companion object {
        const val PROVIDER_ID: String = "growthbook"

        /** Builds the SDK client (not yet fetching) for [configuration]. SDK types are touched only from this class. */
        fun create(configuration: GrowthBookProviderConfiguration): GrowthBookManagedProvider {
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
            return GrowthBookManagedProvider(GrowthBookClient(options), configuration.requestTimeout)
        }
    }
}
