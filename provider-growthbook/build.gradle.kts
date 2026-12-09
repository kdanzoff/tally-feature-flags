plugins {
    id("tally.library-conventions")
    id("tally.publish-conventions")
}

// The GrowthBook Java SDK is published on JitPack only (ADR 0001, scoped exception). It is therefore `compileOnly` here and
// never appears in this module's POM / Gradle module metadata: the application adds it (and the JitPack repository) itself.
// GrowthBookFeatureProviderFactory detects its absence and fails with an actionable message (docs/design/e5-providers.md P5/P6).
dependencies {
    api(project(":openfeature"))
    // SLF4J API only (ADR 0007). The GrowthBook SDK itself uses SLF4J, so it is on the application's classpath anyway.
    implementation(libs.slf4j.api)

    compileOnly(libs.growthbook.sdk)
    // The SDK declares its libraries with runtime scope, so the types this module touches (Gson JsonObject) are added for compilation.
    compileOnly(libs.gson)

    testImplementation(testFixtures(project(":openfeature")))
    testImplementation(libs.growthbook.sdk)
    // Transitive runtime libraries of growthbook-sdk-java:lib:0.13.0, needed on the test runtime classpath only.
    testImplementation(libs.gson)
    testImplementation(libs.guava)
    testImplementation(libs.okhttp)
    testImplementation(libs.okhttp.sse)
    testImplementation(libs.commons.math3)
    testImplementation(libs.jetbrains.annotations)
    testImplementation(libs.logback.classic)
    testImplementation(libs.archunit.junit5)
}
