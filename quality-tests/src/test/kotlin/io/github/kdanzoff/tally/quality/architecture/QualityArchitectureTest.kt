package io.github.kdanzoff.tally.quality.architecture

import com.tngtech.archunit.core.domain.JavaClasses
import com.tngtech.archunit.core.importer.ClassFileImporter
import com.tngtech.archunit.lang.ArchRule
import com.tngtech.archunit.library.GeneralCodingRules
import io.github.kdanzoff.tally.quality.architecture.Modules.ROOT
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Cross-module architecture rules (spec sections 15-16, docs/design/e7-quality.md Q1), run on the main classes of ALL modules. */
class QualityArchitectureTest {
    @Test
    fun `every module was imported`() {
        listOf(
            "core" to Modules.core,
            "openfeature" to Modules.openfeature,
            "growthbook" to Modules.growthbook,
            "posthog" to Modules.posthog,
            "spring" to Modules.spring,
            "boot3" to Modules.boot3,
            "boot4" to Modules.boot4,
        ).forEach { (name, classes) -> assertTrue(classes.size >= 1, "ArchUnit imported ${classes.size} classes for $name") }
        assertTrue(Modules.all.size >= Modules.core.size + Modules.openfeature.size)
        // Sanity anchors for the rules below: well-known classes of core, the adapter and a provider are in the import.
        listOf(
            "$ROOT.core.FeatureToggle",
            "$ROOT.openfeature.OpenFeatureRuntime",
            "$ROOT.provider.posthog.PostHogFeatureProviderFactory",
            "$ROOT.provider.growthbook.GrowthBookFeatureProviderFactory",
        ).forEach { assertTrue(Modules.all.contain(it), "$it missing from the ArchUnit import") }
    }

    // ---- core ----

    @Test
    fun `core depends only on kotlin, jdk, the slf4j api and itself`() {
        Rules
            .mustNotDependOn(
                "$ROOT.core..",
                *Rules.SPRING,
                *Rules.OPENFEATURE,
                *Rules.VENDOR,
                *Rules.LOGGING,
                "$ROOT.openfeature..",
                "$ROOT.provider..",
                "$ROOT.spring..",
            ).check(Modules.all)
    }

    @Test
    fun `core classes only use the jdk, kotlin, the slf4j api and core`() {
        com.tngtech.archunit.lang.syntax.ArchRuleDefinition
            .classes()
            .that()
            .resideInAPackage("$ROOT.core..")
            .should()
            .onlyDependOnClassesThat()
            .resideInAnyPackage("$ROOT.core..", "java..", "javax..", "kotlin..", "org.jetbrains..", "org.slf4j..")
            .check(Modules.all)
    }

    @Test
    fun `core public api does not depend on the spi package`() {
        // The root package is the public API; extension contracts (spi) depend on it, never the other way round.
        Rules.mustNotDependOn("$ROOT.core", "$ROOT.core.spi..").check(Modules.all)
    }

    @Test
    fun `core has no package cycles`() {
        Rules.freeOfCycles("$ROOT.core.(*)..").check(Modules.all)
    }

    @Test
    fun `public core api exposes no infrastructure type`() {
        val leaks = Rules.publicApiLeaks(Modules.all, "$ROOT.core")
        assertTrue(leaks.isEmpty(), "Public core API leaks infrastructure types:\n${leaks.joinToString("\n")}")
    }

    // ---- openfeature ----

    @Test
    fun `openfeature depends on neither spring, providers nor vendor sdks`() {
        Rules
            .mustNotDependOn(
                "$ROOT.openfeature..",
                *Rules.SPRING,
                *Rules.VENDOR,
                "$ROOT.provider..",
                "$ROOT.spring..",
            ).check(Modules.all)
    }

    @Test
    fun `openfeature is reachable only from outer layers`() {
        // core never depends on the anti-corruption layer.
        Rules.mustNotDependOn("$ROOT.core..", "$ROOT.openfeature..").check(Modules.all)
    }

    @Test
    fun `openfeature spi does not depend on the runtime implementation`() {
        Rules.mustNotDependOn("$ROOT.openfeature.spi..", "$ROOT.openfeature").check(Modules.all)
    }

    // ---- providers ----

    @Test
    fun `growthbook and posthog providers are independent`() {
        Rules.mustNotDependOn("$ROOT.provider.growthbook..", "$ROOT.provider.posthog..", "com.posthog..").check(Modules.all)
        Rules
            .mustNotDependOn("$ROOT.provider.posthog..", "$ROOT.provider.growthbook..", "io.growthbook..", "growthbook..")
            .check(Modules.all)
    }

    @Test
    fun `providers do not reference spring or the spring modules`() {
        Rules.mustNotDependOn("$ROOT.provider..", *Rules.SPRING, "$ROOT.spring..").check(Modules.all)
    }

    @Test
    fun `providers use no logging implementation`() {
        Rules.mustNotDependOn("$ROOT.provider..", "ch.qos..", "org.apache.logging..").check(Modules.all)
    }

    // ---- spring ----

    @Test
    fun `spring modules do not pull in a provider vendor sdk and boot generations are independent`() {
        Rules.mustNotDependOn("$ROOT.spring..", *Rules.VENDOR).check(Modules.all)
        Rules.mustNotDependOn("$ROOT.spring.boot3..", "$ROOT.spring.boot4..").check(Modules.all)
        Rules.mustNotDependOn("$ROOT.spring.boot4..", "$ROOT.spring.boot3..").check(Modules.all)
    }

    // ---- no cycles between modules ----

    @Test
    fun `no cycles between the modules top packages`() {
        Rules.freeOfCycles("$ROOT.(*)..").check(Modules.all)
        // provider.growthbook and provider.posthog are slices of their own
        Rules.freeOfCycles("$ROOT.provider.(*)..").check(Modules.all)
        Rules.freeOfCycles("$ROOT.spring.(*)..").check(Modules.all)
    }

    // ---- OpenFeature global state ----

    @Test
    fun `no global openfeature shutdown, context or hooks in main code`() {
        Rules.noGlobalOpenFeatureCalls().check(Modules.all)
    }

    @Test
    fun `no default provider binding in main code`() {
        Rules.noDefaultProviderBinding().check(Modules.all)
    }

    // ---- static state, coding rules ----

    @Test
    fun `no mutable static fields`() {
        Rules.noMutableStaticFields().check(Modules.all)
        Rules.noStaticMutableContainers().check(Modules.all)
    }

    @Test
    fun `no standard streams and no logging implementation in any main code`() {
        GeneralCodingRules.NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS.check(Modules.all)
        // ADR 0007: libraries log through the SLF4J API only; the application brings the implementation.
        Rules.mustNotDependOn("$ROOT..", *Rules.LOGGING).check(Modules.all)
    }

    @Test
    fun `no module ships a logging implementation in its published dependencies`() {
        val offenders = Rules.publishedLoggingImplementations(rootProjectDir())
        assertTrue(offenders.isEmpty(), "Logging implementations in main/published dependencies: $offenders")
    }

    private fun rootProjectDir(): java.io.File = java.io.File(System.getProperty("tally.root.dir") ?: error("tally.root.dir is not set"))

    // ---- negative fixtures: prove each rule bites ----

    private val fixtures: JavaClasses =
        ClassFileImporter().importPackages("io.github.kdanzoff.tally.quality.fixtures")

    private fun assertViolates(
        rule: ArchRule,
        message: String,
    ) = assertTrue(rule.evaluate(fixtures).hasViolation(), "Rule must fail on the fixtures: $message")

    @Test
    fun `negative - dependency rules fail on a class that uses an infrastructure type`() {
        assertViolates(
            Rules.mustNotDependOn("io.github.kdanzoff.tally.quality.fixtures..", *Rules.OPENFEATURE),
            "dependency on OpenFeature",
        )
    }

    @Test
    fun `negative - global openfeature calls and default provider binding are detected`() {
        assertViolates(Rules.noGlobalOpenFeatureCalls(), "shutdown / setEvaluationContext")
        assertViolates(Rules.noDefaultProviderBinding(), "setProvider(provider)")
        val shutdownMessages =
            Rules
                .noGlobalOpenFeatureCalls()
                .evaluate(fixtures)
                .failureReport.details
                .joinToString("\n")
        assertTrue("shutdown" in shutdownMessages && "setEvaluationContext" in shutdownMessages, shutdownMessages)
    }

    @Test
    fun `negative - logging implementations are detected`() {
        assertViolates(
            Rules.mustNotDependOn("io.github.kdanzoff.tally.quality.fixtures..", *Rules.LOGGING),
            "dependency on logback",
        )
        val fixtureBuild =
            """
            dependencies {
                implementation(libs.slf4j.api)
                runtimeOnly("org.slf4j:slf4j-simple:2.0.20")
                api(libs.logback.classic)
                testImplementation(libs.logback.classic)
            }
            """.trimIndent()
        assertEquals(
            listOf("runtimeOnly(\"org.slf4j:slf4j-simple:2.0.20\")", "api(libs.logback.classic)"),
            Rules.loggingImplementationLines(fixtureBuild),
        )
    }

    @Test
    fun `negative - mutable static state is detected`() {
        assertViolates(Rules.noMutableStaticFields(), "var in companion")
        assertViolates(Rules.noStaticMutableContainers(), "static MutableMap")
    }

    @Test
    fun `negative - package cycles are detected`() {
        assertViolates(Rules.freeOfCycles("io.github.kdanzoff.tally.quality.fixtures.cycle.(*).."), "a <-> b")
    }

    @Test
    fun `negative - public api leaks are detected`() {
        val leaks = Rules.publicApiLeaks(fixtures, "io.github.kdanzoff.tally.quality.fixtures")
        assertTrue(leaks.any { "dev.openfeature.sdk.Client" in it }, "return type leak not found: $leaks")
        assertTrue(leaks.any { "dev.openfeature.sdk.FeatureProvider" in it }, "parameter leak not found: $leaks")
        assertEquals(leaks.size, leaks.toSet().size)
    }
}
