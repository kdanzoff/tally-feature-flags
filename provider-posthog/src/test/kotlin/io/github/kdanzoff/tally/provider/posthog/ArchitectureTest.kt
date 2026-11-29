package io.github.kdanzoff.tally.provider.posthog

import com.tngtech.archunit.core.domain.JavaClasses
import com.tngtech.archunit.core.domain.JavaModifier
import com.tngtech.archunit.core.importer.ClassFileImporter
import com.tngtech.archunit.core.importer.ImportOption
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses
import kotlin.test.Test

class ArchitectureTest {
    private val root = "io.github.kdanzoff.tally.provider.posthog"
    private val imported: JavaClasses =
        ClassFileImporter().withImportOption(ImportOption.DoNotIncludeTests()).importPackages(root)

    @Test
    fun `classes were imported`() {
        check(imported.size >= 3) { "ArchUnit imported ${imported.size} classes" }
    }

    @Test
    fun `no dependency on growthbook, spring, logging implementations or the other provider`() {
        noClasses()
            .that()
            .resideInAPackage("$root..")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage(
                "org.springframework..",
                "io.growthbook..",
                "growthbook..",
                "io.github.kdanzoff.tally.provider.growthbook..",
                "ch.qos..",
                "org.apache.logging..",
            ).check(imported)
    }

    @Test
    fun `depends only on tally, posthog, openfeature, the slf4j api, jdk and kotlin`() {
        classes()
            .that()
            .resideInAPackage("$root..")
            .should()
            .onlyDependOnClassesThat()
            .resideInAnyPackage(
                "$root..",
                "io.github.kdanzoff.tally.core..",
                "io.github.kdanzoff.tally.openfeature..",
                "com.posthog..",
                "dev.openfeature..",
                "org.slf4j..",
                "java..",
                "kotlin..",
                "org.jetbrains..",
            ).check(imported)
    }

    @Test
    fun `public signatures expose no posthog, okhttp or gson type`() {
        val forbidden = listOf("com.posthog.", "okhttp3.", "okio.", "com.google.gson.")
        val publicMembers =
            imported
                .filter { JavaModifier.PUBLIC in it.modifiers }
                .flatMap { it.methods + it.constructors }
                .filter { JavaModifier.PUBLIC in it.modifiers }
        for (member in publicMembers) {
            val leaked = (member.rawParameterTypes + member.rawReturnType).filter { t -> forbidden.any { t.name.startsWith(it) } }
            // The Kotlin-internal constructor of PostHogManagedFeatureProvider takes the client;
            // it is unreachable from other modules.
            val internalCtor = member.name == "<init>" && member.owner.simpleName in INTERNAL_CTOR_OWNERS
            check(leaked.isEmpty() || internalCtor) { "${member.fullName} leaks ${leaked.map { it.name }}" }
        }
    }

    private companion object {
        val INTERNAL_CTOR_OWNERS = setOf("PostHogManagedFeatureProvider")
    }
}
