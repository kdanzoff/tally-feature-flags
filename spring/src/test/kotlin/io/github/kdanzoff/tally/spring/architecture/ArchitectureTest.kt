package io.github.kdanzoff.tally.spring.architecture

import com.tngtech.archunit.core.domain.JavaClasses
import com.tngtech.archunit.core.importer.ClassFileImporter
import com.tngtech.archunit.core.importer.ImportOption
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses
import kotlin.test.Test

class ArchitectureTest {
    private val root = "io.github.kdanzoff.tally.spring"
    private val imported: JavaClasses =
        ClassFileImporter().withImportOption(ImportOption.DoNotIncludeTests()).importPackages(root)

    @Test
    fun `classes were imported`() {
        check(imported.size >= 2) { "ArchUnit imported ${imported.size} classes" }
    }

    @Test
    fun `spring module main classes do not depend on provider modules or vendor sdks`() {
        noClasses()
            .that()
            .resideInAPackage("$root..")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage(
                "com.posthog..",
                "io.growthbook..",
                "growthbook..",
                "io.github.kdanzoff.tally.posthog..",
                "io.github.kdanzoff.tally.growthbook..",
                "org.springframework.boot..",
            ).check(imported)
    }
}
