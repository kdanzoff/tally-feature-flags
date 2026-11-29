package io.github.kdanzoff.tally.core

import com.tngtech.archunit.core.domain.JavaClasses
import com.tngtech.archunit.core.importer.ClassFileImporter
import com.tngtech.archunit.core.importer.ImportOption
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses
import com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices
import kotlin.test.Test

class ArchitectureTest {
    private val root = "io.github.kdanzoff.tally.core"
    private val imported: JavaClasses =
        ClassFileImporter().withImportOption(ImportOption.DoNotIncludeTests()).importPackages(root)

    @Test
    fun `classes were imported`() {
        check(imported.size > 10) { "ArchUnit imported ${imported.size} classes" }
    }

    @Test
    fun `core depends only on jdk, kotlin, the slf4j api and itself`() {
        classes()
            .that()
            .resideInAPackage("$root..")
            .should()
            .onlyDependOnClassesThat()
            .resideInAnyPackage("$root..", "java..", "kotlin..", "org.jetbrains..", "org.slf4j..")
            .check(imported)
    }

    @Test
    fun `public api in the root package does not depend on the spi package`() {
        noClasses()
            .that()
            .resideInAPackage(root)
            .should()
            .dependOnClassesThat()
            .resideInAPackage("$root.spi..")
            .because("extension contracts depend on the public api, never the other way round")
            .check(imported)
    }

    @Test
    fun `no cycles between top level packages`() {
        slices()
            .matching("$root.(*)..")
            .should()
            .beFreeOfCycles()
            .check(imported)
    }

    @Test
    fun `no framework, vendor or logging implementation dependencies`() {
        classes()
            .that()
            .resideInAPackage("$root..")
            .should()
            .onlyDependOnClassesThat()
            .resideOutsideOfPackages(
                "org.springframework..",
                "dev.openfeature..",
                "io.growthbook..",
                "com.posthog..",
                "ch.qos..",
                "org.apache.logging..",
                "org.apache.commons.logging..",
            ).check(imported)
    }
}
