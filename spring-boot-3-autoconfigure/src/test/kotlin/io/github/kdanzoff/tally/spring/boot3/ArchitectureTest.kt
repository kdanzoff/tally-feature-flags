package io.github.kdanzoff.tally.spring.boot3

import com.tngtech.archunit.core.importer.ClassFileImporter
import com.tngtech.archunit.core.importer.ImportOption
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses
import kotlin.test.Test

class ArchitectureTest {
    private val root = "io.github.kdanzoff.tally.spring.boot3"
    private val imported = ClassFileImporter().withImportOption(ImportOption.DoNotIncludeTests()).importPackages(root)

    @Test
    fun `only the provider specific configurations touch provider modules`() {
        check(imported.size >= 4) { "ArchUnit imported ${imported.size} classes" }
        noClasses()
            .that()
            .haveSimpleNameNotContaining("PostHogConfiguration")
            .and()
            .haveSimpleNameNotContaining("GrowthBookConfiguration")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage("io.github.kdanzoff.tally.provider..", "com.posthog..", "growthbook..")
            .check(imported)
    }
}
