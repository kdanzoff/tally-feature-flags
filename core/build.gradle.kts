plugins {
    id("tally.library-conventions")
    id("tally.publish-conventions")
}

// Core: Kotlin stdlib + the SLF4J API only (ADR 0007). No OpenFeature, vendor SDK, Spring, HTTP client or logging implementation.

dependencies {
    implementation(libs.slf4j.api)

    testImplementation(libs.logback.classic)
    testImplementation(libs.archunit.junit5)
}
