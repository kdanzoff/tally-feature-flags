package io.github.kdanzoff.tally.provider.posthog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.kdanzoff.tally.core.FeatureToggleInitializationException;
import org.junit.jupiter.api.Test;

/** The PostHog configuration as a Java caller sees it. */
class PostHogConfigurationJavaTest {
    @Test
    void constructorsAndDefaults() {
        PostHogFeatureProviderConfiguration c = new PostHogFeatureProviderConfiguration("phc_x");
        assertEquals(PostHogFeatureProviderConfiguration.Companion.getDEFAULT_HOST(), c.getHost());
        assertNull(c.getDefaultDistinctId());
        assertEquals(true, c.getSendFeatureFlagEvents());
        assertEquals("https://eu.i.posthog.com", new PostHogFeatureProviderConfiguration("phc_x", PostHogRegion.EU).getHost());
        assertEquals("https://ph.example.com", new PostHogFeatureProviderConfiguration("phc_x", "https://ph.example.com").getHost());
    }

    @Test
    void builderAndToBuilder() {
        PostHogFeatureProviderConfiguration c =
                PostHogFeatureProviderConfiguration.builder("phc_x")
                        .region(PostHogRegion.EU)
                        .defaultDistinctId("anon")
                        .sendFeatureFlagEvents(false)
                        .build();
        assertEquals("https://eu.i.posthog.com", c.getHost());
        assertEquals("anon", c.getDefaultDistinctId());
        assertFalse(c.getSendFeatureFlagEvents());
        assertEquals(c, c.toBuilder().build());
        assertEquals("https://ph.example.com", c.toBuilder().host("https://ph.example.com").build().getHost());
    }

    @Test
    void validationAndRedaction() {
        assertThrows(FeatureToggleInitializationException.class, () -> PostHogFeatureProviderConfiguration.builder(" ").build());
        assertThrows(
                FeatureToggleInitializationException.class,
                () -> PostHogFeatureProviderConfiguration.builder("phc_x").host("ftp://nope").build());
        assertFalse(new PostHogFeatureProviderConfiguration("phc_SECRET").toString().contains("phc_SECRET"));
    }
}
