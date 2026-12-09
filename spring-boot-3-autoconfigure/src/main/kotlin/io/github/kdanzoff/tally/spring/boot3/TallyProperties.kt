package io.github.kdanzoff.tally.spring.boot3

import org.springframework.boot.context.properties.ConfigurationProperties
import java.time.Duration

/**
 * `tally.*` configuration properties. Plain mutable beans (JavaBean binding): no kotlin-reflect is needed. Secrets are
 * redacted in every `toString`.
 *
 * Optional provider settings are `null` when unset; `null` means "use the provider configuration's own default", so the
 * defaults can never drift from the provider modules.
 */
@ConfigurationProperties(prefix = "tally")
public class TallyProperties {
    /** Master switch. When `false` nothing is registered. */
    public var enabled: Boolean = true

    /** Provider to use: `growthbook` or `posthog`. Required while Tally is enabled (unless you define your own beans). */
    public var provider: String? = null

    /** Unique name of this runtime (also the prefix of its OpenFeature domain) (1..128 characters of `[A-Za-z0-9._-]`). */
    public var name: String? = null

    /** Start-up behaviour. */
    public val initialization: Initialization = Initialization()

    /** Per-evaluation behaviour. */
    public val evaluation: Evaluation = Evaluation()

    /** Base evaluation context. */
    public val context: Context = Context()

    /** GrowthBook settings (used only when `tally.provider=growthbook`). */
    public val growthbook: GrowthBook = GrowthBook()

    /** PostHog settings (used only when `tally.provider=posthog`). */
    public val posthog: PostHog = PostHog()

    override fun toString(): String = "TallyProperties(enabled=$enabled, provider=$provider, name=$name)"

    /** Start-up behaviour. */
    public class Initialization {
        /** Whether a failed initialization aborts the application context. */
        public var failFast: Boolean = true

        /** Maximum time to wait for initialization. */
        public var timeout: Duration? = null

        override fun toString(): String = "Initialization(failFast=$failFast, timeout=$timeout)"
    }

    /** Per-evaluation behaviour. */
    public class Evaluation {
        /** Maximum time one evaluation may take before the caller default is returned. Unset: evaluations are not bounded. */
        public var timeout: Duration? = null

        override fun toString(): String = "Evaluation(timeout=$timeout)"
    }

    /** Base evaluation context. */
    public class Context {
        /** Default targeting attributes merged under every invocation context. */
        public val attributes: MutableMap<String, Any> = LinkedHashMap()

        /** Never prints attribute names or values. */
        override fun toString(): String = "Context(attributes=${attributes.size})"
    }

    /** GrowthBook settings. */
    public class GrowthBook {
        /** GrowthBook SDK client key (secret). */
        public var clientKey: String? = null

        /** Base URL of the GrowthBook CDN / API. Default: the GrowthBook cloud CDN. */
        public var apiHost: String? = null

        /** Key for encrypted feature payloads (secret). */
        public var decryptionKey: String? = null

        /** Background refresh interval. Default: 60s. */
        public var refreshInterval: Duration? = null

        /** Bound for the initial feature fetch. Default: 10s. */
        public var requestTimeout: Duration? = null

        override fun toString(): String =
            "GrowthBook(clientKey=${redact(clientKey)}, apiHost=$apiHost, decryptionKey=${redact(decryptionKey)}, " +
                "refreshInterval=$refreshInterval, requestTimeout=$requestTimeout)"
    }

    /** PostHog settings. */
    public class PostHog {
        /** PostHog project API key (secret). */
        public var projectApiKey: String? = null

        /** Use PostHog Cloud (the default). Mutually exclusive with [selfHosted]. */
        public val cloud: Cloud = Cloud()

        /** Use your own self-hosted PostHog server. Mutually exclusive with [cloud]. */
        public val selfHosted: SelfHosted = SelfHosted()

        /** Distinct id used when an evaluation context has no targeting key. */
        public var defaultDistinctId: String? = null

        /** Whether PostHog captures a `$feature_flag_called` event per evaluation. */
        public var sendFeatureFlagEvents: Boolean = true

        override fun toString(): String =
            "PostHog(projectApiKey=${redact(
                projectApiKey,
            )}, cloud=$cloud, selfHosted=$selfHosted, defaultDistinctId=${redact(defaultDistinctId)}, " +
                "sendFeatureFlagEvents=$sendFeatureFlagEvents)"
    }

    /** PostHog Cloud settings. */
    public class Cloud {
        /** PostHog Cloud region of your project: `us` (default) or `eu`. A project key only works on its own region. */
        public var region: String? = null

        override fun toString(): String = "Cloud(region=$region)"
    }

    /** Self-hosted PostHog settings. */
    public class SelfHosted {
        /** URL of your self-hosted PostHog server (absolute http/https, no credentials). */
        public var url: String? = null

        override fun toString(): String = "SelfHosted(url=$url)"
    }

    private companion object {
        fun redact(secret: String?): String = if (secret == null) "null" else "***"
    }
}
