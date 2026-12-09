plugins {
    id("tally.library-conventions")
    id("tally.publish-conventions")
    // Shared provider contract suite (docs/design/e5-providers.md P2); consumed via testFixtures(project(":openfeature")).
    `java-test-fixtures`
}

// Anti-corruption layer: core + OpenFeature Java SDK only. Vendor SDKs and Spring never belong here.
dependencies {
    api(project(":core"))
    // `api` (documented exception to spec 13.3): OpenFeatureManagedProvider and
    // OpenFeatureRuntime expose OpenFeature types in their public signatures (see docs/design/e4-openfeature.md, O1).
    api(libs.openfeature.sdk)
    // SLF4J API only (ADR 0007): the application brings the logging implementation.
    implementation(libs.slf4j.api)

    // The contract suite is JUnit-based test code, not production code: fixtures expose JUnit/kotlin-test to consumers.
    testFixturesApi(libs.junit.jupiter)
    testFixturesApi(libs.kotlin.test)
    // Log capture for tests (ListAppender); test-only, skipped from the POM and module metadata like every test-fixtures variant.
    testFixturesApi(libs.logback.classic)

    testImplementation(libs.archunit.junit5)
    testImplementation(libs.mockk)
    testImplementation(libs.logback.classic)
}

// The test-fixtures variants (api, runtime, sources) must never reach Maven Central, the POM or the Gradle module metadata.
// The sources variant is only added to the component late, hence afterEvaluate.
afterEvaluate {
    val javaComponent = components["java"] as AdhocComponentWithVariants
    configurations
        .matching { it.name.startsWith("testFixtures") && it.isCanBeConsumed }
        .forEach { javaComponent.withVariantsFromConfiguration(it) { skip() } }
}
