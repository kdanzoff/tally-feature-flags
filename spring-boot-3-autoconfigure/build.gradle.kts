plugins {
    id("togglebox.library-conventions")
    id("togglebox.publish-conventions")
}

dependencies {
    api(project(":spring"))
    // Spring Boot 3 dependencies are added in the Spring epic.
}
