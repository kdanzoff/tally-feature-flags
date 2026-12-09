package io.github.kdanzoff.tally.quality.architecture

import com.tngtech.archunit.core.domain.JavaClasses
import com.tngtech.archunit.core.importer.ClassFileImporter
import com.tngtech.archunit.core.importer.ImportOption
import java.nio.file.Path

/** Main classes of every library module, imported from the build directories handed over by `quality-tests/build.gradle.kts`. */
internal object Modules {
    const val ROOT = "io.github.kdanzoff.tally"

    private val allModules =
        listOf(
            "core",
            "openfeature",
            "provider-growthbook",
            "provider-posthog",
            "spring",
            "spring-boot-3-autoconfigure",
            "spring-boot-4-autoconfigure",
        )

    val core: JavaClasses = load("core")
    val openfeature: JavaClasses = load("openfeature")
    val growthbook: JavaClasses = load("provider-growthbook")
    val posthog: JavaClasses = load("provider-posthog")
    val spring: JavaClasses = load("spring")
    val boot3: JavaClasses = load("spring-boot-3-autoconfigure")
    val boot4: JavaClasses = load("spring-boot-4-autoconfigure")

    /** Every main class of every library module in one import, so that cross-module dependencies resolve. */
    val all: JavaClasses = load(*allModules.toTypedArray())

    private fun path(module: String): Path {
        val dir =
            System.getProperty("tally.classes.$module")
                ?: error("System property tally.classes.$module is not set; run through Gradle")
        return Path.of(dir)
    }

    private fun load(vararg modules: String): JavaClasses =
        ClassFileImporter()
            .withImportOption(ImportOption.DoNotIncludeTests())
            .importPaths(modules.map(::path))
            .also { check(it.size > 0) { "No classes imported for ${modules.toList()}" } }
}
