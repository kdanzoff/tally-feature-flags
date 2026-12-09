plugins {
    id("tally.library-conventions")
    id("tally.publish-conventions")
}

// Spring Boot 4 auto-configuration. Boot is compileOnly: the application brings its own Boot 4 (the Boot BOM is applied through
// `platform` and never reaches the POM). Provider modules are compileOnly too and never required (docs/design/e6-spring.md S3).
dependencies {
    api(project(":spring"))

    compileOnly(platform(libs.boot4.bom))
    compileOnly(libs.boot4.core)
    compileOnly(libs.boot4.autoconfigure)
    compileOnly(project(":provider-posthog"))
    compileOnly(project(":provider-growthbook"))

    testImplementation(platform(libs.boot4.bom))
    testImplementation(libs.boot4.core)
    testImplementation(libs.boot4.autoconfigure)
    testImplementation(libs.boot4.test)
    // AssertableApplicationContext extends AssertJ types; the version comes from the Boot BOM.
    testImplementation("org.assertj:assertj-core")
    // YAML binding tests (YamlPropertySourceLoader needs it); version managed by the Boot BOM.
    testImplementation("org.yaml:snakeyaml")
    testImplementation(libs.spring.context)
    testImplementation(project(":provider-posthog"))
    testImplementation(project(":provider-growthbook"))
    testImplementation(libs.archunit.junit5)
}
