package io.github.kdanzoff.tally.provider.posthog.configuration

import io.github.kdanzoff.tally.core.domain.exception.FeatureToggleInitializationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PostHogProviderConfigurationTest {
    @Test
    fun `defaults`() {
        val c = PostHogProviderConfiguration("phc_x")
        assertEquals("https://us.i.posthog.com", c.host)
        assertEquals(null, c.defaultDistinctId)
        assertTrue(c.sendFeatureFlagEvents)
    }

    @Test
    fun `toString redacts the key and the distinct id`() {
        val s = PostHogProviderConfiguration("phc_SECRET_KEY", "https://eu.i.posthog.com", "anon-id").toString()
        assertFalse("phc_SECRET_KEY" in s, s)
        assertFalse("anon-id" in s, s)
        assertTrue("<redacted>" in s, s)
        assertTrue("eu.i.posthog.com" in s, s)
    }

    @Test
    fun `blank key is rejected`() {
        assertFailsWith<FeatureToggleInitializationException> { PostHogProviderConfiguration("  ") }
    }

    @Test
    fun `invalid hosts are rejected without echoing the input`() {
        for (host in listOf("", "posthog.com", "ftp://x.example", "http://", "not a url", "https://user:pw-secret@x.example")) {
            val e = assertFailsWith<FeatureToggleInitializationException>(host) { PostHogProviderConfiguration("phc_x", host) }
            assertFalse("pw-secret" in e.message.orEmpty(), e.message)
            assertEquals(null, e.cause)
        }
    }

    @Test
    fun `http and https hosts are accepted`() {
        PostHogProviderConfiguration("phc_x", "http://localhost:8000")
        PostHogProviderConfiguration("phc_x", "https://posthog.example.com")
    }

    @Test
    fun `blank default distinct id is rejected`() {
        assertFailsWith<FeatureToggleInitializationException> { PostHogProviderConfiguration("phc_x", defaultDistinctId = " ") }
    }

    @Test
    fun `key is not part of any exception message`() {
        val e = assertFailsWith<FeatureToggleInitializationException> { PostHogProviderConfiguration("phc_LEAK", "nope") }
        assertFalse("phc_LEAK" in e.message.orEmpty())
    }
}
