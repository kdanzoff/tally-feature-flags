# Candidate dependencies (E2 / #22) — PostHog and OpenFeature side

Verified 2026-11-26 against `repo1.maven.org` (POM + JAR HTTP 200, `Last-Modified` of the POM = date column; for re-published artifacts
this is the upload date, not necessarily first release). JVM target = classfile major of the jar (52 = Java 8, 55 = Java 11, 51 = Java 7).
GrowthBook coordinates are intentionally not listed here (verified by the GrowthBook POC, `docs/poc/growthbook.md`).

| Coordinate | Version (role) | Date | JVM target | License | Direct transitive deps | Central | Java 21 / Kotlin 2.4 |
|---|---|---|---|---|---|---|---|
| `dev.openfeature:sdk` | 1.23.0 (latest stable) | 2026-09-28 | 55 (Java 11) | Apache-2.0 | `org.slf4j:slf4j-api:2.0.19` (compile) | yes | Java 21 yes (tests run); Kotlin consumer OK |
| `dev.openfeature:sdk` | 1.20.2 (provider-era reference, older) | 2026-03-19 | 55 | Apache-2.0 | slf4j-api | yes | n/a |
| OpenFeature test helpers | none separate: `dev.openfeature.sdk.providers.memory.InMemoryProvider` and `dev.openfeature.sdk.NoOpProvider` are inside `dev.openfeature:sdk` | - | - | Apache-2.0 | - | yes | yes |
| `com.posthog:posthog-server-openfeature` | 0.1.3 (latest; 0.1.0-0.1.3 exist) | 2026-11-13 | 55 | MIT | `posthog-server:2.24.2`, `dev.openfeature:sdk:1.23.0`, `kotlin-stdlib-jdk8:2.1.21`, `gson:2.10.1` (runtime) | yes | yes (11 tests green on 21, Kotlin 2.4.21) |
| `com.posthog:posthog-server` | 2.28.0 (latest; 2.24.2 is what the provider pins) | 2026-11-26 (2.24.2: 2026-11-13) | 52 | MIT | `com.posthog:posthog:7.1.1`, `kotlin-stdlib-jdk8:2.1.21`, `gson:2.10.1`, `okhttp` (bom 4.12.1, runtime) | yes | yes (tests also green with 2.28.0 forced) |
| `com.posthog:posthog` (core of the SDK) | 7.1.1 (6.49.1 with server 2.24.2) | 2026-11-26 | 52 | MIT | `okhttp`, `okio-jvm:3.11.0`, `gson`, `kotlin-stdlib` | yes | yes |
| `com.squareup.okhttp3:okhttp` | 4.12.1 (used by PostHog; latest on Central 5.5.1) | 2026-10-22 (POM upload) | 52 | Apache-2.0 | `okio`, `kotlin-stdlib-jdk8` | yes | yes |
| `com.google.code.gson:gson` | 2.10.1 (used by PostHog; latest 2.15.0) | 2023-01-06 | 51 | Apache-2.0 | none | yes | yes |
| `org.slf4j:slf4j-api` | 2.0.19 (via OpenFeature SDK) | 2026-09-04 | 52 | MIT | none | yes | yes |
| `org.jetbrains.kotlin:kotlin-stdlib` | 2.4.21 (project) / 2.1.21 (what PostHog was built with) | 2026-10-08 / 2025-05-12 | 52 | Apache-2.0 | annotations | yes | yes; Gradle resolves PostHog's 2.1.21 up to 2.4.21 without issue |

Notes: `com.posthog:posthog-java` does not exist; the server SDK artifact is `com.posthog:posthog-server`. The PostHog POMs are "published-with-gradle-metadata".

## Impact on module boundaries (AGENTS.md rules)

| Dependency | Drags | Allowed in |
|---|---|---|
| `dev.openfeature:sdk` | slf4j-api (logging API) | `openfeature` and above. **Never Core** |
| `posthog-server-openfeature` / `posthog-server` | OkHttp 4.12.1 + Okio (HTTP client), Gson (JSON), Kotlin stdlib 2.1.21 | `provider-posthog` only. **Never Core / openfeature**; no PostHog types in Core API |
| `okhttp`, `gson` | HTTP client / JSON | only transitively through the PostHog provider; do not expose |
| `slf4j-api` | logging facade, no binding | apps must bring a binding (Spring Boot does); Core must stay logging-free |

Core stays Kotlin-stdlib-only: none of the above is needed by Core.

## Version-catalog candidates (to add in E5/E4, not done in the POC)
`openfeature-sdk = 1.23.0`, `posthog-server-openfeature = 0.1.3`, optionally a constraint `posthog-server = 2.28.0`. POC pins them inline in `poc/posthog/build.gradle.kts`.
