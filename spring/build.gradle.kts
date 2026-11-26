plugins {
    id("togglebox.library-conventions")
    id("togglebox.publish-conventions")
}

dependencies {
    api(project(":core"))
    api(project(":openfeature"))
    // Spring Framework dependencies are added in the Spring epic.
}
