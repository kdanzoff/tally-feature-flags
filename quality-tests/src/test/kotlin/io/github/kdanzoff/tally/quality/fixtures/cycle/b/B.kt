package io.github.kdanzoff.tally.quality.fixtures.cycle.b

import io.github.kdanzoff.tally.quality.fixtures.cycle.a.A

/** Other half of a deliberate package cycle. */
class B {
    fun a(): A = A()
}
