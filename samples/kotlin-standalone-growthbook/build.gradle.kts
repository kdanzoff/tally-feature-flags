plugins {
    id("tally.sample-conventions")
    application
}

// Sample only: never published. The GrowthBook Java SDK is JitPack-only (ADR 0001), so the application adds it itself, together
// with the runtime libraries its POM declares (see provider-growthbook/build.gradle.kts). `provider-growthbook` brings
// `openfeature` and `core` transitively (api dependencies).
dependencies {
    implementation(project(":provider-growthbook"))
    implementation(libs.growthbook.sdk)
    runtimeOnly(libs.gson)
    runtimeOnly(libs.guava)
    runtimeOnly(libs.okhttp)
    runtimeOnly(libs.okhttp.sse)
    runtimeOnly(libs.commons.math3)
    runtimeOnly(libs.jetbrains.annotations)
    // No logging framework of its own: slf4j-simple prints the library logs (SLF4J API) to stderr.
    runtimeOnly(libs.slf4j.simple)
}

application {
    mainClass.set("io.github.kdanzoff.tally.samples.growthbook.MainKt")
}
