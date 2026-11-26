plugins {
    id("tally.library-conventions")
    id("tally.publish-conventions")
}

dependencies {
    api(project(":spring"))
    // Spring Boot 4 dependencies are added in the Spring epic.
}
