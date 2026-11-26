package io.github.kdanzoff.tally.samples.boot3

import io.github.kdanzoff.tally.core.application.api.FeatureToggleRuntime
import io.github.kdanzoff.tally.core.application.api.RuntimeState
import org.springframework.boot.WebApplicationType
import org.springframework.boot.builder.SpringApplicationBuilder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class SampleApplicationTest {
    @Test
    fun `application yml wires Tally, unreachable host returns the caller default`() {
        val ctx =
            SpringApplicationBuilder(SampleApplication::class.java)
                .web(WebApplicationType.NONE)
                .run()
        val runtime = ctx.getBean(FeatureToggleRuntime::class.java)
        assertEquals(RuntimeState.READY, runtime.state)
        assertFalse(ctx.getBean(CheckoutService::class.java).newCheckoutEnabled("user-1"))
        ctx.close()
        assertEquals(RuntimeState.CLOSED, runtime.state)
    }
}
