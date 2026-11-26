package io.github.kdanzoff.tally.provider.growthbook.configuration

import io.github.kdanzoff.tally.core.application.port.FeatureProviderFactory
import io.github.kdanzoff.tally.core.application.port.ManagedFeatureProvider
import io.github.kdanzoff.tally.core.domain.exception.FeatureToggleInitializationException
import io.github.kdanzoff.tally.provider.growthbook.lifecycle.GrowthBookManagedProvider

/**
 * Creates the GrowthBook provider. Register it explicitly:
 * `FeatureToggleRuntimeFactory.builder().register(GrowthBookProviderFactory()).build()`.
 *
 * The GrowthBook Java SDK is NOT a dependency of this library (it is only published on JitPack). [create] first checks that the SDK
 * is on the classpath and otherwise throws a [FeatureToggleInitializationException] explaining how to add it. Each call creates a
 * new, independent SDK client (no static or shared state); the SDK client starts fetching only when the runtime initializes.
 *
 * Behaviour notes: features are evaluated per call with a per-call user context (never shared attributes); numbers come from
 * the SDK as doubles, so integer reads accept only whole numbers within the `Int` range; the on-disk SDK cache is disabled.
 */
public class GrowthBookProviderFactory internal constructor(
    private val sdkClassName: String,
) : FeatureProviderFactory<GrowthBookProviderConfiguration> {
    /** Creates a factory that looks for the real GrowthBook SDK. */
    public constructor() : this(SDK_CLIENT_CLASS)

    /**
     * @throws FeatureToggleInitializationException if the GrowthBook SDK is missing from the classpath or incompatible.
     */
    override fun create(configuration: GrowthBookProviderConfiguration): ManagedFeatureProvider {
        requireSdk()
        return try {
            GrowthBookManagedProvider.create(configuration)
        } catch (e: LinkageError) {
            throw FeatureToggleInitializationException(missingSdkMessage("could not be linked (${e.javaClass.simpleName})"), e)
        }
    }

    private fun requireSdk() {
        val loaders = listOfNotNull(javaClass.classLoader, Thread.currentThread().contextClassLoader)
        val found =
            loaders.any { loader ->
                try {
                    Class.forName(sdkClassName, false, loader)
                    true
                } catch (
                    @Suppress("SwallowedException") e: ClassNotFoundException,
                ) {
                    false
                } catch (
                    @Suppress("SwallowedException") e: LinkageError,
                ) {
                    false
                }
            }
        if (!found) throw FeatureToggleInitializationException(missingSdkMessage("was not found on the classpath"))
    }

    private fun missingSdkMessage(problem: String): String =
        "The GrowthBook Java SDK ($SDK_CLIENT_CLASS) $problem. It is published on JitPack only, so this library does not depend on it. " +
            "Add the JitPack repository (https://jitpack.io, ideally restricted to the group $SDK_GROUP) and the dependency " +
            "$SDK_COORDINATES to your build."

    private companion object {
        const val SDK_CLIENT_CLASS = "growthbook.sdk.java.multiusermode.GrowthBookClient"
        const val SDK_GROUP = "com.github.growthbook.growthbook-sdk-java"
        const val SDK_COORDINATES = "$SDK_GROUP:lib:0.13.0 (or a compatible 0.13.x release)"
    }
}
