package io.github.kdanzoff.tally.provider.growthbook

import ch.qos.logback.classic.Level
import io.github.kdanzoff.tally.core.FeatureContext
import io.github.kdanzoff.tally.core.FeatureKey
import io.github.kdanzoff.tally.core.FeatureToggleConfiguration
import io.github.kdanzoff.tally.core.InitializationSettings
import io.github.kdanzoff.tally.openfeature.OpenFeatureRuntime
import io.github.kdanzoff.tally.openfeature.spi.OpenFeatureManagedProvider
import io.github.kdanzoff.tally.openfeature.testing.LogCapture
import java.time.Duration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GrowthBookLoggingTest {
    private val secretClientKey = "sdk-SECRET_client_key_never_logged"
    private val secretDecryption = "SECRET_decryption_key_never_logged"
    private val secretUser = "user-secret-targeting-key-4711"
    private val secretAttribute = "attribute-value-hunter2"

    @Test
    fun `an unreachable endpoint logs ERROR with the cause and never a key`() {
        LogCapture().use { logs ->
            val configuration =
                GrowthBookFeatureProviderConfiguration(
                    secretClientKey,
                    "http://127.0.0.1:9",
                    secretDecryption,
                    requestTimeout = Duration.ofSeconds(2),
                )
            val managed = GrowthBookFeatureProviderFactory().create(configuration) as OpenFeatureManagedProvider
            val runtime =
                OpenFeatureRuntime(
                    FeatureToggleConfiguration(
                        "gb-down",
                        FeatureContext.EMPTY,
                        InitializationSettings(failFast = false, timeout = Duration.ofSeconds(5)),
                    ),
                    managed,
                )
            runtime.initialize()
            val ctx = FeatureContext(secretUser, mapOf("plan" to secretAttribute))
            repeat(3) { assertEquals(false, runtime.featureToggle.isEnabled(FeatureKey("flag"), false, ctx)) }
            runtime.close()
            val errors = logs.at(Level.ERROR)
            assertTrue(errors.any { "GrowthBook initialization failed" in it.formattedMessage }, logs.everything())
            assertTrue(errors.any { "failFast is false" in it.formattedMessage && it.throwableProxy != null }, logs.everything())
            // After the failed initialization the runtime released the provider: evaluations answer the caller default
            // without an evaluation error, so the ERROR above is the diagnosis and there is no WARN per evaluation.
            assertEquals(0, logs.at(Level.WARN).size, logs.everything())
            assertTrue(logs.at(Level.DEBUG).any { "RESOLVED_BY_FLAG_DEFAULT" in it.formattedMessage }, logs.everything())
            val all = logs.everything()
            listOf(secretClientKey, secretDecryption, secretUser, secretAttribute).forEach {
                assertFalse(it in all, "'$it' leaked into the logs:\n$all")
            }
        }
    }

    @Test
    fun `successful initialization and evaluation are logged without keys or values`() {
        LogCapture().use { logs ->
            FeatureServer(Payloads.V1).use { server ->
                val runtime = OpenFeatureRuntime(FeatureToggleConfiguration("gb-up"), managed(config(server)))
                runtime.initialize()
                val ctx = FeatureContext(secretUser, mapOf("plan" to "pro"))
                assertEquals(true, runtime.featureToggle.isEnabled(FeatureKey("plan-enabled"), false, ctx))
                assertEquals(false, runtime.featureToggle.isEnabled(FeatureKey("no-such-flag"), false, ctx))
                runtime.close()
                val all = logs.everything()
                assertTrue(logs.at(Level.INFO).any { "GrowthBook features loaded" in it.formattedMessage }, all)
                assertTrue(logs.at(Level.DEBUG).any { "evaluated feature 'plan-enabled'" in it.formattedMessage }, all)
                assertFalse(server.key in all || secretUser in all, all)
            }
        }
    }
}
