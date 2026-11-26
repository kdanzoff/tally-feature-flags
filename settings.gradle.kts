pluginManagement {
    includeBuild("build-logic")
    repositories {
        // Gradle plugins only (ktlint-gradle is not published to Maven Central).
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        mavenCentral()
    }
}

rootProject.name = "togglebox"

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
    ":samples:spring-framework",
    ":samples:spring-boot",
    ":poc:posthog",
    ":poc:growthbook",
)
