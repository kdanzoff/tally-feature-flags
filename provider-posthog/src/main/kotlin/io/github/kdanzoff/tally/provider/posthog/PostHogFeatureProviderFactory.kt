package io.github.kdanzoff.tally.provider.posthog

import com.posthog.server.PostHog
import com.posthog.server.PostHogConfig
import io.github.kdanzoff.tally.core.FeatureToggleInitializationException
import io.github.kdanzoff.tally.core.spi.FeatureProviderFactory
import io.github.kdanzoff.tally.core.spi.ManagedFeatureProvider
import org.slf4j.LoggerFactory

/**
 * Creates a [PostHogManagedFeatureProvider] (one PostHog client per call) from a [PostHogFeatureProviderConfiguration]. Register it
 * explicitly: `OpenFeatureToggleRuntimeFactory.builder().register(PostHogFeatureProviderFactory())`. Stateless and thread-safe.
 */
public class PostHogFeatureProviderFactory : FeatureProviderFactory<PostHogFeatureProviderConfiguration> {
    /**
     * Creates the PostHog client with remote evaluation only (no flag preloading, no local evaluation, no uncaught-exception
     * capture) and wraps it.
     *
     * @throws FeatureToggleInitializationException if the client cannot be created (the message never contains the key).
     */
    override fun create(configuration: PostHogFeatureProviderConfiguration): ManagedFeatureProvider {
        logger.debug(
            "Creating the PostHog client (host {}, sendFeatureFlagEvents={}, default distinct id {})",
            configuration.host,
            configuration.sendFeatureFlagEvents,
            if (configuration.defaultDistinctId == null) "unset" else "set",
        )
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
                logger.error("Could not create the PostHog client (host {})", configuration.host, e)
                throw FeatureToggleInitializationException("Could not create the PostHog client", e)
            }
        return try {
            PostHogManagedFeatureProvider(client, configuration.defaultDistinctId).also {
                // Never the project API key and never a distinct id.
                logger.info("PostHog client created (host {})", configuration.host)
            }
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            runCatching { client.close() }.onFailure(e::addSuppressed)
            logger.error("Could not create the PostHog provider", e)
            throw FeatureToggleInitializationException("Could not create the PostHog provider", e)
        }
    }

    private companion object {
        private val logger = LoggerFactory.getLogger(PostHogFeatureProviderFactory::class.java)
    }
}
