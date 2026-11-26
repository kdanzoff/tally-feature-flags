package io.github.kdanzoff.tally.spring.boot4

import org.springframework.boot.context.properties.ConfigurationProperties
import java.time.Duration

/**
 * `tally.*` configuration properties (JavaBean binding, so no `kotlin-reflect` is needed at runtime).
 *
 * Defaults mirror the core and provider configuration classes. Only the settings of the selected [provider] are used; the
 * other provider's block is ignored. Secrets (`client-key`, `decryption-key`, `project-api-key`) are redacted by every
 * `toString` and never appear in failure messages.
 */
@ConfigurationProperties(prefix = "tally")
public class TallyProperties {
    /** Master switch: when `false` no Tally bean is registered. */
    public var enabled: Boolean = true

    /** Selected provider: `growthbook` or `posthog`. Required unless the application defines a `ProviderConfiguration` bean. */
    public var provider: String? = null

    /** Unique OpenFeature domain of this runtime (1..128 characters of `[A-Za-z0-9._-]`). Required. */
    public var domain: String? = null

    /** Start-up behaviour. */
    public val initialization: Initialization = Initialization()

    /** Default evaluation context. */
    public val context: Context = Context()

    /** GrowthBook settings (used when `tally.provider=growthbook`). */
    public val growthbook: GrowthBook = GrowthBook()

    /** PostHog settings (used when `tally.provider=posthog`). */
    public val posthog: PostHog = PostHog()

    override fun toString(): String = "TallyProperties(enabled=$enabled, provider=$provider, domain=$domain)"

    /** Start-up behaviour. */
    public class Initialization {
        /** Whether a failed initialization aborts the application context (default `true`). */
        public var failFast: Boolean = true

        /** Maximum time to wait for initialization. */
        public var timeout: Duration = Duration.ofSeconds(DEFAULT_TIMEOUT_SECONDS)

        override fun toString(): String = "Initialization(failFast=$failFast, timeout=$timeout)"

        private companion object {
            const val DEFAULT_TIMEOUT_SECONDS: Long = 10
        }
    }

    /** Default evaluation context. */
    public class Context {
        /** Attributes merged under every invocation context (values are not printed by `toString`). */
        public var attributes: MutableMap<String, String> = LinkedHashMap()

        override fun toString(): String = "Context(attributes=${attributes.size})"
    }

    /** GrowthBook settings. */
    public class GrowthBook {
        /** SDK client key (secret). */
        public var clientKey: String? = null

        /** GrowthBook CDN / API base URL; `null` keeps the provider default. */
        public var apiHost: String? = null

        /** Key for encrypted feature payloads (secret); `null` when not encrypted. */
        public var decryptionKey: String? = null

        /** Background refresh interval; `null` keeps the provider default. */
        public var refreshInterval: Duration? = null

        /** Bound for the initial feature fetch; `null` keeps the provider default. */
        public var requestTimeout: Duration? = null

        override fun toString(): String =
            "GrowthBook(clientKey=${redacted(clientKey)}, apiHost=$apiHost, decryptionKey=${redacted(decryptionKey)}, " +
                "refreshInterval=$refreshInterval, requestTimeout=$requestTimeout)"
    }

    /** PostHog settings. */
    public class PostHog {
        /** Project API key (secret). */
        public var projectApiKey: String? = null

        /** PostHog ingestion host; `null` keeps the provider default. */
        public var host: String? = null

        /** Distinct id used when the evaluation context has no targeting key; `null` returns the caller default. */
        public var defaultDistinctId: String? = null

        /** Whether PostHog captures a `$feature_flag_called` event per evaluation. */
        public var sendFeatureFlagEvents: Boolean = true

        override fun toString(): String =
            "PostHog(projectApiKey=${redacted(projectApiKey)}, host=$host, " +
                "defaultDistinctId=${redacted(defaultDistinctId)}, sendFeatureFlagEvents=$sendFeatureFlagEvents)"
    }
}

private fun redacted(value: String?): String = if (value == null) "null" else "<redacted>"
