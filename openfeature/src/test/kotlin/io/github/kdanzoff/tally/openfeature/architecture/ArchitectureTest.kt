package io.github.kdanzoff.tally.openfeature.architecture

import com.tngtech.archunit.core.domain.JavaClasses
import com.tngtech.archunit.core.importer.ClassFileImporter
import com.tngtech.archunit.core.importer.ImportOption
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes
import kotlin.test.Test

class ArchitectureTest {
    private val root = "io.github.kdanzoff.tally.openfeature"
    private val imported: JavaClasses =
        ClassFileImporter()
            .withImportOption(ImportOption.DoNotIncludeTests())
            // The shared contract suite (java-test-fixtures) is test code that lives under the same package root.
            .withImportOption { location -> !location.contains("testFixtures") && !location.contains("test-fixtures") }
            .importPackages(root)

    @Test
    fun `classes were imported`() {
        check(imported.size > 5) { "ArchUnit imported ${imported.size} classes" }
    }

    @Test
    fun `depends only on core, openfeature sdk, jdk and kotlin`() {
        classes()
            .that()
            .resideInAPackage("$root..")
            .should()
            .onlyDependOnClassesThat()
            .resideInAnyPackage(
                "$root..",
                "io.github.kdanzoff.tally.core..",
                "dev.openfeature..",
                "java..",
                "kotlin..",
                "org.jetbrains..",
            ).check(imported)
    }

    @Test
    fun `no spring, vendor or logging implementation dependencies`() {
        classes()
            .that()
            .resideInAPackage("$root..")
            .should()
            .onlyDependOnClassesThat()
            .resideOutsideOfPackages("org.springframework..", "io.growthbook..", "growthbook..", "com.posthog..", "org.slf4j..", "ch.qos..")
            .check(imported)
    }
}
