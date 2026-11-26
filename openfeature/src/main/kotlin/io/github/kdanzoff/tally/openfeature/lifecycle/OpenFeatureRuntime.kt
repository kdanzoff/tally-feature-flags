package io.github.kdanzoff.tally.openfeature.lifecycle

import dev.openfeature.sdk.NoOpProvider
import dev.openfeature.sdk.OpenFeatureAPI
import io.github.kdanzoff.tally.core.application.api.FeatureToggle
import io.github.kdanzoff.tally.core.application.api.FeatureToggleRuntime
import io.github.kdanzoff.tally.core.application.api.RuntimeState
import io.github.kdanzoff.tally.core.application.service.FeatureEvaluationService
import io.github.kdanzoff.tally.core.application.service.ReadyGuardedFeatureToggle
import io.github.kdanzoff.tally.core.application.service.RuntimeLifecycle
import io.github.kdanzoff.tally.core.configuration.FeatureToggleConfiguration
import io.github.kdanzoff.tally.core.domain.exception.FeatureToggleException
import io.github.kdanzoff.tally.core.domain.exception.FeatureToggleInitializationException
import io.github.kdanzoff.tally.core.domain.exception.FeatureToggleStateException
import io.github.kdanzoff.tally.openfeature.adapter.OpenFeatureEvaluationAdapter
import io.github.kdanzoff.tally.openfeature.adapter.OpenFeatureManagedProvider
import java.util.UUID
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * [FeatureToggleRuntime] backed by OpenFeature. Each runtime binds its provider to its own unique OpenFeature domain
 * (`"<configured domain>#<random UUID>"`) on [api]; it never sets the default provider or the global context and never
 * calls the global `OpenFeatureAPI.shutdown()`.
 *
 * On [close] (or a failed initialization) the domain is rebound to a [NoOpProvider], which makes OpenFeature shut
 * down this runtime's provider (OpenFeature 1.23.0 has no per-domain unbind), and then [provider] is closed so
 * vendor resources are released. The small `domain -> NoOpProvider` entry stays in the SDK (see ADR 0003).
 *
 * With `failFast = false` a failed or timed-out initialization does not throw: the runtime becomes READY, [initializationError]
 * holds the cause and evaluations return the caller defaults.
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

        /** The unique OpenFeature domain used by this runtime. */
        public val domain: String = "${configuration.domain}#${UUID.randomUUID()}"

        @Volatile
        private var failure: Throwable? = null

        /** Why initialization failed when `failFast = false`; `null` otherwise. */
        public val initializationError: Throwable? get() = failure

        override val featureToggle: FeatureToggle =
            ReadyGuardedFeatureToggle(
                FeatureEvaluationService(OpenFeatureEvaluationAdapter(api.getClient(domain)), configuration.defaultContext),
                lifecycle,
            )

        override val state: RuntimeState get() = lifecycle.state

        override fun initialize() {
            if (!lifecycle.beginInitialize()) return
            val error = bindProvider()
            if (error == null) {
                markReadyOrAbort()
                return
            }
            val releaseErrors = release()
            releaseErrors.forEach(error::addSuppressed)
            if (configuration.initialization.failFast) {
                // A concurrent close() may already have moved the lifecycle on; it owns the final transition then.
                runCatching { lifecycle.markInitializationFailed() }
                throw error
            }
            failure = error
            markReadyOrAbort()
        }

        private fun markReadyOrAbort() {
            try {
                lifecycle.markReady()
            } catch (e: FeatureToggleStateException) {
                // close() won the race; it releases the provider and domain itself.
                throw FeatureToggleInitializationException("Runtime was closed during initialization (domain '$domain')", e)
            }
        }

        override fun close() {
            if (!lifecycle.beginClose()) return
            val errors = release()
            lifecycle.markClosed()
            if (errors.isNotEmpty()) {
                val e = FeatureToggleException("Errors while closing the runtime for domain '$domain'", errors.first())
                errors.drop(1).forEach(e::addSuppressed)
                throw e
            }
        }

        /** Binds the provider and waits for it, bounded by the configured timeout. Returns the failure, or `null`. */
        private fun bindProvider(): FeatureToggleInitializationException? {
            val timeout = configuration.initialization.timeout
            val executor =
                Executors.newSingleThreadExecutor { task ->
                    Thread(task, "tally-init-${configuration.domain}").apply { isDaemon = true }
                }
            val future = executor.submit { api.setProviderAndWait(domain, provider.featureProvider) }
            return try {
                future.get(timeout.toMillis(), TimeUnit.MILLISECONDS)
                null
            } catch (
                @Suppress("SwallowedException") e: TimeoutException,
            ) {
                future.cancel(true)
                FeatureToggleInitializationException("Initialization timed out after $timeout (domain '$domain')")
            } catch (e: ExecutionException) {
                FeatureToggleInitializationException("Initialization failed (domain '$domain')", e.cause ?: e)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                future.cancel(true)
                FeatureToggleInitializationException("Initialization interrupted (domain '$domain')", e)
            } finally {
                executor.shutdownNow()
            }
        }

        /** Releases the domain and the managed provider exactly once. Returns the errors that occurred. */
        private fun release(): List<Throwable> {
            if (!released.compareAndSet(false, true)) return emptyList()
            val errors = ArrayList<Throwable>(2)
            runCatching { api.setProviderAndWait(domain, NoOpProvider()) }.onFailure { errors += it }
            runCatching { provider.close() }.onFailure { errors += it }
            return errors
        }
    }
