package io.github.kdanzoff.tally.provider.posthog

/**
 * PostHog cloud region. A project key only works on the region that created it: an EU key sent to the US host is rejected,
 * and the PostHog SDK reports that as a missing flag. Self-hosted instances use `host` instead.
 *
 * @property host ingestion host of the region.
 */
public enum class PostHogRegion(
    public val host: String,
) {
    /** PostHog US cloud (`https://us.i.posthog.com`), the default. */
    US("https://us.i.posthog.com"),

    /** PostHog EU cloud (`https://eu.i.posthog.com`). */
    EU("https://eu.i.posthog.com"),
}
