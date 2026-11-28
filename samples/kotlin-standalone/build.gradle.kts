plugins {
    id("tally.sample-conventions")
    application
}

// Sample only: depends on project modules, never published. PostHog (Maven Central only) is the demo provider;
// the provider module brings `openfeature` and `core` transitively (api dependencies).
dependencies {
    implementation(project(":provider-posthog"))
}

application {
    mainClass.set("io.github.kdanzoff.tally.samples.standalone.MainKt")
}
