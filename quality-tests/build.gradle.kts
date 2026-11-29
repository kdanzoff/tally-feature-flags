plugins {
    id("tally.base-conventions")
}

// Unpublished cross-module checks (docs/design/e7-quality.md Q1, Q2): no publish plugin, never in Maven Central.
// Concurrency tests run the real providers (PostHog, GrowthBook SDK) against in-process loopback servers.
val moduleNames =
    listOf(
        "core",
        "openfeature",
        "provider-growthbook",
        "provider-posthog",
        "spring",
        "spring-boot-3-autoconfigure",
        "spring-boot-4-autoconfigure",
    )

dependencies {
    testImplementation(project(":core"))
    testImplementation(project(":openfeature"))
    testImplementation(project(":provider-posthog"))
    testImplementation(project(":provider-growthbook"))
    testImplementation(libs.archunit.junit5)
    // Gson: parse the fake PostHog request bodies (PostHog brings it at runtime).
    testImplementation(libs.gson)
    // GrowthBook SDK is compileOnly in the provider (ADR 0001); tests add it and its transitive runtime libraries.
    testImplementation(libs.growthbook.sdk)
    testImplementation(libs.guava)
    testImplementation(libs.okhttp)
    testImplementation(libs.okhttp.sse)
    testImplementation(libs.commons.math3)
    testImplementation(libs.jetbrains.annotations)
    testImplementation(libs.slf4j.api)
    // Only the negative fixture (LoggingImpl) and the log assertions need it; test-only, quality-tests is never published.
    testImplementation(libs.logback.classic)
}

// ArchUnit imports every module's main classes from its build directory. The Boot 3 and Boot 4 modules are never on one classpath,
// so all modules are read as plain class directories instead of through the test classpath.
val classDirs = moduleNames.associateWith { project(":$it").layout.buildDirectory.dir("classes/kotlin/main") }

tasks.test {
    moduleNames.forEach { dependsOn(":$it:classes") }
    doFirst {
        systemProperty("tally.root.dir", rootProject.projectDir.absolutePath)
        classDirs.forEach { (name, dir) -> systemProperty("tally.classes.$name", dir.get().asFile.absolutePath) }
    }
}
