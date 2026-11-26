package io.github.kdanzoff.tally.provider.posthog.configuration

import com.posthog.server.PostHog
import com.posthog.server.PostHogConfig
import io.github.kdanzoff.tally.core.application.port.FeatureProviderFactory
import io.github.kdanzoff.tally.core.application.port.ManagedFeatureProvider
import io.github.kdanzoff.tally.core.domain.exception.FeatureToggleInitializationException
import io.github.kdanzoff.tally.provider.posthog.lifecycle.PostHogManagedProvider

/**
 * Creates a [PostHogManagedProvider] (one PostHog client per call) from a [PostHogProviderConfiguration]. Register it
 * explicitly: `FeatureToggleRuntimeFactory.builder().register(PostHogProviderFactory())`. Stateless and thread-safe.
 */
public class PostHogProviderFactory : FeatureProviderFactory<PostHogProviderConfiguration> {
    /**
     * Creates the PostHog client with remote evaluation only (no flag preloading, no local evaluation, no uncaught-exception
     * capture) and wraps it.
     *
     * @throws FeatureToggleInitializationException if the client cannot be created (the message never contains the key).
     */
    override fun create(configuration: PostHogProviderConfiguration): ManagedFeatureProvider {
        val client =
            try {
                PostHog.with(
                    PostHogConfig
                        .builder(configuration.projectApiKey)
                        .host(configuration.host)
                        .preloadFeatureFlags(false)
                        .sendFeatureFlagEvent(configuration.sendFeatureFlagEvents)
                        .build(),
                )
            } catch (
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                throw FeatureToggleInitializationException("Could not create the PostHog client", e)
            }
        return try {
            PostHogManagedProvider(client, configuration.defaultDistinctId)
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            runCatching { client.close() }.onFailure(e::addSuppressed)
            throw FeatureToggleInitializationException("Could not create the PostHog provider", e)
        }
    }
}
