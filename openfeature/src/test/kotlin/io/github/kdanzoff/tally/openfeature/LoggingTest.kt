package io.github.kdanzoff.tally.openfeature

import ch.qos.logback.classic.Level
import dev.openfeature.sdk.ErrorCode
import dev.openfeature.sdk.OpenFeatureAPI
import io.github.kdanzoff.tally.core.FeatureContext
import io.github.kdanzoff.tally.core.FeatureKey
import io.github.kdanzoff.tally.core.FeatureToggleConfiguration
import io.github.kdanzoff.tally.openfeature.testing.LogCapture
import java.time.Duration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What the library logs (ADR 0007) and, above all, what it must never log. */
class LoggingTest {
    private val api = OpenFeatureAPI.createIsolated()
    private val key = FeatureKey("checkout.flag")
    private val secretTargetingKey = "user-4711-secret-targeting-key"
    private val secretAttribute = "attribute-value-hunter2"
    private val ctx = FeatureContext(secretTargetingKey, mapOf("password" to secretAttribute))

    private fun runtime(
        provider: ScriptedProvider,
        failFast: Boolean = true,
        defaultContext: FeatureContext = FeatureContext.EMPTY,
    ) = OpenFeatureRuntime(
        FeatureToggleConfiguration
            .builder("logs")
            .defaultContext(defaultContext)
            .failFast(failFast)
            .initializationTimeout(Duration.ofSeconds(5))
            .build(),
        TestManaged(provider),
        api,
    )

    @Test
    fun `a failing provider yields exactly one WARN and then DEBUG for repeats`() {
        LogCapture().use { logs ->
            runtime(ScriptedProvider(errorCode = ErrorCode.FLAG_NOT_FOUND)).use { rt ->
                rt.initialize()
                repeat(4) { assertEquals(false, rt.featureToggle.isEnabled(key, false, ctx)) }
            }
            val warns = logs.at(Level.WARN).filter { "could not be evaluated" in it.formattedMessage }
            assertEquals(1, warns.size, logs.everything())
            assertTrue("checkout.flag" in warns.single().formattedMessage)
            assertTrue("FLAG_NOT_FOUND" in warns.single().formattedMessage)
            assertTrue("secret-provider-text" in warns.single().formattedMessage, "provider message is allowed in logs")
            val repeats = logs.at(Level.DEBUG).filter { "could not be evaluated" in it.formattedMessage }
            assertEquals(3, repeats.size)
        }
    }

    @Test
    fun `no secret, targeting key or attribute value reaches any log message or throwable`() {
        LogCapture().use { logs ->
            runtime(
                ScriptedProvider(errorCode = ErrorCode.GENERAL),
                defaultContext =
                    FeatureContext(
                        "default-ctx-key",
                        mapOf(
                            "k" to "default-ctx-attr",
                        ),
                    ),
            ).use { rt ->
                rt.initialize()
                rt.featureToggle.getString(key, "d", ctx)
                rt.featureToggle.getLong(key, 1L, ctx)
            }
            val failing = runtime(ScriptedProvider(initFailure = IllegalStateException("boom")), failFast = false)
            failing.initialize()
            failing.featureToggle.isEnabled(key, true, ctx)
            failing.close()
            val all = logs.everything()
            listOf(secretTargetingKey, secretAttribute, "default-ctx-key", "default-ctx-attr").forEach {
                assertFalse(it in all, "'$it' leaked into the logs:\n$all")
            }
            assertTrue(logs.events.isNotEmpty())
        }
    }

    @Test
    fun `initialization failure with failFast false logs ERROR with the throwable and continues`() {
        LogCapture().use { logs ->
            val rt = runtime(ScriptedProvider(initFailure = IllegalStateException("boom")), failFast = false)
            rt.initialize()
            val errors = logs.at(Level.ERROR)
            assertEquals(1, errors.size, logs.everything())
            assertTrue("failFast is false" in errors.single().formattedMessage)
            assertTrue(errors.single().throwableProxy != null, "the cause must be attached")
            assertTrue("boom" in logs.everything())
            rt.close()
        }
    }

    @Test
    fun `successful lifecycle logs INFO and evaluation outcomes only at DEBUG without values`() {
        LogCapture().use { logs ->
            runtime(ScriptedProvider { _, _ -> "the-flag-value" }).use { rt ->
                rt.initialize()
                assertEquals("the-flag-value", rt.featureToggle.getString(key, "d", ctx))
            }
            assertTrue(logs.at(Level.INFO).any { "ready" in it.formattedMessage && "'logs'" in it.formattedMessage })
            assertTrue(logs.at(Level.INFO).any { "closed" in it.formattedMessage })
            assertTrue(logs.at(Level.DEBUG).any { "evaluated" in it.formattedMessage && "PROVIDER_VALUE" in it.formattedMessage })
            assertTrue(logs.at(Level.WARN).isEmpty() && logs.at(Level.ERROR).isEmpty())
            assertFalse("the-flag-value" in logs.everything(), "flag values must not be logged")
        }
    }

    @Test
    fun `evaluating before initialization is only a DEBUG line`() {
        LogCapture().use { logs ->
            val rt = runtime(ScriptedProvider())
            assertEquals(false, rt.featureToggle.isEnabled(key, false))
            assertTrue(logs.at(Level.WARN).isEmpty() && logs.at(Level.ERROR).isEmpty())
            assertTrue(logs.at(Level.DEBUG).any { "CREATED" in it.formattedMessage })
        }
    }
}
