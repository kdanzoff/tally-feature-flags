package io.github.kdanzoff.tally.samples.framework

import io.github.kdanzoff.tally.core.application.api.FeatureToggleRuntime
import io.github.kdanzoff.tally.core.application.api.RuntimeState
import org.springframework.context.annotation.AnnotationConfigApplicationContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class AppTest {
    @Test
    fun `unreachable host returns the caller default and the context closes the runtime`() {
        val ctx = AnnotationConfigApplicationContext(AppConfig::class.java)
        val runtime = ctx.getBean(FeatureToggleRuntime::class.java)
        assertEquals(RuntimeState.READY, runtime.state)
        assertFalse(ctx.getBean(CheckoutService::class.java).newCheckoutEnabled("user-1"))
        ctx.close()
        assertEquals(RuntimeState.CLOSED, runtime.state)
    }
}
