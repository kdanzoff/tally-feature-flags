plugins {
    id("tally.sample-conventions")
    application
    kotlin("plugin.spring")
}

// Sample only: depends on project modules, never published. Boot 3 via its BOM; PostHog is the demo provider.
dependencies {
    implementation(platform(libs.boot3.bom))
    implementation(project(":spring-boot-3-starter"))
    implementation(project(":provider-posthog"))
    implementation("org.springframework.boot:spring-boot-starter")

    testImplementation(libs.boot3.test)
    testImplementation(kotlin("test"))
}

application {
    mainClass.set("io.github.kdanzoff.tally.samples.boot3.SampleApplicationKt")
}
