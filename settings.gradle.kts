pluginManagement {
    includeBuild("build-logic")
    repositories {
        // Gradle plugins only (ktlint-gradle is not published to Maven Central).
        gradlePluginPortal()
        mavenCentral()
    }
    plugins {
        kotlin("plugin.spring") version "2.4.21"
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        // The ONLY JitPack use (ADR 0001): the GrowthBook Java SDK is not on Maven Central. Content is restricted to that
        // group and that group is resolved from nowhere else; its artifacts are checksum-pinned in
        // gradle/verification-metadata.xml.
        exclusiveContent {
            forRepository { maven("https://jitpack.io") }
            filter { includeGroup("com.github.growthbook.growthbook-sdk-java") }
        }
        mavenCentral()
    }
}

rootProject.name = "tally"

include(
    ":core",
    ":openfeature",
    ":provider-growthbook",
    ":provider-posthog",
    ":spring",
    ":spring-boot-3-autoconfigure",
    ":spring-boot-3-starter",
    ":spring-boot-4-autoconfigure",
    ":spring-boot-4-starter",
    ":samples:kotlin-standalone",
    ":samples:kotlin-standalone-growthbook",
    ":samples:spring-framework",
    ":samples:spring-boot-3",
    ":samples:spring-boot-3-growthbook",
    ":samples:spring-boot-4",
    ":quality-tests",
)
