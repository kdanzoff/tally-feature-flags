plugins {
    id("togglebox.sample-conventions")
}

// Throwaway feasibility POC (epic E2). Never published. Versions are pinned inline on purpose:
// the POC must not touch gradle/libs.versions.toml (see docs/poc/dependencies.md).
dependencies {
    implementation("com.posthog:posthog-server-openfeature:0.1.3")
    // Only to parse the mock server's request bodies (same version the PostHog SDK uses at runtime).
    testImplementation("com.google.code.gson:gson:2.10.1")
}
