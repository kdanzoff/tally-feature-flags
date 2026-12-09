import org.jetbrains.kotlin.gradle.dsl.ExplicitApiMode

plugins {
    id("tally.base-conventions")
    // Public API freeze (issue #72): `apiCheck` runs in `check`/`build`; refresh the committed dumps with `./gradlew apiDump`.
    id("org.jetbrains.kotlinx.binary-compatibility-validator")
}

kotlin {
    explicitApi = ExplicitApiMode.Strict
}
