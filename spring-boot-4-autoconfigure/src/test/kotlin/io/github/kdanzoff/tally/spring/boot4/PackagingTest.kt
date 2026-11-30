package io.github.kdanzoff.tally.spring.boot4

import com.tngtech.archunit.core.importer.ClassFileImporter
import com.tngtech.archunit.core.importer.ImportOption
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class PackagingTest {
    private fun resource(name: String) = javaClass.classLoader.getResource(name)

    @Test
    fun `auto-configuration is registered only through the imports file`() {
        val imports = assertNotNull(resource("META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports"))
        val entries = imports.readText().lines().filter { it.isNotBlank() && !it.startsWith("#") }
        assertEquals(listOf("io.github.kdanzoff.tally.spring.boot4.TallyAutoConfiguration"), entries)
        val ours =
            javaClass.classLoader.getResources("META-INF/spring.factories").toList().filter {
                "/spring-boot-4-autoconfigure/" in
                    it.path
            }
        assertTrue(ours.isEmpty(), "unexpected spring.factories: $ours")
    }

    @Test
    fun `configuration metadata documents every property`() {
        val json = assertNotNull(resource("META-INF/spring-configuration-metadata.json")).readText()
        listOf(
            "enabled",
            "provider",
            "name",
            "initialization.fail-fast",
            "initialization.timeout",
            "context.attributes",
            "growthbook.client-key",
            "growthbook.api-host",
            "growthbook.decryption-key",
            "growthbook.refresh-interval",
            "growthbook.request-timeout",
            "posthog.project-api-key",
            "posthog.self-hosted.url",
            "posthog.cloud.region",
            "posthog.default-distinct-id",
            "posthog.send-feature-flag-events",
        ).forEach { assertTrue(json.contains("\"tally.$it\""), "metadata misses tally.$it") }
    }

    @Test
    fun `main classes use no vendor sdk and no other boot generation`() {
        val imported =
            ClassFileImporter()
                .withImportOption(ImportOption.DoNotIncludeTests())
                .importPackages("io.github.kdanzoff.tally.spring.boot4")
        check(imported.size >= 4) { "ArchUnit imported ${imported.size} classes" }
        noClasses()
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage("com.posthog..", "growthbook..", "io.growthbook..", "io.github.kdanzoff.tally.spring.boot3..")
            .check(imported)
    }
}
