plugins {
    id("tally.library-conventions")
    id("tally.publish-conventions")
}

// Pragmatic DDD + Hexagonal: this module is an outer adapter. It depends on core + openfeature + the PostHog OpenFeature provider only.
dependencies {
    // `api(openfeature)`: PostHogManagedFeatureProvider implements OpenFeatureManagedProvider (OpenFeature FeatureProvider in its contract).
    api(project(":openfeature"))
    // PostHog client, OkHttp and Gson are implementation details: no PostHog/OkHttp/Gson type appears in a public signature.
    implementation(libs.posthog.openfeature)

    testImplementation(testFixtures(project(":openfeature")))
    testImplementation(libs.archunit.junit5)
    testImplementation(libs.mockk)
    // Compile-only: tests parse the mock server's request bodies, but run against the Gson that PostHog brings at runtime.
    testCompileOnly(libs.gson)
}
