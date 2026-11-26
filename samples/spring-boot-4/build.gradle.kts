plugins {
    id("tally.sample-conventions")
    application
}

// Sample only: depends on project modules, never published. Boot 4 via its BOM; PostHog is the demo provider.
dependencies {
    implementation(platform(libs.boot4.bom))
    implementation(project(":spring-boot-4-starter"))
    implementation(project(":provider-posthog"))
    implementation("org.springframework.boot:spring-boot-starter")

    testImplementation(libs.boot4.test)
}

application {
    mainClass.set("io.github.kdanzoff.tally.samples.boot4.SampleApplicationKt")
}
