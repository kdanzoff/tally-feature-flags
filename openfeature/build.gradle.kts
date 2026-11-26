plugins {
    id("tally.library-conventions")
    id("tally.publish-conventions")
}

// Anti-corruption layer: core + OpenFeature Java SDK only. Vendor SDKs and Spring never belong here.
dependencies {
    api(project(":core"))
    // `api` (documented exception to spec 13.3): OpenFeatureManagedProvider, OpenFeatureEvaluationAdapter and
    // OpenFeatureRuntime expose OpenFeature types in their public signatures (see docs/design/e4-openfeature.md, O1).
    api(libs.openfeature.sdk)

    testImplementation(libs.archunit.junit5)
}
