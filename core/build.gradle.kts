plugins {
    id("togglebox.library-conventions")
    id("togglebox.publish-conventions")
}

// Core: Kotlin stdlib only (spec section 5). No OpenFeature, vendor SDK, Spring, HTTP or logging dependencies.

dependencies {
    testImplementation(libs.archunit.junit5)
}
