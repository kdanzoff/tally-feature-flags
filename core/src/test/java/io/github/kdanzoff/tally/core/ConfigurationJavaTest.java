package io.github.kdanzoff.tally.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Duration;
import org.junit.jupiter.api.Test;

/** The public configuration API as a Java caller sees it (no Kotlin default arguments, no data-class members). */
class ConfigurationJavaTest {
    @Test
    void defaultsThroughTheConstructor() {
        FeatureToggleConfiguration c = new FeatureToggleConfiguration("main");
        assertEquals("main", c.getName());
        assertEquals(FeatureContext.EMPTY, c.getDefaultContext());
        assertEquals(true, c.getInitialization().getFailFast());
        assertEquals(Duration.ofSeconds(10), c.getInitialization().getTimeout());
        assertNull(c.getEvaluation().getTimeout());
    }

    @Test
    void builderSetsEverything() {
        FeatureContext context = new FeatureContext("user-1");
        FeatureToggleConfiguration c =
                FeatureToggleConfiguration.builder("main")
                        .defaultContext(context)
                        .failFast(false)
                        .initializationTimeout(Duration.ofSeconds(3))
                        .evaluationTimeout(Duration.ofMillis(250))
                        .build();
        assertEquals(context, c.getDefaultContext());
        assertFalse(c.getInitialization().getFailFast());
        assertEquals(Duration.ofSeconds(3), c.getInitialization().getTimeout());
        assertEquals(Duration.ofMillis(250), c.getEvaluation().getTimeout());
    }

    @Test
    void toBuilderCopiesAndOverrides() {
        FeatureToggleConfiguration a = FeatureToggleConfiguration.builder("main").failFast(false).build();
        assertEquals(a, a.toBuilder().build());
        assertEquals(a.hashCode(), a.toBuilder().build().hashCode());
        assertEquals(true, a.toBuilder().failFast(true).build().getInitialization().getFailFast());
        assertFalse(a.equals(a.toBuilder().failFast(true).build()));
    }

    @Test
    void invalidValuesAreRejectedAtBuild() {
        assertThrows(FeatureToggleInitializationException.class, () -> FeatureToggleConfiguration.builder("bad name").build());
        assertThrows(
                FeatureToggleInitializationException.class,
                () -> FeatureToggleConfiguration.builder("ok").initializationTimeout(Duration.ZERO).build());
        assertThrows(
                FeatureToggleInitializationException.class,
                () -> FeatureToggleConfiguration.builder("ok").evaluationTimeout(Duration.ofSeconds(-1)).build());
    }

    @Test
    void toStringDoesNotLeakTheDefaultContext() {
        FeatureToggleConfiguration c =
                FeatureToggleConfiguration.builder("main")
                        .defaultContext(new FeatureContext("secret-user"))
                        .build();
        assertFalse(c.toString().contains("secret-user"));
    }
}
