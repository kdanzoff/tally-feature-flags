plugins {
    id("tally.library-conventions")
    id("tally.publish-conventions")
}

dependencies {
    api(project(":core"))
    api(project(":openfeature"))
    // Spring Framework dependencies are added in the Spring epic.
}
