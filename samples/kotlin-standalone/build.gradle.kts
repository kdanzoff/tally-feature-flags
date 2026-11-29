plugins {
    id("tally.sample-conventions")
    application
}

// Sample only: depends on project modules, never published. PostHog (Maven Central only) is the demo provider;
// the provider module brings `openfeature` and `core` transitively (api dependencies).
dependencies {
    implementation(project(":provider-posthog"))
    // These samples have no logging framework of their own: slf4j-simple prints the library logs (SLF4J API) to stderr.
    runtimeOnly(libs.slf4j.simple)
}

application {
    mainClass.set("io.github.kdanzoff.tally.samples.standalone.MainKt")
}
