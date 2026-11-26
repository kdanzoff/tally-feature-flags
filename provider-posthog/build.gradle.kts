plugins {
    id("togglebox.library-conventions")
    id("togglebox.publish-conventions")
}

dependencies {
    api(project(":core"))
    implementation(project(":openfeature"))
    // Vendor SDK dependency is added in the feasibility POC epic.
}
