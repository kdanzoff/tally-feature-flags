package io.github.kdanzoff.tally.core.architecture

import com.tngtech.archunit.core.domain.JavaClasses
import com.tngtech.archunit.core.importer.ClassFileImporter
import com.tngtech.archunit.core.importer.ImportOption
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes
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
    fun `core depends only on jdk, kotlin, kotlin-result and itself`() {
        classes()
            .that()
            .resideInAPackage("$root..")
            .should()
            .onlyDependOnClassesThat()
            .resideInAnyPackage("$root..", "java..", "kotlin..", "org.jetbrains..", "com.github.michaelbull.result..")
            .check(imported)
    }

    @Test
    fun `domain does not depend on application or configuration`() {
        classes()
            .that()
            .resideInAPackage("$root.domain..")
            .should()
            .onlyDependOnClassesThat()
            .resideOutsideOfPackages("$root.application..", "$root.configuration..")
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
    fun `no framework or vendor dependencies`() {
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
                "org.slf4j..",
            ).check(imported)
    }
}
