plugins {
    id("tally.sample-conventions")
    application
}

// Sample only: depends on project modules, never published. Spring Framework without Boot; PostHog is the demo provider.
dependencies {
    implementation(project(":spring"))
    implementation(project(":core"))
    implementation(project(":openfeature"))
    implementation(project(":provider-posthog"))
    implementation(libs.spring.context)
}

application {
    mainClass.set("io.github.kdanzoff.tally.samples.framework.MainKt")
}
