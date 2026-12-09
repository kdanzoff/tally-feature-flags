package io.github.kdanzoff.tally.spring.boot3

import io.github.kdanzoff.tally.core.EvaluationSettings
import io.github.kdanzoff.tally.core.FeatureContext
import io.github.kdanzoff.tally.core.FeatureToggle
import io.github.kdanzoff.tally.core.FeatureToggleConfiguration
import io.github.kdanzoff.tally.core.FeatureToggleInitializationException
import io.github.kdanzoff.tally.core.FeatureToggleRuntime
import io.github.kdanzoff.tally.core.InitializationSettings
import io.github.kdanzoff.tally.core.InvalidFeatureContextException
import io.github.kdanzoff.tally.core.spi.FeatureProviderConfiguration
import io.github.kdanzoff.tally.openfeature.OpenFeatureToggleRuntimeFactory
import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.core.io.ResourceLoader
import org.springframework.util.ClassUtils

/**
 * Tally auto-configuration for Spring Boot 3. Registered only through `AutoConfiguration.imports`.
 *
 * Every bean backs off to an application-supplied bean of the same type. The provider-specific configurations (imported, so
 * registered first)
 * and contribute the [OpenFeatureToggleRuntimeFactory] and [FeatureProviderConfiguration] of the selected provider; if none is available
 * this class registers fallbacks that fail the context with an explicit message (missing, unknown or unavailable provider).
 */
@AutoConfiguration
@ConditionalOnProperty(prefix = "tally", name = ["enabled"], havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(TallyProperties::class)
@Import(TallyPostHogConfiguration::class, TallyGrowthBookConfiguration::class)
public class TallyAutoConfiguration {
    /** Runtime-level configuration built from `tally.name`, `tally.initialization.*` and `tally.context.*`. */
    @Bean
    @ConditionalOnMissingBean
    public fun tallyFeatureToggleConfiguration(properties: TallyProperties): FeatureToggleConfiguration {
        val name = properties.name ?: throw FeatureToggleInitializationException("tally.name must be set")
        val defaults = InitializationSettings()
        return FeatureToggleConfiguration(
            name = name,
            defaultContext = defaultContext(properties),
            initialization =
                InitializationSettings(
                    failFast = properties.initialization.failFast,
                    timeout = properties.initialization.timeout ?: defaults.timeout,
                ),
            evaluation = EvaluationSettings(timeout = properties.evaluation.timeout),
        )
    }

    /** Validation failures name the attribute path (never the value) and point at the property that holds it. */
    private fun defaultContext(properties: TallyProperties): FeatureContext =
        try {
            FeatureContext(attributes = properties.context.attributes.mapValues { (_, value) -> normalize(value) as Any })
        } catch (e: InvalidFeatureContextException) {
            throw FeatureToggleInitializationException("Invalid tally.context.attributes: ${e.message}", e)
        }

    /** Fallback: no factory registered for a provider. Always fails with an explanation. */
    @Bean
    @ConditionalOnMissingBean
    public fun tallyFeatureRuntimeFactory(
        properties: TallyProperties,
        resourceLoader: ResourceLoader,
    ): OpenFeatureToggleRuntimeFactory = throw providerFailure(properties, resourceLoader.classLoader)

    /** Fallback: no provider configuration available. Always fails with an explanation. */
    @Bean
    @ConditionalOnMissingBean
    public fun tallyProviderConfiguration(
        properties: TallyProperties,
        resourceLoader: ResourceLoader,
    ): FeatureProviderConfiguration = throw providerFailure(properties, resourceLoader.classLoader)

    /** The runtime: initialized on bean creation, closed with the context (never touches the global OpenFeature API). */
    @Bean(initMethod = "initialize", destroyMethod = "close")
    @ConditionalOnMissingBean
    public fun tallyFeatureToggleRuntime(
        factory: OpenFeatureToggleRuntimeFactory,
        configuration: FeatureToggleConfiguration,
        featureProviderConfiguration: FeatureProviderConfiguration,
    ): FeatureToggleRuntime = factory.create(configuration, featureProviderConfiguration)

    /** The evaluation entry point. */
    @Bean
    @ConditionalOnMissingBean
    public fun tallyFeatureToggle(runtime: FeatureToggleRuntime): FeatureToggle = runtime.featureToggle

    private fun providerFailure(
        properties: TallyProperties,
        classLoader: ClassLoader?,
    ): FeatureToggleInitializationException {
        val selected = properties.provider?.trim()?.lowercase()
        val message =
            when {
                selected.isNullOrEmpty() ->
                    "tally.provider is not set. Set it to one of ${PROVIDERS.keys.joinToString()}, define your own " +
                        "OpenFeatureToggleRuntimeFactory and FeatureProviderConfiguration beans, or set tally.enabled=false"
                selected !in PROVIDERS ->
                    "Unknown tally.provider '${properties.provider}'. Valid values: ${PROVIDERS.keys.joinToString()}"
                else -> {
                    val (artifact, probe) = PROVIDERS.getValue(selected)
                    if (ClassUtils.isPresent(probe, classLoader)) {
                        "tally.provider=$selected could not be wired: define both a OpenFeatureToggleRuntimeFactory and a " +
                            "FeatureProviderConfiguration bean, or check that tally.enabled is not false"
                    } else {
                        "tally.provider=$selected requires the module io.github.kdanzoff:$artifact on the classpath; add it to your build"
                    }
                }
            }
        return FeatureToggleInitializationException(message)
    }

    private companion object {
        /**
         * Boot binds an indexed YAML/properties list (`a[0]`, `a[1]`) under a `Map<String, Any>` value as a map keyed `"0"`, `"1"`.
         * Maps whose keys are exactly the consecutive indexes `0..n-1` are turned back into lists, recursively.
         */
        fun normalize(value: Any?): Any? =
            when (value) {
                is Map<*, *> -> {
                    val entries = value.entries.associate { it.key.toString() to normalize(it.value) }
                    val indexes = entries.keys.map { it.toIntOrNull() }
                    if (entries.isNotEmpty() && indexes.none { it == null } && indexes.sortedBy { it } == List(entries.size) { it }) {
                        entries.entries.sortedBy { it.key.toInt() }.map { it.value }
                    } else {
                        entries
                    }
                }
                is List<*> -> value.map(::normalize)
                else -> value
            }

        /** Valid provider values: artifact id and a class that proves the module is present. */
        val PROVIDERS: Map<String, Pair<String, String>> =
            linkedMapOf(
                "growthbook" to ("tallyff-provider-growthbook" to GROWTHBOOK_FACTORY),
                "posthog" to ("tallyff-provider-posthog" to POSTHOG_FACTORY),
            )
    }
}

internal const val POSTHOG_FACTORY: String = "io.github.kdanzoff.tally.provider.posthog.PostHogFeatureProviderFactory"
internal const val GROWTHBOOK_FACTORY: String = "io.github.kdanzoff.tally.provider.growthbook.GrowthBookFeatureProviderFactory"
