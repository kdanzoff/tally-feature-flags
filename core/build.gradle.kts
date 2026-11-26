plugins {
    id("tally.library-conventions")
    id("tally.publish-conventions")
}

// Core: Kotlin stdlib only (spec section 5). No OpenFeature, vendor SDK, Spring, HTTP or logging dependencies.

dependencies {
    testImplementation(libs.archunit.junit5)
}
