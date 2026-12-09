plugins {
    id("tally.library-conventions")
    id("tally.publish-conventions")
    kotlin("plugin.spring")
}

// Spring Boot 3.5.x auto-configuration. Boot and Spring are compileOnly (the application brings them); the Boot BOM only aligns
// versions for compilation and tests and is not published in the POM. Provider modules are compileOnly: never required.
dependencies {
    api(project(":spring"))

    compileOnly(platform(libs.boot3.bom))
    compileOnly(libs.spring.context)
    compileOnly(libs.boot3.core)
    compileOnly(libs.boot3.autoconfigure)
    compileOnly(project(":provider-posthog"))
    compileOnly(project(":provider-growthbook"))

    testImplementation(platform(libs.boot3.bom))
    testImplementation(libs.spring.context)
    testImplementation(libs.boot3.core)
    testImplementation(libs.boot3.autoconfigure)
    testImplementation(libs.boot3.test)
    // AssertableApplicationContext (ApplicationContextRunner) has AssertJ in its supertypes; version managed by the Boot BOM.
    testImplementation("org.assertj:assertj-core")
    // YAML binding tests (YamlPropertySourceLoader needs it); version managed by the Boot BOM.
    testImplementation("org.yaml:snakeyaml")
    testImplementation(project(":provider-posthog"))
    testImplementation(project(":provider-growthbook"))
    testImplementation(testFixtures(project(":openfeature")))
    testImplementation(libs.archunit.junit5)
    testImplementation(kotlin("test"))
}
