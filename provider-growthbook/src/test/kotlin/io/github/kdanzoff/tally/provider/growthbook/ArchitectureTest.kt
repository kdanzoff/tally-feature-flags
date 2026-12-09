package io.github.kdanzoff.tally.provider.growthbook

import com.tngtech.archunit.core.domain.JavaClasses
import com.tngtech.archunit.core.importer.ClassFileImporter
import com.tngtech.archunit.core.importer.ImportOption
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses
import kotlin.test.Test

class ArchitectureTest {
    private val root = "io.github.kdanzoff.tally.provider.growthbook"
    private val imported: JavaClasses =
        ClassFileImporter().withImportOption(ImportOption.DoNotIncludeTests()).importPackages(root)

    @Test
    fun `classes were imported`() {
        check(imported.size > 3) { "ArchUnit imported ${imported.size} classes" }
    }

    @Test
    fun `no dependency on posthog, spring or logging implementations`() {
        noClasses()
            .that()
            .resideInAPackage("$root..")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage(
                "com.posthog..",
                "io.github.kdanzoff.tally.provider.posthog..",
                "org.springframework..",
                "ch.qos..",
                "org.apache.logging..",
            ).check(imported)
    }

    @Test
    fun `depends only on core, openfeature, the growthbook sdk, gson, the slf4j api, jdk and kotlin`() {
        classes()
            .that()
            .resideInAPackage("$root..")
            .should()
            .onlyDependOnClassesThat()
            .resideInAnyPackage(
                "$root..",
                "io.github.kdanzoff.tally.core..",
                "io.github.kdanzoff.tally.openfeature..",
                "dev.openfeature..",
                "org.slf4j..",
                "growthbook.sdk.java..",
                "com.google.gson..",
                "java..",
                "kotlin..",
                "org.jetbrains..",
            ).check(imported)
    }

    @Test
    fun `the public configuration class uses no sdk, okhttp or gson type`() {
        noClasses()
            .that()
            .resideInAPackage(root)
            .and()
            .haveSimpleNameStartingWith("GrowthBookFeatureProviderConfiguration")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage("growthbook..", "com.google.gson..", "okhttp3..", "com.squareup..")
            .because("only the provider and managed-provider classes may touch vendor types")
            .check(imported)
    }
}
