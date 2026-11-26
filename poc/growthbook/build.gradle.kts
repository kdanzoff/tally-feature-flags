import java.security.MessageDigest

plugins {
    id("togglebox.sample-conventions")
}

// Throwaway feasibility POC (epic E2, issues #19-#21). Never published.
//
// FINDING: the official GrowthBook *Java* SDK (com.github.growthbook.growthbook-sdk-java:lib) is NOT on
// Maven Central, only on JitPack. The project forbids JitPack and settings.gradle.kts forbids project
// repositories, so the POC downloads that single jar, checksum-pinned, into build/ and uses it as a file
// dependency. Its transitive dependencies (all on Maven Central) are declared explicitly below.
val growthbookJavaSdkVersion = "0.13.0"
val growthbookJavaSdkSha256 = "788cd1ef63602da06db0a1d40fbdfd5247a88c2863731212d7194faebe8d1792"
val growthbookJavaSdkJar = layout.buildDirectory.file("downloaded/growthbook-sdk-java-lib-$growthbookJavaSdkVersion.jar")

val fetchGrowthbookJavaSdk by tasks.registering {
    val target = growthbookJavaSdkJar
    val url =
        "https://jitpack.io/com/github/growthbook/growthbook-sdk-java/lib/$growthbookJavaSdkVersion/lib-$growthbookJavaSdkVersion.jar"
    outputs.file(target)
    doLast {
        val file = target.get().asFile
        file.parentFile.mkdirs()
        if (!file.exists()) {
            uri(url).toURL().openStream().use { input -> file.outputStream().use { input.copyTo(it) } }
        }
        val actual = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }
        check(actual == growthbookJavaSdkSha256) { "checksum mismatch for $url: $actual" }
    }
}

dependencies {
    implementation(files(growthbookJavaSdkJar).builtBy(fetchGrowthbookJavaSdk))
    // Transitive runtime dependencies of growthbook-sdk-java:lib:0.13.0 (from its POM), pinned.
    implementation("com.google.code.gson:gson:2.12.1")
    implementation("com.google.guava:guava:33.3.1-jre")
    implementation("com.squareup.okhttp3:okhttp:5.4.0")
    implementation("com.squareup.okhttp3:okhttp-sse:5.4.0")
    implementation("org.apache.commons:commons-math3:3.6.1")
    implementation("org.jetbrains:annotations:24.0.0")
    implementation("org.slf4j:slf4j-api:2.0.7")
    // OpenFeature Java SDK (Maven Central, Apache-2.0, Java 11 bytecode).
    implementation("dev.openfeature:sdk:1.23.0")
}

tasks.test {
    testLogging {
        events("passed", "failed", "skipped")
        showStandardStreams = true
    }
}
