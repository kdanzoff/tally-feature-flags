plugins {
    id("tally.library-conventions")
    id("tally.publish-conventions")
}

// Outermost layer (Spring Framework). Spring is compileOnly: the application brings its own Spring (6.2.x or 7.x), so the
// POM must not pull in Spring or the Spring BOM. Only APIs present in both generations are used.
dependencies {
    api(project(":core"))
    api(project(":openfeature"))

    compileOnly(libs.spring.context)

    testImplementation(libs.spring.context)
    testImplementation(testFixtures(project(":openfeature")))
    testImplementation(libs.archunit.junit5)
}
