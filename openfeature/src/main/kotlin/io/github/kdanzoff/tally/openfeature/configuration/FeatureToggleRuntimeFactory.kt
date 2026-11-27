package io.github.kdanzoff.tally.openfeature.configuration

import dev.openfeature.sdk.OpenFeatureAPI
import io.github.kdanzoff.tally.core.application.api.FeatureToggleRuntime
import io.github.kdanzoff.tally.core.application.spi.FeatureProviderFactory
import io.github.kdanzoff.tally.core.application.spi.ManagedFeatureProvider
import io.github.kdanzoff.tally.core.application.spi.ProviderConfiguration
import io.github.kdanzoff.tally.core.configuration.FeatureToggleConfiguration
import io.github.kdanzoff.tally.core.domain.exception.FeatureToggleInitializationException
import io.github.kdanzoff.tally.openfeature.adapter.OpenFeatureManagedProvider
import io.github.kdanzoff.tally.openfeature.lifecycle.OpenFeatureRuntime
import java.util.Collections

/**
 * Composition root that turns a [FeatureToggleConfiguration] plus one provider-specific [ProviderConfiguration] into an
 * [OpenFeatureRuntime]. Provider factories are registered explicitly (no reflection, no classpath scanning), keyed by the
 * exact class of the [ProviderConfiguration] they accept:
 *
 * ```
 * val factory = FeatureToggleRuntimeFactory.builder().register(PostHogProviderFactory()).build()
 * val runtime = factory.create(FeatureToggleConfiguration("main"), PostHogProviderConfiguration(...))
 * runtime.initialize()
 * ```
 *
 * The factory is immutable and holds no static state; it can create any number of independent runtimes. Every runtime owns
 * exactly one provider, created from exactly one configuration.
 */
public class FeatureToggleRuntimeFactory private constructor(
    private val factories: Map<Class<out ProviderConfiguration>, FeatureProviderFactory<*>>,
    private val api: OpenFeatureAPI,
) {
    /**
     * Creates an UNINITIALIZED runtime; call [FeatureToggleRuntime.initialize] (or let Spring do it) afterwards.
     *
     * @throws FeatureToggleInitializationException if no factory is registered for the class of [providerConfiguration] (the message
     *   names the class, never its content), if the registered factory fails, or if it does not produce an
     *   [OpenFeatureManagedProvider]. A provider that was already created is closed before the exception propagates.
     */
    public fun create(
        configuration: FeatureToggleConfiguration,
        providerConfiguration: ProviderConfiguration,
    ): FeatureToggleRuntime {
        val type = providerConfiguration.javaClass
        val factory = factories[type] ?: throw unregistered(type)
        val featureProvider = createManagedFeatureProvider(factory, providerConfiguration)
        return try {
            OpenFeatureRuntime(configuration, requireOpenFeature(featureProvider), api)
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            runCatching { featureProvider.close() }.onFailure(e::addSuppressed)
            throw e as? FeatureToggleInitializationException
                ?: FeatureToggleInitializationException("Could not create the runtime for provider '${featureProvider.providerId}'", e)
        }
    }

    private fun unregistered(type: Class<out ProviderConfiguration>) =
        FeatureToggleInitializationException(
            "No provider factory registered for configuration type ${type.name}; registered: " +
                factories.keys.joinToString { it.name }.ifEmpty { "none" },
        )

    private fun requireOpenFeature(managed: ManagedFeatureProvider): OpenFeatureManagedProvider =
        managed as? OpenFeatureManagedProvider
            ?: throw FeatureToggleInitializationException(
                "Provider '${managed.providerId}' (${managed.javaClass.name}) is not an OpenFeatureManagedProvider",
            )

    private fun createManagedFeatureProvider(
        factory: FeatureProviderFactory<*>,
        providerConfiguration: ProviderConfiguration,
    ): ManagedFeatureProvider =
        try {
            @Suppress("UNCHECKED_CAST") // safe: the registry key is the configuration class the factory was registered for
            (factory as FeatureProviderFactory<ProviderConfiguration>).create(providerConfiguration)
        } catch (e: FeatureToggleInitializationException) {
            throw e
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            throw FeatureToggleInitializationException("Provider factory ${factory.javaClass.name} failed to create a provider", e)
        }

    /** Immutable builder: every [register] returns a new builder and leaves the receiver unchanged. */
    public class Builder private constructor(
        private val factories: Map<Class<out ProviderConfiguration>, FeatureProviderFactory<*>>,
        private val api: OpenFeatureAPI?,
    ) {
        internal constructor() : this(emptyMap(), null)

        /**
         * Registers [factory] for the configuration class [C].
         *
         * @throws FeatureToggleInitializationException if [C] is already registered.
         */
        public inline fun <reified C : ProviderConfiguration> register(factory: FeatureProviderFactory<C>): Builder =
            register(C::class.java, factory)

        /**
         * Java-friendly registration, see the reified overload.
         *
         * @throws FeatureToggleInitializationException if [configurationType] is already registered.
         */
        public fun <C : ProviderConfiguration> register(
            configurationType: Class<C>,
            factory: FeatureProviderFactory<C>,
        ): Builder {
            if (configurationType in factories) {
                throw FeatureToggleInitializationException("A provider factory is already registered for ${configurationType.name}")
            }
            return Builder(factories + (configurationType to factory), api)
        }

        /** Uses [api] instead of `OpenFeatureAPI.getInstance()` (tests). */
        public fun openFeatureApi(api: OpenFeatureAPI): Builder = Builder(factories, api)

        /** Builds the factory. At least one provider factory must be registered. */
        public fun build(): FeatureToggleRuntimeFactory {
            if (factories.isEmpty()) throw FeatureToggleInitializationException("At least one provider factory must be registered")
            return FeatureToggleRuntimeFactory(Collections.unmodifiableMap(LinkedHashMap(factories)), api ?: OpenFeatureAPI.getInstance())
        }
    }

    public companion object {
        /** Starts a new, empty builder. */
        @JvmStatic
        public fun builder(): Builder = Builder()
    }
}
