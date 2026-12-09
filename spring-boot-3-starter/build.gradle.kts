plugins {
    id("tally.library-conventions")
    id("tally.publish-conventions")
}

// POM only. Deliberately NO provider module and NO vendor SDK: add tallyff-provider-posthog or tallyff-provider-growthbook yourself.
dependencies {
    api(project(":spring-boot-3-autoconfigure"))
    api(project(":spring"))
    api(project(":openfeature"))
}
