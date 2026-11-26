plugins {
    id("togglebox.library-conventions")
    id("togglebox.publish-conventions")
}

dependencies {
    api(project(":core"))
    // OpenFeature Java SDK dependency is added in the feasibility POC epic.
}
