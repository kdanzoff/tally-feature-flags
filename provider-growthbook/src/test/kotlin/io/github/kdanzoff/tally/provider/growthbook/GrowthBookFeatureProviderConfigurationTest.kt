package io.github.kdanzoff.tally.provider.growthbook

import io.github.kdanzoff.tally.core.FeatureToggleInitializationException
import io.github.kdanzoff.tally.provider.growthbook.GrowthBookFeatureProviderConfiguration
import java.time.Duration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class GrowthBookFeatureProviderConfigurationTest {
    @Test
    fun `defaults`() {
        val c = GrowthBookFeatureProviderConfiguration("sdk-abc")
        assertEquals("https://cdn.growthbook.io", c.apiHost)
        assertEquals(null, c.decryptionKey)
        assertEquals(Duration.ofSeconds(60), c.refreshInterval)
        assertEquals(Duration.ofSeconds(10), c.requestTimeout)
    }

    @Test
    fun `toString redacts the client key and the decryption key`() {
        val text =
            GrowthBookFeatureProviderConfiguration
                .builder("sdk-secret-key")
                .decryptionKey("decrypt-secret")
                .build()
                .toString()
        assertFalse("sdk-secret-key" in text, text)
        assertFalse("decrypt-secret" in text, text)
        assertEquals(true, "https://cdn.growthbook.io" in text)
    }

    @Test
    fun `invalid values are rejected without leaking secrets`() {
        listOf(
            { GrowthBookFeatureProviderConfiguration("") },
            { GrowthBookFeatureProviderConfiguration("  ") },
            { GrowthBookFeatureProviderConfiguration.builder("k").decryptionKey(" ").build() },
            { GrowthBookFeatureProviderConfiguration("k", "ftp://host") },
            { GrowthBookFeatureProviderConfiguration("k", "not a url") },
            { GrowthBookFeatureProviderConfiguration("k", "https://") },
            { GrowthBookFeatureProviderConfiguration.builder("k").refreshInterval(Duration.ofMillis(999)).build() },
            { GrowthBookFeatureProviderConfiguration.builder("k").refreshInterval(Duration.ofSeconds(Int.MAX_VALUE + 1L)).build() },
            { GrowthBookFeatureProviderConfiguration.builder("k").requestTimeout(Duration.ZERO).build() },
            { GrowthBookFeatureProviderConfiguration.builder("k").requestTimeout(Duration.ofSeconds(-1)).build() },
        ).forEach { create -> assertFailsWith<FeatureToggleInitializationException> { create() } }
        val e =
            assertFailsWith<FeatureToggleInitializationException> {
                GrowthBookFeatureProviderConfiguration("super-secret", "ftp://x")
            }
        assertFalse("super-secret" in e.message.orEmpty())
    }

    @Test
    fun `http and https hosts including ports are accepted`() {
        GrowthBookFeatureProviderConfiguration("k", apiHost = "http://127.0.0.1:8080")
        GrowthBookFeatureProviderConfiguration("k", apiHost = "https://gb.example.com/")
    }

    @Test
    fun `builder and toBuilder round trip with value semantics`() {
        val a =
            GrowthBookFeatureProviderConfiguration
                .builder("k")
                .decryptionKey("d")
                .requestTimeout(Duration.ofSeconds(3))
                .build()
        assertEquals(a, a.toBuilder().build())
        assertEquals(a.hashCode(), a.toBuilder().build().hashCode())
        assertEquals(false, a.toBuilder().apiHost("https://gb.example.com").build() == a)
        assertEquals(GrowthBookFeatureProviderConfiguration("k"), GrowthBookFeatureProviderConfiguration.builder("k").build())
    }
}
