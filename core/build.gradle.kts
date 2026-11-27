plugins {
    id("tally.library-conventions")
    id("tally.publish-conventions")
}

// Core: Kotlin stdlib + kotlin-result (ADR 0004). No OpenFeature, vendor SDK, Spring, HTTP or logging dependencies.

dependencies {
    implementation(libs.kotlin.result)
    testImplementation(libs.archunit.junit5)
}
