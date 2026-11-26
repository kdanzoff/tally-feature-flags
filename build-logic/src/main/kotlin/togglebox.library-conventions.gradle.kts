import org.jetbrains.kotlin.gradle.dsl.ExplicitApiMode

plugins {
    id("togglebox.base-conventions")
}

kotlin {
    explicitApi = ExplicitApiMode.Strict
}
