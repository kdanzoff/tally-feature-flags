import com.vanniktech.maven.publish.MavenPublishBaseExtension

// Publishing conventions for the library modules (never applied to samples).
// Credentials and signing keys come only from Gradle properties / ORG_GRADLE_PROJECT_* env vars.
plugins {
    id("com.vanniktech.maven.publish")
}

extensions.configure<MavenPublishBaseExtension> {
    // Central Portal (not legacy OSSRH). Upload task: publishToMavenCentral / publishAndReleaseToMavenCentral.
    publishToMavenCentral()

    // Sign only when a key is supplied, so local builds and PR CI work without secrets.
    if (providers.gradleProperty("signingInMemoryKey").isPresent) {
        signAllPublications()
    }

    coordinates(
        groupId = project.group.toString(),
        artifactId = "togglebox-${project.name}",
        version = project.version.toString(),
    )

    pom {
        name.set("togglebox-${project.name}")
        description.set(
            "Togglebox: unified Kotlin/JVM API for feature-flag evaluation on top of OpenFeature " +
                "(${project.name} module).",
        )
        inceptionYear.set("2026")
        url.set("https://github.com/kdanzoff/togglebox")
        licenses {
            license {
                name.set("The Apache License, Version 2.0")
                url.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
                distribution.set("repo")
            }
        }
        developers {
            developer {
                id.set("kdanzoff")
                name.set("kdanzoff")
                url.set("https://github.com/kdanzoff")
            }
        }
        scm {
            url.set("https://github.com/kdanzoff/togglebox")
            connection.set("scm:git:https://github.com/kdanzoff/togglebox.git")
            developerConnection.set("scm:git:ssh://git@github.com/kdanzoff/togglebox.git")
        }
    }
}
