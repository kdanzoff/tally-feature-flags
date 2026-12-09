package io.github.kdanzoff.tally.provider.posthog

import com.posthog.server.PostHogInterface
import com.posthog.server.openfeature.PostHogProvider
import com.posthog.server.openfeature.PostHogProviderOptions
import dev.openfeature.sdk.FeatureProvider
import io.github.kdanzoff.tally.openfeature.spi.OpenFeatureManagedProvider
import org.slf4j.LoggerFactory
import java.util.concurrent.atomic.AtomicBoolean

/**
 * PostHog-backed [OpenFeatureManagedProvider]. It owns the PostHog client AND the OpenFeature `PostHogProvider` built on it.
 *
 * Why the explicit [close]: the upstream provider's `shutdown()` deliberately does NOT close the PostHog client, so the
 * client's event queue thread, flag cache and OkHttp dispatcher would leak. [close] closes the client exactly once and is
 * idempotent and thread-safe. After the client is closed the PostHog SDK itself would still answer evaluations remotely; the
 * runtime's own CLOSED state is what makes evaluations return the caller default.
 *
 * Context mapping (done by the upstream provider, asserted by this module's tests): the targeting key is the PostHog
 * distinct id; the reserved attributes `groups` (group type to group key) and `groupProperties` (group type to properties)
 * are sent as PostHog `groups` / `group_properties`; every other attribute becomes a PostHog person property.
 *
 * Type limits: boolean = flag enabled; string = multivariate variant key; int/long/double = variant key parsed as a number
 * (a non-numeric key yields the caller default); object = flag payload that must be a JSON object or array (a scalar payload is
 * not readable). A transport failure is reported as a missing flag and yields the caller default.
 *
 * PostHog's own SDK logger is a no-op and not configurable; the failures it hides surface through the
 * runtime's evaluation logging (ADR 0007).
 *
 * Instances are created by `PostHogFeatureProviderFactory`.
 */
public class PostHogManagedFeatureProvider internal constructor(
    private val client: PostHogInterface,
    defaultDistinctId: String?,
) : OpenFeatureManagedProvider {
    private val closed = AtomicBoolean(false)

    override val providerId: String = PROVIDER_ID

    override val featureProvider: FeatureProvider =
        PostHogProvider(client, PostHogProviderOptions.builder().defaultDistinctId(defaultDistinctId).build())
            .also { logger.debug("PostHog OpenFeature provider created (remote evaluation)") }

    /** Closes the PostHog client (flushes its queue, stops its threads). Idempotent. */
    override fun close() {
        if (closed.compareAndSet(false, true)) {
            logger.debug("Closing the PostHog client (flushes its queue, stops its threads)")
            try {
                client.close()
                logger.info("PostHog client closed")
            } catch (
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                logger.warn("Closing the PostHog client failed", e)
                throw e
            }
        }
    }

    public companion object {
        private val logger = LoggerFactory.getLogger(PostHogManagedFeatureProvider::class.java)

        /** Value of [providerId]. */
        public const val PROVIDER_ID: String = "posthog"
    }
}
