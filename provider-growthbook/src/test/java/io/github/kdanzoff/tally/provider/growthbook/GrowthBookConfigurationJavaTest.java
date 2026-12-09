package io.github.kdanzoff.tally.provider.growthbook;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.kdanzoff.tally.core.FeatureToggleInitializationException;
import java.time.Duration;
import org.junit.jupiter.api.Test;

/** The GrowthBook configuration as a Java caller sees it. */
class GrowthBookConfigurationJavaTest {
    @Test
    void constructorsAndDefaults() {
        GrowthBookFeatureProviderConfiguration c = new GrowthBookFeatureProviderConfiguration("sdk-abc");
        assertEquals(GrowthBookFeatureProviderConfiguration.DEFAULT_API_HOST, c.getApiHost());
        assertNull(c.getDecryptionKey());
        assertEquals(Duration.ofSeconds(60), c.getRefreshInterval());
        assertEquals(Duration.ofSeconds(10), c.getRequestTimeout());
        assertEquals("https://gb.example.com", new GrowthBookFeatureProviderConfiguration("sdk-abc", "https://gb.example.com").getApiHost());
    }

    @Test
    void builderAndToBuilder() {
        GrowthBookFeatureProviderConfiguration c =
                GrowthBookFeatureProviderConfiguration.builder("sdk-abc")
                        .apiHost("https://gb.example.com")
                        .decryptionKey("dec")
                        .refreshInterval(Duration.ofSeconds(5))
                        .requestTimeout(Duration.ofSeconds(2))
                        .build();
        assertEquals("dec", c.getDecryptionKey());
        assertEquals(Duration.ofSeconds(5), c.getRefreshInterval());
        assertEquals(c, c.toBuilder().build());
        assertEquals(Duration.ofSeconds(3), c.toBuilder().requestTimeout(Duration.ofSeconds(3)).build().getRequestTimeout());
    }

    @Test
    void validationAndRedaction() {
        assertThrows(FeatureToggleInitializationException.class, () -> GrowthBookFeatureProviderConfiguration.builder("").build());
        assertThrows(
                FeatureToggleInitializationException.class,
                () -> GrowthBookFeatureProviderConfiguration.builder("k").refreshInterval(Duration.ofMillis(10)).build());
        String text = GrowthBookFeatureProviderConfiguration.builder("sdk-secret").decryptionKey("dec-secret").build().toString();
        assertFalse(text.contains("sdk-secret"));
        assertFalse(text.contains("dec-secret"));
    }
}
