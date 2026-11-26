package io.github.kdanzoff.tally.provider.growthbook

import dev.openfeature.sdk.FeatureProvider
import dev.openfeature.sdk.MutableContext
import io.github.kdanzoff.tally.openfeature.adapter.OpenFeatureManagedProvider
import io.github.kdanzoff.tally.provider.growthbook.configuration.GrowthBookProviderConfiguration
import io.github.kdanzoff.tally.provider.growthbook.configuration.GrowthBookProviderFactory
import java.time.Duration

fun config(
    server: FeatureServer,
    refreshInterval: Duration = Duration.ofSeconds(60),
    requestTimeout: Duration = Duration.ofSeconds(10),
) = GrowthBookProviderConfiguration(server.key, server.apiHost, null, refreshInterval, requestTimeout)

fun managed(configuration: GrowthBookProviderConfiguration): OpenFeatureManagedProvider =
    GrowthBookProviderFactory().create(configuration) as OpenFeatureManagedProvider

fun FeatureProvider.ctx(
    id: String,
    plan: String,
) = MutableContext(id).add("plan", plan)

fun growthbookThreads(): Set<Thread> =
    Thread
        .getAllStackTraces()
        .keys
        .filter { it.isAlive && it.name.contains("growthbook", ignoreCase = true) }
        .toSet()
