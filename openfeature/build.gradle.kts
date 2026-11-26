plugins {
    id("tally.library-conventions")
    id("tally.publish-conventions")
}

dependencies {
    api(project(":core"))
    // OpenFeature Java SDK dependency is added in the feasibility POC epic.
}
