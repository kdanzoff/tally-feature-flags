package io.github.kdanzoff.tally.provider.growthbook

import dev.openfeature.sdk.FeatureProvider
import dev.openfeature.sdk.MutableContext
import io.github.kdanzoff.tally.openfeature.spi.OpenFeatureManagedProvider
import java.time.Duration

fun config(
    server: FeatureServer,
    refreshInterval: Duration = Duration.ofSeconds(60),
    requestTimeout: Duration = Duration.ofSeconds(10),
) = GrowthBookFeatureProviderConfiguration
    .builder(server.key)
    .apiHost(server.apiHost)
    .refreshInterval(refreshInterval)
    .requestTimeout(requestTimeout)
    .build()

fun managed(configuration: GrowthBookFeatureProviderConfiguration): OpenFeatureManagedProvider =
    GrowthBookFeatureProviderFactory().create(configuration) as OpenFeatureManagedProvider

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
