import org.jetbrains.kotlin.gradle.dsl.ExplicitApiMode

plugins {
    id("tally.base-conventions")
}

kotlin {
    explicitApi = ExplicitApiMode.Strict
}
