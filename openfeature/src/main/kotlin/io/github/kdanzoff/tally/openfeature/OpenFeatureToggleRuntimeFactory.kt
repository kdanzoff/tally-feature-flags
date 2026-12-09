package io.github.kdanzoff.tally.openfeature

import dev.openfeature.sdk.OpenFeatureAPI
import io.github.kdanzoff.tally.core.FeatureToggleConfiguration
import io.github.kdanzoff.tally.core.FeatureToggleInitializationException
import io.github.kdanzoff.tally.core.FeatureToggleRuntime
import io.github.kdanzoff.tally.core.spi.FeatureProviderConfiguration
import io.github.kdanzoff.tally.core.spi.FeatureProviderFactory
import io.github.kdanzoff.tally.core.spi.ManagedFeatureProvider
import io.github.kdanzoff.tally.openfeature.spi.OpenFeatureManagedProvider
import org.slf4j.LoggerFactory
import java.util.Collections

/**
 * Composition root that turns a [FeatureToggleConfiguration] plus one provider-specific [FeatureProviderConfiguration] into an
 * [FeatureToggleRuntime]. Provider factories are registered explicitly (no reflection, no classpath scanning), keyed by the
 * exact class of the [FeatureProviderConfiguration] they accept:
 *
 * ```
 * val factory = OpenFeatureToggleRuntimeFactory.builder().register(PostHogFeatureProviderFactory()).build()
 * val runtime = factory.create(FeatureToggleConfiguration("main"), PostHogFeatureProviderConfiguration(...))
 * runtime.initialize()
 * ```
 *
 * The factory is immutable and holds no static state; it can create any number of independent runtimes. Every runtime owns
 * exactly one provider, created from exactly one configuration.
 */
public class OpenFeatureToggleRuntimeFactory private constructor(
    private val factories: Map<Class<out FeatureProviderConfiguration>, FeatureProviderFactory<*>>,
    private val api: OpenFeatureAPI,
) {
    /**
     * Creates an UNINITIALIZED runtime; call [FeatureToggleRuntime.initialize] (or let Spring do it) afterwards.
     *
     * @throws FeatureToggleInitializationException if no factory is registered for the class of [featureProviderConfiguration] (the message
     *   names the class, never its content), if the registered factory fails, or if it does not produce an
     *   [OpenFeatureManagedProvider]. A provider that was already created is closed before the exception propagates.
     */
    public fun create(
        configuration: FeatureToggleConfiguration,
        featureProviderConfiguration: FeatureProviderConfiguration,
    ): FeatureToggleRuntime {
        val type = featureProviderConfiguration.javaClass
        val factory = factories[type] ?: throw unregistered(type)
        val managed = createManagedFeatureProvider(factory, featureProviderConfiguration)
        logger.debug("Creating runtime '{}' (provider {})", configuration.name, managed.providerId)
        return try {
            OpenFeatureRuntime(configuration, requireOpenFeatureProvider(managed), api)
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            runCatching { managed.close() }.onFailure(e::addSuppressed)
            throw e as? FeatureToggleInitializationException
                ?: FeatureToggleInitializationException("Could not create the runtime for provider '${managed.providerId}'", e)
        }
    }

    private fun unregistered(type: Class<out FeatureProviderConfiguration>) =
        FeatureToggleInitializationException(
            "No provider factory registered for configuration type ${type.name}; registered: " +
                factories.keys.joinToString { it.name }.ifEmpty { "none" },
        )

    private fun requireOpenFeatureProvider(managed: ManagedFeatureProvider): OpenFeatureManagedProvider =
        managed as? OpenFeatureManagedProvider
            ?: throw FeatureToggleInitializationException(
                "Provider '${managed.providerId}' (${managed.javaClass.name}) is not an OpenFeatureManagedProvider",
            )

    private fun createManagedFeatureProvider(
        factory: FeatureProviderFactory<*>,
        featureProviderConfiguration: FeatureProviderConfiguration,
    ): ManagedFeatureProvider =
        try {
            @Suppress("UNCHECKED_CAST") // safe: the registry key is the configuration class the factory was registered for
            (factory as FeatureProviderFactory<FeatureProviderConfiguration>).create(featureProviderConfiguration)
        } catch (e: FeatureToggleInitializationException) {
            throw e
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            throw FeatureToggleInitializationException("Provider factory ${factory.javaClass.name} failed to create a provider", e)
        }

    /** Immutable builder: every [register] returns a new builder and leaves the receiver unchanged. */
    public class Builder private constructor(
        private val factories: Map<Class<out FeatureProviderConfiguration>, FeatureProviderFactory<*>>,
        private val api: OpenFeatureAPI?,
    ) {
        internal constructor() : this(emptyMap(), null)

        /**
         * Registers [factory] for the configuration class [C].
         *
         * @throws FeatureToggleInitializationException if [C] is already registered.
         */
        public inline fun <reified C : FeatureProviderConfiguration> register(factory: FeatureProviderFactory<C>): Builder =
            register(C::class.java, factory)

        /**
         * Java-friendly registration, see the reified overload.
         *
         * @throws FeatureToggleInitializationException if [configurationType] is already registered.
         */
        public fun <C : FeatureProviderConfiguration> register(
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
        public fun build(): OpenFeatureToggleRuntimeFactory {
            if (factories.isEmpty()) throw FeatureToggleInitializationException("At least one provider factory must be registered")
            return OpenFeatureToggleRuntimeFactory(
                Collections.unmodifiableMap(LinkedHashMap(factories)),
                api ?: OpenFeatureAPI.getInstance(),
            )
        }
    }

    public companion object {
        private val logger = LoggerFactory.getLogger(OpenFeatureToggleRuntimeFactory::class.java)

        /** Starts a new, empty builder. */
        @JvmStatic
        public fun builder(): Builder = Builder()
    }
}
