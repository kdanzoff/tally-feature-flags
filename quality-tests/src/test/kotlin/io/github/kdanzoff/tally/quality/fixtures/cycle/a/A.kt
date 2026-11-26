package io.github.kdanzoff.tally.quality.fixtures.cycle.a

import io.github.kdanzoff.tally.quality.fixtures.cycle.b.B

/** Half of a deliberate package cycle (a -> b -> a). */
class A {
    fun b(): B = B()
}
