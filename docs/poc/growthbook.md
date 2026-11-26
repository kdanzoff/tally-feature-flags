# POC — GrowthBook (E2, issues #19, #20, GrowthBook half of #21)

**GATE: GO-WITH-CONDITIONS**

Date of investigation: 2026-11-26. Code: `poc/growthbook/` (throwaway, never published).

Summary: GrowthBook's official Java SDK has a stateless, multi-user API (`GrowthBookClient.evalFeature(key, type, UserContext)`)
that is safe per invocation on ONE shared instance (320 000 evaluations, 32 threads, zero cross-talk), and an OpenFeature Java
`FeatureProvider` on top of it works, including two providers in distinct domains. The gate passes on safety. It passes only
with conditions, because (1) the Java SDK is **not on Maven Central** (JitPack only), (2) the only existing OpenFeature Java provider
is unusable for us, so we must write our own, and (3) the SDK's own docs say concurrency support is "still being refined".

## A. Artifacts (#19)

### Verified coordinates, versions and dates

| Artifact | Coordinates | Version (date) | Where | Java target | License | Notes |
|---|---|---|---|---|---|---|
| GrowthBook Java SDK (official, legacy + multi-user) | `com.github.growthbook.growthbook-sdk-java:lib` | **0.13.0** (2026-11-21); 0.12.0 (2026-11-02); 0.11.3 (2026-10-20) | **JitPack only** | Java 8 bytecode (class major 52) | MIT | github.com/growthbook/growthbook-sdk-java, pushed 2026-11-25, not archived, 18 stars |
| same SDK, old coordinates | `com.github.growthbook:growthbook-sdk-java` (0.10.x and older) | — | JitPack | — | MIT | GrowthBook docs: coordinates changed at 0.11.0 |
| Community/official-org OpenFeature **Java** provider | `com.github.growthbook:growthbook-openfeature-provider-java` | 0.0.2 (2025-02-11), last commit 2025-02-11 | JitPack | Java 11 (`sourceCompatibility 11`, README says Java 8+) | Apache-2.0 per POM, no LICENSE file detected by GitHub | pins `dev.openfeature:sdk:[1.12.2,2.0.0)` and `growthbook-sdk-java:0.9.92`; 2 stars; 3 open issues; unmaintained for 9+ months |
| GrowthBook **Kotlin** SDK | `io.growthbook.sdk:GrowthBook-jvm` | **10.2.0** (2026-11-18; 10.3.0 tagged 2026-11-26) | **Maven Central** | JVM (Kotlin 2.3 stdlib) | MIT | github.com/growthbook/growthbook-kotlin |
| GrowthBook OpenFeature provider (**Kotlin**) | `io.growthbook.sdk:GrowthBookOpenFeature-jvm` | 1.0.1 (2026-11-18) | Maven Central | JVM | MIT | targets **OpenFeature Kotlin SDK `[0.9.0,0.10.0)`**, NOT OpenFeature Java |
| OpenFeature Java SDK | `dev.openfeature:sdk` | **1.23.0** (2026-09-28) | Maven Central | Java 11 bytecode (class major 55) | Apache-2.0 | requires slf4j-api 2.x |

How verified: `maven-metadata.xml` on repo1.maven.org (Central has no `com/github/growthbook` or `io/growthbook/sdk/growthbook-sdk-java`;
`io/growthbook/sdk/` only has the Kotlin multiplatform artifacts); JitPack build list `https://jitpack.io/api/builds/com.github.growthbook/growthbook-sdk-java`;
GitHub REST API (releases, pushed_at, license); javap on the downloaded jars (`major version: 52` for the Java SDK, `55` for OpenFeature Java);
POMs of each artifact; GrowthBook docs https://docs.growthbook.io/lib/java (installation via JitPack, `GrowthBookClient`/`UserContext`, thread-safety section)
and https://docs.growthbook.io/lib/openfeature.

### The Kotlin OpenFeature provider is NOT a substitute (spec 8.1: do not substitute silently)

`io.growthbook.sdk:GrowthBookOpenFeature` is built on `dev.openfeature.kotlin.sdk.*` (FeatureProvider with `suspend initialize/onContextSet`,
`observe(): Flow`). It cannot be registered in OpenFeature Java's `OpenFeatureAPI`. It also follows the Kotlin SDK's static-context model:
the provider holds one `GrowthBookSDK` and applies the context with `onContextSet` under a lock, i.e. the stateful
`setAttributes` + `feature()` model (`IGrowthBookSDK.setAttributes(...)`, `feature(id)`), which spec 8.1 forbids on a shared instance. Not usable for server-side
multi-user evaluation. Bridging it would mean running OpenFeature Kotlin inside our runtime plus per-user locking: rejected.

### The existing OpenFeature Java provider: audit result = do not adopt

Source read (`GrowthBookProvider.java`): it does call the safe API (`growthBookClient.evalFeature(key, type, convertContext(ctx))`), which confirms the approach,
but: stale (last commit 2025-02-11, 0.0.2), pinned to SDK 0.9.92 (we would need 0.13.0), gets its client from `GrowthBookClientFactory.instance(...)`
(**static singleton**, violates "no static mutable state" / one instance per runtime), JitPack only, no per-domain lifecycle. Verdict: reference for the mapping only; write our own provider in E5.

### Compatibility matrix

| Dimension | Result |
|---|---|
| Java 21 | OK. Java SDK is Java 8 bytecode, OpenFeature Java 11 bytecode; all tests run on JDK 21 toolchain. |
| OpenFeature Java SDK range | Java SDK itself does not depend on OpenFeature. Our provider compiled and ran against `dev.openfeature:sdk:1.23.0` (latest). The stale community provider claims `[1.12.2,2.0.0)`; not tested by us. Using `FeatureProvider.initialize(ctx, domain)` and `isDomainScoped()` needs a recent 1.x (present in 1.23.0; `initialize(ctx)` and `getState()` are `@Deprecated` in 1.23.0). Minimum 1.x version for these methods was NOT bisected. |
| Kotlin 2.4 interop | OK. POC is Kotlin 2.4.21 with `allWarningsAsErrors`, calling the Java SDK (Lombok-generated builders are in the jar) and OpenFeature Java. The SDK pulls okhttp 5.4.0 (Kotlin-based), compatible. |
| Transitive deps of `lib:0.13.0` | gson 2.12.1, guava 33.3.1-jre, okhttp + okhttp-sse 5.4.0, commons-math3 3.6.1, jetbrains annotations 24.0.0, slf4j-api 2.0.7. Heavy (guava, okhttp). All on Central. Compatible with OpenFeature's slf4j 2.0.x. |
| Maven Central | **FAIL** for the Java SDK (JitPack only). PASS for OpenFeature Java SDK and for the Kotlin SDK/provider. |

### Maven Central / JitPack consequence (needs a maintainer decision)

AGENTS.md forbids JitPack, and `settings.gradle.kts` forbids project repositories. The POC therefore downloads the single SDK jar
(sha256 `788cd1ef...1792`) from JitPack in a Gradle task into `build/` and uses it as a file dependency, with its Central-hosted transitive
dependencies pinned inline. This is a POC workaround only. Note that the first `./gradlew :poc:growthbook:build` needs network access to jitpack.io.
For the real module see Recommendation.

## B. Per-invocation isolation (#20, GATE)

### Source findings (growthbook-sdk-java 0.13.0 sources jar)

Two APIs exist:

1. **Legacy stateful** `growthbook.sdk.java.GrowthBook`: attributes live in the instance's `GBContext`; `setAttributes(String)` then `getFeatureValue(...)`/`evalFeature(...)`.
   The GrowthBook docs recommend "each request gets its own `GrowthBook` instance". Forbidden by spec 8.1 on a shared instance.
2. **Multi-user (stateless) client** `growthbook.sdk.java.multiusermode.GrowthBookClient`, configured by `Options`, evaluates with a **per-call**
   `UserContext` (`evalFeature(String key, Class<T> type, UserContext)`, `isOn`, `getFeatureValue`, `evalFeatures` batch, `*Async` variants). The user attributes
   are never stored on the client; `getEvalContext(userContext)` builds a new `EvaluationContext` per call. It captures one immutable feature snapshot
   (`GlobalContextManager.getCurrentGlobalContext()`) per evaluation so a refresh cannot mix rules from two payloads. Global attributes (`setGlobalAttributes`) are merged with the
   per-call attributes; the per-call values win. Docs: the "enhanced client" is "designed for concurrent use", but "full concurrency support is still being refined"
   and for async methods the `UserContext` must not be mutated until the future completes.

### Tests (all in `poc/growthbook/src/test/kotlin/...`)

| Test | What it proves | Result |
|---|---|---|
| `GrowthBookClientIsolationTest."shared client evaluates 32 threads x 2000 distinct users with zero cross-talk"` | One shared `GrowthBookClient`, 32 threads x 2000 iterations x 5 features (String, Int, Double, Boolean by `plan`; Boolean rollout hashed on `id`, compared with a single-threaded baseline) with varying `plan`/`id` per call | PASS: `320000 evaluations in 712-974 ms, cross-talk=0` |
| `GrowthBookClientIsolationTest."global attributes do not leak..."` | Per-call attributes override global ones and do not mutate them | PASS |
| `LegacyStatefulLeakTest."legacy shared GrowthBook with setAttributes then getFeatureValue leaks across threads"` | DEMONSTRATION (passes when the leak is observed) on the legacy class | PASS: `wrong results=20661 of 64000` (about a third wrong; 21317 in an earlier run) |

Features come from an in-process `com.sun.net.httpserver.HttpServer` on loopback serving `/api/features/{clientKey}` (the multi-user client has no
`featuresJson` option; payload is only loaded through its repository). No external network.

### Verdict on B

Safe per-invocation evaluation on one shared instance **is** supported through `GrowthBookClient` + `UserContext`; the legacy pattern demonstrably leaks and must never be used. The legacy-leak test is
probabilistic by nature; the leak rate (~30%) makes a false pass practically impossible, but if it were ever flaky it is evidence, not a regression guard.

Alternatives considered (not needed, kept for the record):

| Alternative | Trade-off |
|---|---|
| New legacy `GrowthBook` instance per evaluation | Correct but each carries its own `GBContext`/features copy and parsing; allocation and GC heavy; the docs' own recommendation for the legacy API. Fallback if the client API regresses. Not measured. |
| Wrapper with a lock around `setAttributes` + `feature()` | Correct but fully serialises evaluations (single-core throughput). Not measured; the safe API makes it unnecessary. |
| Own OpenFeature Java provider over `GrowthBookClient` | **Chosen** (what the POC does). |
| Bridge the Kotlin OpenFeature provider | Rejected, see A. |
| Vendor/shade the SDK from source (MIT) | Possible way to solve the Central problem; high maintenance. |

## C. Values, lifecycle, OpenFeature integration (#21, GrowthBook half)

Provider: `poc/growthbook/src/main/kotlin/.../PocGrowthBookProvider.kt` (~150 lines): implements `dev.openfeature.sdk.FeatureProvider` over a
`GrowthBookClient` it is given and then owns. `initialize(ctx, domain)` blocks on `client.initialize()`; `isDomainScoped() = true`; `shutdown()` is idempotent (`AtomicBoolean`);
no statics. Context mapping: `targetingKey` -> attribute `id` (overrides an `id` attribute), other context entries -> attributes (JSON via Gson), built into a new `UserContext` per call. Unknown feature ->
`FLAG_NOT_FOUND`, wrong type -> `TYPE_MISMATCH`, closed/not ready -> `PROVIDER_NOT_READY`, all returning the caller default.

`OpenFeatureProviderPocTest` results (all PASS):

| Concern | Evidence |
|---|---|
| Boolean, String, Integer, Double, Object | All five resolve through `OpenFeatureAPI.getClient(domain)` with an invocation context; Object maps to OpenFeature `Structure`/`List` (numbers inside objects are doubles). |
| Caller default authoritative | unknown flag -> default + `FLAG_NOT_FOUND`; String flag read as Integer -> default + `TYPE_MISMATCH`; fractional 0.25 read as Integer -> default; after `shutdown()` -> default. |
| Initialization | `setProviderAndWait` blocks until the first fetch. Unreachable host: `initialize()` returns false after **~15 s** (SDK retry/back-off; `POC-RESULT init-failure: reported after 15044 ms`) and `setProviderAndWait` throws `OpenFeatureError`. `GrowthBookClient.initializeAsync()` returns a future so a caller-side timeout works (test: 200 ms timeout, then completes true when the 1.5 s slow fetch returns). There is **no** configurable init timeout in `Options` (not found in `Options`/`FeatureRepositoryProvider`); we need `initializeAsync().get(timeout)` and must cancel/shut down on timeout. |
| Remote fetch vs local payload | Fetch from the features endpoint (tested via loopback server). `GBContext.featuresJson` exists only on the legacy class; `LocalGbFeatureRepository` reads a classpath/resource file but is not used by `GrowthBookClient`. For offline tests we serve the payload locally; "local payload only" mode for `GrowthBookClient` was not found. Cache: `isCacheDisabled(true)` used in tests; a `GbCacheManager`/`CacheMode` exists (file/in-memory). |
| Refresh | Default `STALE_WHILE_REVALIDATE`; background daemon thread `growthbook-feature-poll`. With `swrTtlSeconds(1)` a changed payload was visible after **1103 ms** (`requests=2`). Default TTL 60 s per docs. SSE strategy exists (`SERVER_SENT_EVENTS`), not tested (needs a streaming endpoint). `refreshFeatures(RefreshMode.FORCE)` forces a fetch. |
| Shutdown / threads | `provider.shutdown()` twice + `client.shutdown()` again: no exception; threads `before=0 during=[growthbook-feature-poll] after=[]` (the poll thread is gone within the 10 s wait). `GrowthBookClient.shutdown()` is `synchronized` and idempotent by inspection and by test. It also shuts down an owned async executor, listeners and plugins. Caveat: sticky-bucket flush waits up to 5 s if sticky bucketing is configured (not exercised). |
| Two providers, two domains | Two providers (different payloads) in domains `poc-<uuid>` on the process-wide `OpenFeatureAPI.getInstance()`: 16 threads x 1000 evaluations x 2 domains, no cross-talk, default provider object unchanged, `getProviderMetadata(domain)` distinct, closing provider 1 leaves provider 2 fully working while provider 1 returns caller defaults. |
| Context precedence | client-level context is used when the invocation gives none; the invocation context wins over client context (OpenFeature core merges; global/API context was not set in the test since it would affect all domains). |

### Quirks found (must be handled in E5)

- `FeatureResult.value` is erased to `Object`: **numbers always arrive as `Double`** (e.g. `100.0`) whatever `Class<T>` is passed (`Integer.class` included). The provider must convert and reject fractional values for Integer. The first version of the POC test mismatched on exactly this.
- The `Class<T>` argument is not validated at runtime; type checking is ours.
- `FeatureProvider.initialize(EvaluationContext)` and `getState()` are deprecated in OpenFeature Java 1.23.0 (with `-Werror` the override fails to compile): implement `initialize(ctx, domain)`, let the SDK own state.
- Blocking `initialize()` against a dead host takes ~15 s and logs via slf4j; no timeout option.
- The SDK's own documentation says full concurrency support "is still being refined" and recommends load testing; sticky-bucket and tracking callbacks need their own synchronization.

## Risks

| Risk | Severity | Mitigation |
|---|---|---|
| Java SDK only on JitPack: consumers of `tallyff-provider-growthbook` on Central cannot resolve it transitively without adding JitPack; conflicts with the project rule "no JitPack" | **High** (policy) | See Recommendation, needs maintainer decision |
| SDK maintenance/stability: fast release cadence (0.11.2 -> 0.13.0 in 5 weeks), 0.x versioning, 22 open issues, 18 stars; API (`UserContext`, `GrowthBookClient`) changed over time; some classes marked INTERNAL | Medium | Pin exact version, contract tests, adapter isolates the SDK |
| Heavy transitive tree (guava, okhttp 5, commons-math3) | Low/Medium | `implementation` scope in the provider module, document |
| No init timeout, 15 s dead-host init | Low | Wrap with `initializeAsync().get(t)` and cancel |
| Concurrency "still being refined" per vendor | Medium | Keep the 32x2000 concurrency test in the provider contract suite (spec 14.6) |
| Experiment/tracking callbacks (`trackingCallBackWithUser`) not covered | Low | out of scope for POC |
| Community OpenFeature Java provider abandoned and singleton-based | Info | we write our own |

## Recommendation

1. **GO** for GrowthBook in E5 using `GrowthBookClient` + `UserContext` behind our own OpenFeature Java provider (domain-scoped, owned client, idempotent shutdown).
   Never use the legacy `GrowthBook` class and never the Kotlin provider.
2. **Condition 1 (maintainer decision, blocking E5 design, not E3/E4):** how to ship a Central artifact whose upstream SDK is JitPack-only. Options:
   a. declare `growthbook-sdk-java` `compileOnly` in `tallyff-provider-growthbook` and require the user to add the JitPack repo plus the dependency (documented; the module still publishes cleanly to Central; matches the optional-integration pattern);
   b. depend on it normally and document the JitPack requirement (breaks transitive resolution for users without JitPack; conflicts with AGENTS.md);
   c. ask GrowthBook to publish to Central (open an upstream issue; the Kotlin SDK already is on Central);
   d. vendor/shade (MIT) a pinned copy: heavy maintenance. I recommend (a) now plus (c) in parallel. If none is acceptable, GrowthBook ships as "not on Central" or is dropped: the existing STATUS rule applies (E5 ships PostHog only).
3. **Condition 2:** pin `growthbook-sdk-java` to an exact version (0.13.0 verified), re-run the concurrency suite on every bump; keep our own conversion of `Double` -> Int and treat `Class<T>` as untrusted.
4. **Condition 3:** init through `initializeAsync()` with our own timeout; document the 15 s worst case.
5. Not verified (follow up in E5 if needed): SSE refresh, remote evaluation, sticky bucketing, encrypted payloads, tracking callbacks, cache modes, minimum OpenFeature Java 1.x version.

## Reproduce

```
./gradlew --no-daemon :poc:growthbook:build       # needs network on first run (downloads the checksum-pinned jar from jitpack.io + Maven Central deps)
```

Environment note: on this machine the default JDK is 25.0.5.1 and `:poc:growthbook:detekt` (detekt 1.23.8) aborts with `> 25.0.5.1` (version parsing)
regardless of sources, so the build was run with `JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64`, where it is green: 10 tests passed, ktlint and detekt clean.
`:core:detekt` only passes under JDK 25 because it has no sources. This affects every module that gets sources; it should be fixed in E1 tooling (detekt 2.x or run Gradle on JDK 21).

Final run (JDK 21):

```
GrowthBookClientIsolationTest > global attributes do not leak into or get overwritten by per-call user attributes() PASSED
POC-RESULT safe-client: 320000 evaluations in 712 ms, cross-talk=0
GrowthBookClientIsolationTest > shared client evaluates 32 threads x 2000 distinct users with zero cross-talk() PASSED
POC-RESULT legacy-shared-setAttributes: wrong results=20661 of 64000
LegacyStatefulLeakTest > legacy shared GrowthBook with setAttributes then getFeatureValue leaks across threads() PASSED
POC-RESULT threads: before=0 during=[growthbook-feature-poll] after=[]
OpenFeatureProviderPocTest > shutdown is idempotent and releases growthbook threads() PASSED
POC-RESULT init-failure: reported after 15044 ms (unreachable host)
OpenFeatureProviderPocTest > initialization failure is reported and caller defaults are returned() PASSED
OpenFeatureProviderPocTest > context precedence is global then client then invocation() PASSED
POC-RESULT two-domains: 32000 concurrent evaluations, cross-talk=0, close-one-keeps-other=OK
OpenFeatureProviderPocTest > two providers in distinct domains do not interfere and closing one leaves the other working() PASSED
POC-RESULT refresh: swrTtlSeconds=1, new payload visible after 1103 ms, requests=2
OpenFeatureProviderPocTest > refresh picks up a changed payload through background polling() PASSED
OpenFeatureProviderPocTest > all value types resolve through OpenFeatureAPI with the invocation context() PASSED
OpenFeatureProviderPocTest > initializeAsync allows a caller side timeout while blocking initialize does not() PASSED
BUILD SUCCESSFUL
```

## Productised in E5 (issues #43, #44)

Module `provider-growthbook` (`io.github.kdanzoff.tally.provider.growthbook.{configuration,adapter,lifecycle}`). Promoted from the POC: the
`PocGrowthBookProvider` evaluation path (only `GrowthBookClient.evalFeature(key, type, UserContext)`, never `setAttributes`), the loopback
`FeatureServer`, the 32 x 2000 isolation test (now run through the provider), refresh, shutdown/thread and two-domain tests. The legacy
leak demonstration stays here, not in the module.

- SDK scope: `compileOnly` + `testImplementation`; the published POM and Gradle module metadata of `tallyff-provider-growthbook` list only
  `tallyff-openfeature` and `kotlin-stdlib` (no GrowthBook SDK, no JitPack). Consumers add JitPack (restricted to group
  `com.github.growthbook.growthbook-sdk-java`) and `com.github.growthbook.growthbook-sdk-java:lib:0.13.0` themselves;
  `GrowthBookProviderFactory.create` fails with an actionable `FeatureToggleInitializationException` otherwise (tested, including with an
  isolated class loader that lacks the SDK).
- Initialization is bounded with `initializeAsync().get(requestTimeout)`; on failure/timeout the client is shut down. The SDK has no
  per-request socket timeout, so `requestTimeout` only bounds the initial fetch. `refreshInterval` maps to `swrTtlSeconds` (whole seconds >= 1).
  The SDK's on-disk cache is disabled.
- Contract suite (`GrowthBookContractTest`), no declared deviations. Encoding of `ContractFlags` in the features payload: `contract-enabled|color|limit|ratio`
  = feature with `defaultValue` only; `contract-payload` = `defaultValue` object; `contract-plan` = `defaultValue` fallback + one rule per plan
  `{"condition":{"plan":"<p>"},"force":"<value>"}`; `contract-missing` absent. Unreachable endpoint: `initialize` fails (not lazy).
