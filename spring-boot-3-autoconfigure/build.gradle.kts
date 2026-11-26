plugins {
    id("tally.library-conventions")
    id("tally.publish-conventions")
}

dependencies {
    api(project(":spring"))
    // Spring Boot 3 dependencies are added in the Spring epic.
}
