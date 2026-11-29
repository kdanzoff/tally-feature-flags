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
    // These samples have no logging framework of their own: slf4j-simple prints the library logs (SLF4J API) to stderr.
    runtimeOnly(libs.slf4j.simple)
}

application {
    mainClass.set("io.github.kdanzoff.tally.samples.framework.MainKt")
}
