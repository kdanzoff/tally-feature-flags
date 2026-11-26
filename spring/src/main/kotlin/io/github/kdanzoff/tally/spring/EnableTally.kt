package io.github.kdanzoff.tally.spring

import org.springframework.context.annotation.Import

/** Enables Tally in a plain Spring Framework application by importing [TallyConfiguration]. */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
@MustBeDocumented
@Import(TallyConfiguration::class)
public annotation class EnableTally
