// Shared build conventions live in the included build `build-logic`.
// Library modules apply `tally.library-conventions`; samples apply `tally.sample-conventions`.

plugins {
    // Loaded once in the root classloader so every project that applies it shares the same plugin classes
    // (otherwise build services of other plugins, e.g. vanniktech's MavenCentralBuildService, end up in sibling classloaders).
    kotlin("plugin.spring") apply false
}
