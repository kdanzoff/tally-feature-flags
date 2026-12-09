# Providers

A provider module supplies a `FeatureProviderFactory` and a `FeatureProviderConfiguration`. Providers never depend on each other and never expose vendor types in their public API. Both are tested against mock servers only, not against live PostHog or GrowthBook accounts.

## PostHog

Artifact `io.github.kdanzoff:tallyff-provider-posthog` (the PostHog OpenFeature provider `com.posthog:posthog-server-openfeature:0.1.3` is an `implementation` dependency).

```kotlin
OpenFeatureToggleRuntimeFactory.builder().register(PostHogFeatureProviderFactory()).build()
    .create(FeatureToggleConfiguration("main"), PostHogFeatureProviderConfiguration(projectApiKey = key))
```

Behaviour:

- **Remote evaluation** through PostHog's `/flags` endpoint. No flag preloading, no local evaluation.
- Targeting key = PostHog distinct id. Reserved attributes `groups` (group type to key) and `groupProperties` (group type to properties) are sent as PostHog `groups` / `group_properties`; every other attribute becomes a person property. Without a targeting key, `defaultDistinctId` is used if configured, otherwise the caller default is returned.
- Tally closes the PostHog client itself on `close()`: the upstream provider's shutdown does not, and would leak threads.

Which server? Pick **one** of the two:
- **PostHog Cloud**: choose the region of your project (a key only works on its own region). Code: `PostHogFeatureProviderConfiguration(key, PostHogRegion.EU)`; Boot: `tally.posthog.cloud.region: eu`. `us` is the default.
- **Self-hosted PostHog** (your own server): give its URL as `host`. Code: `PostHogFeatureProviderConfiguration(key, "https://posthog.mycompany.com")` (or `builder(key).host(...)`); Boot: `tally.posthog.self-hosted.url: https://posthog.mycompany.com`.

In Boot the two are separate property groups, `cloud.*` and `self-hosted.*`; setting both is rejected at start-up. In code, `host` is the self-hosted URL; choose a cloud region with `PostHogRegion`.

Limitations (the PostHog Java SDK 0.1.x, not papered over):

- **Numbers** are readable only from a multivariate flag's **variant key** (variant `"42"`, `"2.5"`). A numeric payload is not readable; a non-numeric key yields the default.
- **Objects** are the flag payload and must be a JSON object or array; a scalar payload is not readable (default returned).
- Boolean = flag enabled; string = variant key.
- **PostHog's own logging cannot be hooked.** Verified with `javap` on `posthog-server` 2.28.0 / `posthog` 7.1.1: `com.posthog.server.PostHogConfig` has no logger or error-callback setter (only `debug`, and the internal logger it creates is a no-op, so even `debug = true` prints nothing); the HTTP error (for example `api_error_401`) is swallowed inside the SDK. The only thing PostHog logs itself is `posthog-server-openfeature` 0.1.3, through `java.util.logging` (logger `com.posthog.server.openfeature.PostHogProvider`, level WARNING, only when preloading flag definitions fails). Tally therefore surfaces failures from the OpenFeature result: the runtime logs the WARN described in [usage](usage.md#troubleshooting-what-you-will-see-in-the-logs). Whether a Spring Boot app routes that `java.util.logging` output to its log: Boot's Logback logging system installs the `jul-to-slf4j` bridge (`LogbackLoggingSystem` / `SLF4JBridgeHandler`) - verify in your setup; plain apps need `jul-to-slf4j` themselves.
- **Transport failure is reported as `FLAG_NOT_FOUND`**: an unreachable host does not fail initialization (the runtime is `READY`) and every evaluation returns the caller default. Nothing distinguishes "flag missing" from "PostHog down" at the Tally API.
- **No request timeout** can be configured (the SDK's OkHttp defaults apply), hence no `requestTimeout` setting.
- Each evaluation may cause an HTTP request to PostHog when not cached.

## GrowthBook

Artifact `io.github.kdanzoff:tallyff-provider-growthbook`. The GrowthBook Java SDK is published **only on JitPack**, so Tally does not depend on it (`compileOnly`, never in the published POM). You must add it yourself.

Exact coordinates (from `gradle/libs.versions.toml`): group `com.github.growthbook.growthbook-sdk-java`, artifact `lib`, version `0.13.0` (the provider's error message also allows "a compatible 0.13.x release"; only 0.13.0 is tested).

Gradle (Kotlin DSL), restricting JitPack to that group:

```kotlin
repositories {
    exclusiveContent {
        forRepository { maven("https://jitpack.io") }
        filter { includeGroup("com.github.growthbook.growthbook-sdk-java") }
    }
    mavenCentral()
}

dependencies {
    implementation("io.github.kdanzoff:tallyff-provider-growthbook:<version>")
    implementation("com.github.growthbook.growthbook-sdk-java:lib:0.13.0")
}
```

Maven:

```xml
<repositories>
  <repository><id>jitpack.io</id><url>https://jitpack.io</url></repository>
</repositories>
<dependency>
  <groupId>com.github.growthbook.growthbook-sdk-java</groupId>
  <artifactId>lib</artifactId>
  <version>0.13.0</version>
</dependency>
```

If the SDK is missing, `GrowthBookFeatureProviderFactory.create` throws `FeatureToggleInitializationException` explaining how to add it. In Spring Boot, a missing SDK fails start-up the same way. JitPack is a third-party build service: pin the version and consider verifying the checksum (this repository does, in `gradle/verification-metadata.xml`). Upstream has been asked to publish on Maven Central.

Behaviour:

- Evaluates only through `GrowthBookClient.evalFeature(key, type, UserContext)` with a fresh per-call user context; shared attributes are never set, so concurrent evaluations cannot influence one another (the legacy `setAttributes` + `feature` model is unsafe on a shared instance).
- Targeting key becomes the attribute `id` (overriding an `id` attribute); all other context entries become attributes of the same name; `Instant` values become ISO-8601 strings.
- Features are fetched from the CDN and evaluated **locally** in your JVM; refresh is stale-while-revalidate on a background thread, stopped by `close()`. The SDK's on-disk cache is disabled.
- Error mapping: unknown feature -> `FLAG_NOT_FOUND`; wrong type -> `TYPE_MISMATCH`; not initialized, failed or closed -> `PROVIDER_NOT_READY`; anything else -> `GENERAL`. The caller default is returned in all cases.

Limitations:

- The SDK erases value types and delivers numbers as `Double`: integer reads accept only whole numbers within the `Int` range; `getLong` goes through the double path (exact up to 2^53).
- **Initialization is not lazy**: an unreachable or invalid feature endpoint fails initialization (so with `failFast = true` start-up fails).
- `requestTimeout` bounds only the initial fetch; there is no per-request socket timeout and background refreshes are not bounded by it.
- Logging: INFO when features are loaded, ERROR with the cause when initialization fails (endpoint unreachable, timeout), WARN for the first evaluation exception, DEBUG for every evaluation outcome; never the client key, decryption key or attributes.
- Not verified: SSE refresh, remote evaluation, sticky bucketing, encrypted payloads against a real account, tracking callbacks.

## Writing another provider

Implement `FeatureProviderFactory<YourConfiguration>` returning an `OpenFeatureManagedProvider` (exposes the OpenFeature `FeatureProvider` and an idempotent `close()` that releases vendor resources), then register the factory on `OpenFeatureToggleRuntimeFactory.builder()`. See `docs/design/e5-providers.md`.
