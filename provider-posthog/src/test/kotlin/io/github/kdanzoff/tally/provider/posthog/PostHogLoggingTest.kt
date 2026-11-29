package io.github.kdanzoff.tally.provider.posthog

import ch.qos.logback.classic.Level
import io.github.kdanzoff.tally.core.FeatureContext
import io.github.kdanzoff.tally.core.FeatureKey
import io.github.kdanzoff.tally.core.FeatureToggleConfiguration
import io.github.kdanzoff.tally.openfeature.OpenFeatureRuntime
import io.github.kdanzoff.tally.openfeature.testing.LogCapture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What the PostHog provider and the runtime log when PostHog rejects the project API key (HTTP 401), and what they never log. */
class PostHogLoggingTest {
    private val secretKey = "phc_SECRET_project_key_must_never_be_logged"
    private val secretUser = "user-secret-targeting-key-4711"
    private val secretAttribute = "attribute-value-hunter2"

    @Test
    fun `a 401 yields one WARN then DEBUG, and no key, targeting key or attribute value is logged`() {
        LogCapture().use { logs ->
            MockPostHogServer().use { server ->
                server.rejectCredentials()
                val managed =
                    PostHogFeatureProviderFactory().create(
                        PostHogFeatureProviderConfiguration(secretKey, server.host),
                    ) as PostHogManagedFeatureProvider
                OpenFeatureRuntime(FeatureToggleConfiguration("posthog-401"), managed).use { runtime ->
                    runtime.initialize()
                    val context = FeatureContext(secretUser, mapOf("password" to secretAttribute))
                    repeat(3) { assertEquals(false, runtime.featureToggle.isEnabled(FeatureKey("some-flag"), false, context)) }
                }
            }
            val warns = logs.at(Level.WARN).filter { "could not be evaluated" in it.formattedMessage }
            assertEquals(1, warns.size, logs.everything())
            println("LOGGED 401 WARN: ${warns.single().formattedMessage}")
            assertEquals(2, logs.at(Level.DEBUG).count { "could not be evaluated" in it.formattedMessage })
            assertTrue(logs.at(Level.INFO).any { "PostHog client created" in it.formattedMessage })
            val all = logs.everything()
            listOf(secretKey, secretUser, secretAttribute).forEach { assertFalse(it in all, "'$it' leaked into the logs:\n$all") }
        }
    }
}
