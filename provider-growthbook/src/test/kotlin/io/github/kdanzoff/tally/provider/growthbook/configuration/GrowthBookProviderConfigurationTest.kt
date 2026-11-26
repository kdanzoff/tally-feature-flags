package io.github.kdanzoff.tally.provider.growthbook.configuration

import io.github.kdanzoff.tally.core.domain.exception.FeatureToggleInitializationException
import java.time.Duration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class GrowthBookProviderConfigurationTest {
    @Test
    fun `defaults`() {
        val c = GrowthBookProviderConfiguration("sdk-abc")
        assertEquals("https://cdn.growthbook.io", c.apiHost)
        assertEquals(null, c.decryptionKey)
        assertEquals(Duration.ofSeconds(60), c.refreshInterval)
        assertEquals(Duration.ofSeconds(10), c.requestTimeout)
    }

    @Test
    fun `toString redacts the client key and the decryption key`() {
        val text = GrowthBookProviderConfiguration("sdk-secret-key", decryptionKey = "decrypt-secret").toString()
        assertFalse("sdk-secret-key" in text, text)
        assertFalse("decrypt-secret" in text, text)
        assertEquals(true, "https://cdn.growthbook.io" in text)
    }

    @Test
    fun `invalid values are rejected without leaking secrets`() {
        listOf(
            { GrowthBookProviderConfiguration("") },
            { GrowthBookProviderConfiguration("  ") },
            { GrowthBookProviderConfiguration("k", decryptionKey = " ") },
            { GrowthBookProviderConfiguration("k", apiHost = "ftp://host") },
            { GrowthBookProviderConfiguration("k", apiHost = "not a url") },
            { GrowthBookProviderConfiguration("k", apiHost = "https://") },
            { GrowthBookProviderConfiguration("k", refreshInterval = Duration.ofMillis(999)) },
            { GrowthBookProviderConfiguration("k", refreshInterval = Duration.ofSeconds(Int.MAX_VALUE + 1L)) },
            { GrowthBookProviderConfiguration("k", requestTimeout = Duration.ZERO) },
            { GrowthBookProviderConfiguration("k", requestTimeout = Duration.ofSeconds(-1)) },
        ).forEach { create -> assertFailsWith<FeatureToggleInitializationException> { create() } }
        val e =
            assertFailsWith<FeatureToggleInitializationException> {
                GrowthBookProviderConfiguration("super-secret", apiHost = "ftp://x")
            }
        assertFalse("super-secret" in e.message.orEmpty())
    }

    @Test
    fun `http and https hosts including ports are accepted`() {
        GrowthBookProviderConfiguration("k", apiHost = "http://127.0.0.1:8080")
        GrowthBookProviderConfiguration("k", apiHost = "https://gb.example.com/")
    }
}
