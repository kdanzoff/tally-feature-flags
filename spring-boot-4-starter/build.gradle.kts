plugins {
    id("tally.library-conventions")
    id("tally.publish-conventions")
}

// POM-only starter: no provider module and no vendor SDK. The application adds tallyff-provider-posthog or
// tallyff-provider-growthbook explicitly (docs/design/e6-spring.md S6).
dependencies {
    api(project(":spring-boot-4-autoconfigure"))
    api(project(":spring"))
    api(project(":openfeature"))
}
