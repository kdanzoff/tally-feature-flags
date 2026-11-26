POSTHOG: GO-WITH-CONDITIONS

# PostHog feasibility POC (E2, issues #18, #22, PostHog half of #21)

Date: 2026-11-26. Code: `poc/posthog/` (throwaway, never published). Result: `./gradlew :poc:posthog:build --no-daemon`
green (compile, ktlint, detekt, 11/11 tests) **when Gradle runs on JDK 21** (see "Environment finding" below).

## Verdict

The official provider exists, is published on Maven Central, works with Java 21 and with the project's Kotlin 2.4.21, supports
boolean / string / int / long / double / object flags, maps `targetingKey` to the distinct id, preserves group reserved attributes,
is safe under concurrent per-invocation contexts, and its `shutdown()` does NOT close the PostHog client (spec claim confirmed
from source and by test). GO, with the conditions below (all are adapter-level work, none blocks Core).

Conditions:
1. Tally must own and close the `PostHogInterface` client itself (`close()`), and enforce its own CLOSED state: after
   `client.close()` the SDK still evaluates remotely (observed), so the provider will not start failing by itself.
2. Provider is young (0.1.x, first release weeks before this POC) and pins `posthog-server:2.24.2`; the latest is 2.28.0
   (tests pass with 2.28.0 forced). Pin versions explicitly, track upgrades.
3. Error mapping is coarse: unreachable backend / failed `/flags` request surfaces as `FLAG_NOT_FOUND` (not a provider/general
   error). The default value is still returned, so the "caller default is authoritative" rule holds, but the adapter must not
   rely on the error code to distinguish "flag missing" from "backend down".
4. Per-domain removal is not possible on the OpenFeature singleton (see Lifecycle); use `OpenFeatureAPI.createIsolated()`
   (experimental in SDK 1.23.0) or accept domain leakage until JVM exit. Decide in E4.

## 1. Verified coordinates and versions (Q A, #18)

| Item | Value |
|---|---|
| Provider | `com.posthog:posthog-server-openfeature:0.1.3` (spec coordinates correct). Versions on Central: 0.1.0..0.1.3. Latest = release = 0.1.3, Maven Central last-modified 2026-11-13 |
| Underlying client | `com.posthog:posthog-server` (not posthog-java). Provider 0.1.3 depends on 2.24.2 (pulls `com.posthog:posthog:6.49.1`); latest 2.28.0 (2026-11-26, pulls `posthog:7.1.1`) |
| License | MIT (POM of all PostHog artifacts) |
| Java target | provider classfile major 55 (Java 11); posthog-server / posthog core / okhttp major 52 (Java 8). Fine on 21 |
| OpenFeature SDK needed | `dev.openfeature:sdk:1.23.0` (compile dep of the provider; latest stable on Central is 1.23.0, 2026-09-28; SDK itself is Java 11) |
| Kotlin | provider built with Kotlin stdlib 2.1.21 (`kotlin-stdlib-jdk8` 2.1.21); Gradle resolves to project's 2.4.21; compiled and ran fine with Kotlin 2.4.21 (warnings-as-errors on) |
| Transitive deps (runtime classpath) | `posthog-server` -> `posthog` core, `okhttp:4.12.1` (via okhttp-bom 4.12.1), `okio-jvm:3.11.0`, `gson:2.10.1`, `kotlin-stdlib-jdk8:2.1.21`; `sdk` -> `slf4j-api:2.0.19` (API only, no binding; SLF4J prints a NOP warning if none present). PostHog logs through its own `config.logger` and the provider through `java.util.logging`. |
| Source repo | POM url points to `github.com/PostHog/posthog-android` (monorepo). Sources jars exist on Central and were read |

HTTP client: **OkHttp 4.12.1 is dragged in by the PostHog client** (runtime scope in the POM). JSON: Gson 2.10.1. These belong only in
`provider-posthog` (never Core / openfeature module). `dev.openfeature:sdk` drags `slf4j-api` into any module that uses it
(openfeature module and below), but not into Core.

### Client API (read from sources, posthog-server 2.28.0)
- Create: `PostHog.with(PostHogConfig.builder("<project token>").host(url).preloadFeatureFlags(false).sendFeatureFlagEvent(true).build()): PostHogInterface`
  (Kotlin `PostHogConfig` also has an `invoke(projectToken=...)`; `localEvaluation(true)` + `personalApiKey(...)` for local evaluation).
- Close: `PostHogInterface.close()` (idempotent; flushes queue, stops queue and flag poller, clears caches). No-op on second call.
- Provider: `PostHogProvider(client: PostHogInterface, options = PostHogProviderOptions.builder().defaultDistinctId(..).build())`.
- Provider `shutdown()` body is empty with the comment "the caller owns the client lifecycle" (KDoc: "[shutdown] does not close the client").
  Confirmed by test `provider shutdown does not close the posthog client` and `api shutdown ... leaves the posthog client open`.
- `initialize()` calls `client.reloadFeatureFlags()`, which only fetches definitions when local evaluation is enabled; failures are caught and logged
  (java.util.logging WARNING). Therefore the provider is READY immediately, even against an unreachable host.
- Endpoints actually used (from `PostHogApi`): `POST {host}/flags/?v=2` (remote evaluation, JSON body: `api_key`, `distinct_id`, `groups`,
  `person_properties`, `group_properties`, `flag_keys_to_evaluate`, `geoip_disable`, `timezone`), `POST {host}/batch/` (events incl. `$feature_flag_called`),
  `GET {host}/array/{token}/config` (remote config; `remoteConfig(false)` is deprecated and a no-op in 2.28.0), `GET {host}/api/feature_flag/local_evaluation/`
  only with local evaluation. The mock server in the POC serves these with the JDK `com.sun.net.httpserver`.

## 2. Provider behaviour (from source, then proven by tests)

Flag types: boolean = enabled; string = multivariate variant key; int/long/double = variant key parsed as number (decimal or `0x` hex;
non numeric -> `TYPE_MISMATCH`); object = flag *payload* which must be a JSON object or array (converted to OpenFeature `Value`, depth <= 64;
numbers become int/long/double; JSON null supported). **Unsupported**: a payload that is a bare scalar (number/string/boolean) as an object value
-> `TYPE_MISMATCH` (so "numeric payloads" are not readable; only numbers encoded as variant key are); invalid JSON -> `PARSE_ERROR`; boolean flags read
as string/number -> `TYPE_MISMATCH`; unknown key -> `FLAG_NOT_FOUND`; disabled flag read as string/number/object returns the caller default with reason DEFAULT.
Context mapping: `targetingKey` -> distinct id (blank -> `TARGETING_KEY_MISSING` unless `defaultDistinctId` set); reserved attribute `groups` (structure type->key) ->
groups; reserved `groupProperties` (structure type->structure) -> group properties; every other attribute -> person properties. A `$feature_flag_called`
event is captured per evaluation unless `sendFeatureFlagEvent=false`. Each evaluation issues one `/flags` request for one requested key unless the SDK
cache (default 1000 entries, 5 min, keyed by distinctId+groups+person props+group props+flagKeys) hits.

## 3. Test results (`poc/posthog/src/test/kotlin/poc/posthog/`, 11 passed, 0 failed; also green with posthog-server forced to 2.28.0)

| Test | Proves |
|---|---|
| boolean string numeric and object flags through a unique domain | UUID domain on the singleton, `providerState == READY`; boolean, string, int, hex int, long, double, object (nested objects, arrays, bool, null, double, long), TYPE_MISMATCH/PARSE_ERROR/FLAG_NOT_FOUND all return the caller default; no local-evaluation request |
| targeting key maps to distinct id... | `distinct_id` == targetingKey, other attributes -> `person_properties`, `targetingKey` not leaked, `flag_keys_to_evaluate` forwarded |
| missing targeting key... | `TARGETING_KEY_MISSING` + default; with `defaultDistinctId("anonymous")` works |
| group reserved attributes are preserved | `groups`, `groupProperties` arrive as `groups` / `group_properties` and are not duplicated in `person_properties` |
| invocation context beats client and api context | precedence invocation > client > api (on an isolated API so the global context is untouched) |
| concurrent evaluations never cross-talk | 32 threads x 100 iterations x 3 evals on one shared Client/domain, distinct targeting keys, plus same distinct id with alternating person properties: 0 mismatches |
| initialization is ready without network... | unreachable host -> READY; evaluation returns caller default, error code `FLAG_NOT_FOUND`, reason ERROR |
| provider shutdown does not close the posthog client | `provider.shutdown()` twice is harmless; client still evaluates |
| api shutdown on an isolated api... | `shutdown()` on `createIsolated()` calls provider.shutdown exactly once (idempotent on 2nd call), PostHog client stays open |
| two domains two clients close one... | two domains / two mock servers / two clients; `phA.close()` (twice) leaves domain B working; rebinding domain A to a NoOp provider does not affect B or the default provider |
| feature flag called events are sent | `$feature_flag_called` with the distinct id reaches `/batch/` |

## 4. Lifecycle: what is global (from OpenFeature Java SDK 1.23.0 sources)

- `OpenFeatureAPI.getInstance()` is a process-wide singleton: providers per domain, default provider, API hooks, global evaluation context, event handlers, transaction context propagator.
- `OpenFeatureAPI.shutdown()` on the singleton shuts down **every** provider (all domains and the default), clears hooks, resets the global context and event handlers. Never call it from a Tally runtime close.
- There is **no per-domain unbind/clear API**. `setProvider(domain, other)` replaces and shuts down the old provider (for PostHog: a no-op). A domain therefore stays registered until JVM exit or until rebinding it (our POC rebinds to `NoOpProvider`). Provider instances are tracked in a static weak registry (spec 1.8.4: a provider instance must not be bound to two API instances).
- `OpenFeatureAPI.createIsolated()` (public, marked experimental/"subject to change" in 1.23.0) returns a fully isolated API (providers, hooks, context, events). `shutdown()` on it affects only that instance. This is the cleanest answer to spec §7.1 but is experimental; alternative is unique domain + explicit client close + rebind to NoOp.
- The spec §7.1 rule "never replace the default provider / no global shutdown" is satisfiable: all tests use UUID domains, only call `shutdown()` on isolated instances, cleanup rebinds only our domains.
- Closing the PostHog client is the only way to release PostHog resources (queue thread, poller, OkHttp dispatcher). After `close()` the SDK still answers `evaluateFlags` remotely (observed: value still returned), so Tally must gate evaluations by its own runtime state.
- PostHog SDK has static mutable state worth knowing: `PostHogStateless.projectTokens` (non-synchronized set, only produces a warning log "already has a PostHog instance" if two clients share a token) and the optional uncaught-exception handler (process-wide, off by default; keep `captureUncaughtExceptions=false`).

## 5. Deviations from the spec
- Spec §8.2 "Manage the underlying PostHog client / close explicitly": confirmed, and extended: closing is idempotent but does not make later evaluations fail.
- Spec §7.1 "no global shutdown" is only fully enforceable with `createIsolated()` or by never calling `api.shutdown()`; per-domain deregistration does not exist.
- Spec lists "supported documented flag types": numeric values are variant-key-derived (not payload); scalar payloads are unsupported through the object type.
- Spec's config prefix etc. unaffected. Version note: the spec said `<verified-version>`; verified = 0.1.3.

## 6. Risks
- Provider 0.1.x maturity; transitive `posthog-server` 2.24.2 is older than 2.28.0 (override works, tested).
- Error code for transport failure is `FLAG_NOT_FOUND`; default value is returned (OK) but observability must come from PostHog logger/our own logging.
- Each OpenFeature evaluation = one HTTP request (when not cached); local evaluation (needs personal API key) would avoid that; not exercised (no PostHog account, mock cannot validate real local-evaluation definitions).
- Real PostHog server behaviour (response shapes) is mocked from SDK sources, not from a live server. The v2 `/flags` response shape was read from `PostHogFlagsResponse`/`FeatureFlag` classes.
- SDK warning-level logging: OpenFeature SDK needs an SLF4J binding in apps; posthog logs go to its own logger (debug off by default).
- Never log `PostHogConfig` (contains project token, personal API key) or contexts.

## 7. Environment finding (not PostHog related)
`./gradlew build` fails in `:poc:posthog:detekt` when Gradle runs on the machine's default JDK 25 (`25.0.5.1`: detekt 1.23.8 cannot parse the version string). `:core` etc. pass only because they have no Kotlin sources yet. With `JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64` the full build is green. Fix before E3 (run Gradle on JDK 21 or upgrade detekt).

## Productised in E5 (issues #41, #42)

Module `provider-posthog` (`io.github.kdanzoff.tally.provider.posthog.{configuration,lifecycle}`): `PostHogProviderConfiguration` (validated, redacted `toString`),
`PostHogProviderFactory`, `PostHogManagedProvider` (owns the PostHog client and the OpenFeature `PostHogProvider`; `close()` closes the client exactly once,
idempotent; the upstream provider's `shutdown()` does not). PostHog/OkHttp/Gson are `implementation` only (runtime scope in the POM, no type in any public signature).

Contract deviations declared in `PostHogContractTest`: `NUMBER_ONLY_FROM_VARIANT`, `TRANSPORT_FAILURE_AS_FLAG_NOT_FOUND`. Encoding of ContractFlags in the mock
(`MockPostHogServer` KDoc): numbers are variant keys (`"42"`, `"2.5"`), the object is the flag payload (JSON object), the plan flag's variant depends on
`person_properties.plan`, `contract-missing` is absent. Findings: the SDK (`posthog-server` 2.24.2) exposes no request/connect timeout, so the configuration has no
`requestTimeout`; `groups`/`groupProperties` reach the server as `groups`/`group_properties` and never as person properties (asserted by
`PostHogManagedProviderTest`).
