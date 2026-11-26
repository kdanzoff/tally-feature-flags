plugins {
    id("togglebox.library-conventions")
    id("togglebox.publish-conventions")
}

dependencies {
    api(project(":spring"))
    // Spring Boot 4 dependencies are added in the Spring epic.
}
