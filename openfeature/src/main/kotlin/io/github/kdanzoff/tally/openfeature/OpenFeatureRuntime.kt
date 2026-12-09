package io.github.kdanzoff.tally.openfeature

import dev.openfeature.sdk.FeatureProvider
import dev.openfeature.sdk.NoOpProvider
import dev.openfeature.sdk.OpenFeatureAPI
import io.github.kdanzoff.tally.core.FeatureToggle
import io.github.kdanzoff.tally.core.FeatureToggleConfiguration
import io.github.kdanzoff.tally.core.FeatureToggleException
import io.github.kdanzoff.tally.core.FeatureToggleInitializationException
import io.github.kdanzoff.tally.core.FeatureToggleRuntime
import io.github.kdanzoff.tally.core.FeatureToggleStateException
import io.github.kdanzoff.tally.core.RuntimeHealth
import io.github.kdanzoff.tally.core.RuntimeState
import io.github.kdanzoff.tally.openfeature.spi.OpenFeatureManagedProvider
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import java.util.UUID
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * [FeatureToggleRuntime] backed by OpenFeature. Each runtime binds its provider to its own unique OpenFeature domain
 * (`"<configured name>#<random UUID>"`) on [api]; it never sets the default provider or the global context and never
 * calls the global `OpenFeatureAPI.shutdown()`.
 *
 * On [close] (or a failed initialization) the domain is rebound to a [NoOpProvider], which makes OpenFeature shut
 * down this runtime's provider (OpenFeature 1.23.0 has no per-domain unbind), and then [provider] is closed so
 * vendor resources are released. The small `domain -> NoOpProvider` entry stays in the SDK (see ADR 0003).
 *
 * With `failFast = false` a failed or timed-out initialization does not throw: the runtime becomes READY, [initializationError]
 * holds the cause and evaluations return the caller defaults.
 *
 * Logging (SLF4J API, ADR 0007): INFO when initialized and when closed, ERROR with the cause when initialization fails or
 * times out (also with `failFast = false`), WARN when releasing the provider raises errors. Provider settings and
 * secrets are never logged.
 */
public class OpenFeatureRuntime
    @JvmOverloads
    public constructor(
        private val configuration: FeatureToggleConfiguration,
        private val provider: OpenFeatureManagedProvider,
        private val api: OpenFeatureAPI = OpenFeatureAPI.getInstance(),
    ) : FeatureToggleRuntime {
        private val lifecycle = RuntimeLifecycle()
        private val released = AtomicBoolean(false)

        private val defaultValueProvider: FeatureProvider by lazy { NoOpProvider() }

        /** The unique OpenFeature domain used by this runtime. */
        public val openFeatureDomain: String = "${configuration.name}#${UUID.randomUUID()}"

        @Volatile
        private var failure: Throwable? = null

        /** Why initialization failed when `failFast = false`; `null` otherwise. */
        public val initializationError: Throwable? get() = failure

        private val bounded: BoundedEvaluator? =
            configuration.evaluation.timeout?.let { BoundedEvaluator(it, configuration.name) }

        override val featureToggle: FeatureToggle =
            OpenFeatureAdapter(api.getClient(openFeatureDomain), configuration.defaultContext, lifecycle, configuration.name, bounded)

        override val state: RuntimeState get() = lifecycle.state

        override val health: RuntimeHealth
            get() =
                when {
                    lifecycle.state != RuntimeState.READY -> RuntimeHealth.DOWN
                    failure != null -> RuntimeHealth.DEGRADED
                    else -> RuntimeHealth.UP
                }

        override fun initialize() {
            if (!lifecycle.beginInitialize()) return
            val error = bindProvider()
            if (error == null) {
                markReadyOrAbort()
                logger.info(
                    "Tally runtime '{}' ready (provider {}, openFeatureDomain {})",
                    configuration.name,
                    provider.providerId,
                    openFeatureDomain,
                )
                return
            }
            val releaseErrors = release()
            releaseErrors.forEach(error::addSuppressed)
            if (configuration.initialization.failFast) {
                logger.error(
                    "Tally runtime '{}' failed to initialize (provider {}, openFeatureDomain {}); failing fast",
                    configuration.name,
                    provider.providerId,
                    openFeatureDomain,
                    error,
                )
                // A concurrent close() may already have moved the lifecycle on; it owns the final transition then.
                runCatching { lifecycle.markInitializationFailed() }
                throw error
            }
            failure = error
            logger.error(
                "Tally runtime '{}' failed to initialize (provider {}, openFeatureDomain {}); failFast is false, " +
                    "continuing: every evaluation returns the caller default",
                configuration.name,
                provider.providerId,
                openFeatureDomain,
                error,
            )
            markReadyOrAbort()
        }

        private fun markReadyOrAbort() {
            try {
                lifecycle.markReady()
            } catch (e: FeatureToggleStateException) {
                // close() won the race; it releases the provider and domain itself.
                throw FeatureToggleInitializationException("Runtime was closed during initialization (domain '$openFeatureDomain')", e)
            }
        }

        override fun close() {
            if (!lifecycle.beginClose()) return
            val errors = release()
            lifecycle.markClosed()
            if (errors.isEmpty()) {
                logger.info("Tally runtime '{}' closed (openFeatureDomain {})", configuration.name, openFeatureDomain)
            } else {
                logger.warn(
                    "Errors while closing Tally runtime '{}' (openFeatureDomain {})",
                    configuration.name,
                    openFeatureDomain,
                    errors.first(),
                )
                val e = FeatureToggleException("Errors while closing the runtime for domain '$openFeatureDomain'", errors.first())
                errors.drop(1).forEach(e::addSuppressed)
                throw e
            }
        }

        /** Binds the provider and waits for it, bounded by the configured timeout. Returns the failure, or `null`. */
        private fun bindProvider(): FeatureToggleInitializationException? {
            val timeout = configuration.initialization.timeout
            val executor =
                Executors.newSingleThreadExecutor { task ->
                    Thread(task, "tally-init-${configuration.name}").apply { isDaemon = true }
                }
            logger.debug("Binding provider {} to domain '{}' (timeout {})", provider.providerId, openFeatureDomain, timeout)
            val future = executor.submit { api.setProviderAndWait(openFeatureDomain, provider.featureProvider) }
            return try {
                future.get(timeout.toMillis(), TimeUnit.MILLISECONDS)
                null
            } catch (
                @Suppress("SwallowedException") _: TimeoutException,
            ) {
                future.cancel(true)
                FeatureToggleInitializationException("Initialization timed out after $timeout (domain '$openFeatureDomain')")
            } catch (e: ExecutionException) {
                FeatureToggleInitializationException("Initialization failed (domain '$openFeatureDomain')", e.cause ?: e)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                future.cancel(true)
                FeatureToggleInitializationException("Initialization interrupted (domain '$openFeatureDomain')", e)
            } finally {
                executor.shutdownNow()
            }
        }

        /** Releases the domain and the managed provider exactly once. Returns the errors that occurred. */
        private fun release(): List<Throwable> {
            if (!released.compareAndSet(false, true)) return emptyList()
            val errors = ArrayList<Throwable>(2)
            logger.debug("Releasing domain '{}' and provider {}", openFeatureDomain, provider.providerId)
            runCatching { api.setProviderAndWait(openFeatureDomain, defaultValueProvider) }.onFailure { errors += it }
            runCatching { provider.close() }.onFailure { errors += it }
            runCatching { bounded?.close() }.onFailure { errors += it }
            return errors
        }

        private companion object {
            val logger: Logger = LoggerFactory.getLogger(OpenFeatureRuntime::class.java)
        }
    }
