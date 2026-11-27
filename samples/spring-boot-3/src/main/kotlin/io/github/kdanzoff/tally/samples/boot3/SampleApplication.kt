package io.github.kdanzoff.tally.samples.boot3

import io.github.kdanzoff.tally.core.application.api.FeatureToggle
import io.github.kdanzoff.tally.core.domain.model.FeatureContext
import io.github.kdanzoff.tally.core.domain.model.FeatureKey
import org.springframework.beans.factory.getBean
import org.springframework.boot.SpringApplication
import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.stereotype.Service

/** Small service that uses the injected [FeatureToggle]; the caller default wins on any failure. */
@Service
class CheckoutService(
    private val toggle: FeatureToggle,
) {
    fun newCheckoutEnabled(userId: String): Boolean =
        toggle.isEnabled(FeatureKey("new-checkout"), defaultValue = false, context = FeatureContext(userId))
}

@SpringBootApplication
class SampleApplication

fun main() {
    SpringApplication.run(SampleApplication::class.java).use { ctx ->
        println("new-checkout enabled: ${ctx.getBean<CheckoutService>().newCheckoutEnabled("user-42")}")
    }
}
