package io.github.kdanzoff.tally.provider.posthog

import io.github.kdanzoff.tally.core.FeatureToggleInitializationException
import io.github.kdanzoff.tally.core.spi.FeatureProviderConfiguration
import java.net.URI

/**
 * Configuration of the PostHog provider (remote evaluation through the PostHog `/flags` endpoint).
 *
 * Validation failures throw [FeatureToggleInitializationException]; messages never contain the project API key.
 * [toString] redacts the key.
 *
 * @property projectApiKey PostHog project API key (token, `phc_...`). Must not be blank. Never logged.
 * @property host URL of your **self-hosted PostHog server**, an absolute `http`/`https` URL without credentials. Defaults to the
 *   PostHog US cloud ([DEFAULT_HOST]). To choose a PostHog Cloud region (EU, US) do not pass a host: use the secondary constructor
 *   taking a [PostHogRegion].
 * @property defaultDistinctId distinct id used when an evaluation context has no targeting key. When `null` (default) such
 *   evaluations return the caller default (OpenFeature `TARGETING_KEY_MISSING`). Must not be blank when set.
 * @property sendFeatureFlagEvents whether PostHog captures a `$feature_flag_called` event per evaluation (PostHog default: true).
 *
 * Limits of the underlying PostHog Java SDK (0.1.x), which Tally does not paper over:
 * - no request/connect timeout can be configured (the SDK's OkHttp defaults apply), so there is no `requestTimeout` property;
 * - numbers can only be read from a multivariate flag's variant key (for example variant `"42"`); a numeric payload is not
 *   readable;
 * - object values are the flag payload and must be a JSON object or array;
 * - an unreachable PostHog host does not fail initialization and is reported as a missing flag, so the caller default is returned.
 */
public data class PostHogFeatureProviderConfiguration(
    val projectApiKey: String,
    val host: String = DEFAULT_HOST,
    val defaultDistinctId: String? = null,
    val sendFeatureFlagEvents: Boolean = true,
) : FeatureProviderConfiguration {
    init {
        if (projectApiKey.isBlank()) {
            throw FeatureToggleInitializationException("PostHog project API key must not be blank")
        }
        validateHost(host)
        if (defaultDistinctId != null && defaultDistinctId.isBlank()) {
            throw FeatureToggleInitializationException("PostHog default distinct id must not be blank")
        }
    }

    /** Targets a PostHog cloud [region] instead of a raw host. */
    public constructor(
        projectApiKey: String,
        region: PostHogRegion,
        defaultDistinctId: String? = null,
        sendFeatureFlagEvents: Boolean = true,
    ) : this(projectApiKey, region.host, defaultDistinctId, sendFeatureFlagEvents)

    /** Redacts the project API key and the host path; never prints credentials. */
    override fun toString(): String =
        "PostHogFeatureProviderConfiguration(projectApiKey=<redacted>, host=$host, defaultDistinctId=" +
            "${if (defaultDistinctId == null) "null" else "<set>"}, sendFeatureFlagEvents=$sendFeatureFlagEvents)"

    public companion object {
        /** PostHog US cloud ingestion host (the PostHog SDK default). */
        public val DEFAULT_HOST: String = PostHogRegion.US.host

        private fun validateHost(host: String) {
            // URISyntaxException echoes the input, which could contain credentials: neither message nor cause is propagated.
            val uri = runCatching { URI(host) }.getOrNull()
            val scheme = uri?.scheme?.lowercase()
            val problem =
                when {
                    uri == null -> "PostHog host is not a valid URL"
                    (scheme != "http" && scheme != "https") || uri.host.isNullOrBlank() ->
                        "PostHog host must be an absolute http or https URL"
                    uri.userInfo != null -> "PostHog host must not contain credentials"
                    else -> null
                }
            if (problem != null) throw FeatureToggleInitializationException(problem)
        }
    }
}
