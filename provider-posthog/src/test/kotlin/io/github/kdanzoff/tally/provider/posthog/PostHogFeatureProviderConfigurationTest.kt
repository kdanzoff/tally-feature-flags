package io.github.kdanzoff.tally.provider.posthog

import io.github.kdanzoff.tally.core.FeatureToggleInitializationException
import io.github.kdanzoff.tally.provider.posthog.PostHogFeatureProviderConfiguration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PostHogFeatureProviderConfigurationTest {
    @Test
    fun `defaults`() {
        val c = PostHogFeatureProviderConfiguration("phc_x")
        assertEquals("https://us.i.posthog.com", c.host)
        assertEquals(null, c.defaultDistinctId)
        assertTrue(c.sendFeatureFlagEvents)
    }

    @Test
    fun `a region selects its cloud host`() {
        assertEquals("https://eu.i.posthog.com", PostHogFeatureProviderConfiguration("phc_x", PostHogRegion.EU).host)
        assertEquals(PostHogFeatureProviderConfiguration.DEFAULT_HOST, PostHogFeatureProviderConfiguration("phc_x", PostHogRegion.US).host)
    }

    @Test
    fun `toString redacts the key and the distinct id`() {
        val s =
            PostHogFeatureProviderConfiguration
                .builder("phc_SECRET_KEY")
                .host("https://eu.i.posthog.com")
                .defaultDistinctId("anon-id")
                .build()
                .toString()
        assertFalse("phc_SECRET_KEY" in s, s)
        assertFalse("anon-id" in s, s)
        assertTrue("<redacted>" in s, s)
        assertTrue("eu.i.posthog.com" in s, s)
    }

    @Test
    fun `blank key is rejected`() {
        assertFailsWith<FeatureToggleInitializationException> { PostHogFeatureProviderConfiguration("  ") }
    }

    @Test
    fun `invalid hosts are rejected without echoing the input`() {
        for (host in listOf("", "posthog.com", "ftp://x.example", "http://", "not a url", "https://user:pw-secret@x.example")) {
            val e = assertFailsWith<FeatureToggleInitializationException>(host) { PostHogFeatureProviderConfiguration("phc_x", host) }
            assertFalse("pw-secret" in e.message.orEmpty(), e.message)
            assertEquals(null, e.cause)
        }
    }

    @Test
    fun `http and https hosts are accepted`() {
        PostHogFeatureProviderConfiguration("phc_x", "http://localhost:8000")
        PostHogFeatureProviderConfiguration("phc_x", "https://posthog.example.com")
    }

    @Test
    fun `blank default distinct id is rejected`() {
        assertFailsWith<FeatureToggleInitializationException> {
            PostHogFeatureProviderConfiguration.builder("phc_x").defaultDistinctId(" ").build()
        }
    }

    @Test
    fun `key is not part of any exception message`() {
        val e = assertFailsWith<FeatureToggleInitializationException> { PostHogFeatureProviderConfiguration("phc_LEAK", "nope") }
        assertFalse("phc_LEAK" in e.message.orEmpty())
    }

    @Test
    fun `builder and toBuilder round trip with value semantics`() {
        val a =
            PostHogFeatureProviderConfiguration
                .builder("phc_x")
                .region(PostHogRegion.EU)
                .defaultDistinctId("anon")
                .build()
        assertEquals(a, a.toBuilder().build())
        assertEquals(a.hashCode(), a.toBuilder().build().hashCode())
        assertEquals(false, a.toBuilder().sendFeatureFlagEvents(false).build() == a)
        assertEquals(PostHogFeatureProviderConfiguration("phc_x", PostHogRegion.US), PostHogFeatureProviderConfiguration("phc_x"))
    }
}
