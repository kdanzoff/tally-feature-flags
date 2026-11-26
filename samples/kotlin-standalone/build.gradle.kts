plugins {
    id("tally.sample-conventions")
    application
}

// Sample only: depends on project modules, never published. PostHog (Maven Central only) is the demo provider.
dependencies {
    implementation(project(":core"))
    implementation(project(":openfeature"))
    implementation(project(":provider-posthog"))
}

application {
    mainClass.set("io.github.kdanzoff.tally.samples.standalone.MainKt")
}
