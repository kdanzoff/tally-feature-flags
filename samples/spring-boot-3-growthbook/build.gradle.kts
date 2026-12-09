plugins {
    id("tally.sample-conventions")
    application
    kotlin("plugin.spring")
}

// Sample only: never published. Boot 3 via its BOM; GrowthBook is the demo provider. Its Java SDK is JitPack-only (ADR 0001), so the
// application adds it itself, with the runtime libraries its POM declares (see provider-growthbook/build.gradle.kts).
dependencies {
    implementation(platform(libs.boot3.bom))
    implementation(project(":spring-boot-3-starter"))
    implementation(project(":provider-growthbook"))
    implementation(libs.growthbook.sdk)
    runtimeOnly(libs.gson)
    runtimeOnly(libs.guava)
    runtimeOnly(libs.okhttp)
    runtimeOnly(libs.okhttp.sse)
    runtimeOnly(libs.commons.math3)
    runtimeOnly(libs.jetbrains.annotations)
    implementation("org.springframework.boot:spring-boot-starter")

    testImplementation(libs.boot3.test)
    testImplementation(kotlin("test"))
}

application {
    mainClass.set("io.github.kdanzoff.tally.samples.boot3growthbook.SampleApplicationKt")
}
