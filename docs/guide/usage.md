# Usage

## Dependencies

Tally requires **Java 21 or newer** (all modules are compiled for Java 21, see [ADR 0008](../adr/0008-java-21-minimum.md)).

One artifact is enough: `tallyff-provider-posthog` or `tallyff-provider-growthbook` (or a Spring Boot starter) brings `tallyff-openfeature` and `tallyff-core` transitively as `api` dependencies. Do not list them separately.

## Create a runtime

A runtime owns one provider and one OpenFeature domain. Register provider factories explicitly (no reflection, no classpath scanning) and create runtimes from the factory:

```kotlin
val factory = OpenFeatureToggleRuntimeFactory.builder()
    .register(PostHogFeatureProviderFactory())      // keyed by PostHogFeatureProviderConfiguration
    .build()                                 // at least one factory is required

val runtime = factory.create(
    FeatureToggleConfiguration(name = "checkout"),
    PostHogFeatureProviderConfiguration(projectApiKey = apiKey),
)
runtime.initialize()
```

- `create` returns an *uninitialized* runtime (`CREATED`). It throws `FeatureToggleInitializationException` if no factory is registered for the configuration's class, if the provider factory fails, or if the provider is not an `OpenFeatureManagedProvider`.
- The factory is immutable and can create any number of independent runtimes; `register` returns a new builder and rejects a duplicate configuration type.
- `name` must match `[A-Za-z0-9._-]{1,128}`.
- From Java, Kotlin default arguments on `FeatureToggle` methods are unavailable: pass every argument (`null` for no context).

## Evaluate

```kotlin
val toggles: FeatureToggle = runtime.featureToggle
toggles.isEnabled(FeatureKey("new-checkout"), defaultValue = false)
toggles.getString(FeatureKey("banner"), "none")
toggles.getInt(FeatureKey("page-size"), 20)
toggles.getLong(FeatureKey("max-bytes"), 1_000_000L)
toggles.getDouble(FeatureKey("rate"), 0.5)
toggles.getObject(FeatureKey("layout"), FeatureValue.NullValue)
```

Defaults when omitted: `false`, `""`, `0`, `0L`, `0.0`, and no context. `getObject` requires an explicit default `FeatureValue`.

### Evaluation never throws; the caller default is authoritative

Whenever a value cannot be produced (flag missing, type mismatch, provider error, targeting key missing, runtime not `READY`, runtime closed, provider unreachable) the value you passed as `defaultValue` is returned. Provider and runtime problems are never thrown from `FeatureToggle` methods. Invalid *input* is the exception: an invalid `FeatureKey` or `FeatureContext` throws at construction, before any evaluation. Tally itself does not log; the reason for a fallback is not surfaced through `FeatureToggle`.

## Context

```kotlin
FeatureContext(
    targetingKey = "user-42",
    attributes = mapOf("plan" to "pro", "beta" to true, "groups" to mapOf("company" to "acme")),
)
```

Contexts are validated and deep-copied on construction. Use `FeatureContext.EMPTY` or `null` for none.

### Precedence

1. The runtime's **default context** (`FeatureToggleConfiguration.defaultContext`, or `tally.context.attributes` in Boot) is the base.
2. The **invocation context** passed to a call is merged on top: its targeting key (when non-null) and every attribute it defines replace the default's. Replacement is per top-level attribute; nested maps are not merged.
3. The merged result is handed to OpenFeature as the *invocation* context, the highest OpenFeature precedence. Tally never sets the OpenFeature global or client context, so nothing below it can interfere. No `ThreadLocal` is used.

The Boot `tally.context.*` properties can only define attributes, not a default targeting key.

## Lifecycle

States of `FeatureToggleRuntime.state`: `CREATED -> INITIALIZING -> READY -> CLOSING -> CLOSED`.

| Call | Behaviour |
|---|---|
| `initialize()` | `CREATED`: binds the provider and waits at most `initialization.timeout` (default 10 s). Second call while `READY`: no-op. Calling in `INITIALIZING`, `CLOSING` or `CLOSED` throws `FeatureToggleStateException`. |
| failed or timed-out initialization, `failFast = true` (default) | Resources are released, the state becomes `CLOSED` and `FeatureToggleInitializationException` is thrown. |
| failed or timed-out initialization, `failFast = false` | No exception: the runtime becomes `READY`, `OpenFeatureRuntime.initializationError` holds the cause, `health` is `DEGRADED`, and evaluations return the caller defaults. |
| `close()` | Idempotent and thread-safe. Releases only this runtime's domain and provider (never a global shutdown). If releasing fails, one `FeatureToggleException` with suppressed causes is thrown after everything was released. |

### Health

`FeatureToggleRuntime.health` tells whether evaluations really reach the provider: `UP` (`READY`, initialized), `DEGRADED` (`READY` after a failed initialization with `failFast = false`: every evaluation returns the caller default) and `DOWN` (any other state). Use it for readiness checks; in Spring inject the `FeatureToggleRuntime` bean and read `runtime.health` (an Actuator `HealthIndicator` is not provided yet).

Outside `READY`, `featureToggle` returns caller defaults. This is enforced by Tally, because vendor SDKs keep answering after close. `FeatureToggleRuntime` is `AutoCloseable`, so `use { }` works. In Spring the container calls `initialize` and `close` for you.

## Evaluation timeout

PostHog evaluates remotely, so `isEnabled(...)` blocks for a network call, and the PostHog SDK has no request timeout. Set `FeatureToggleConfiguration.builder("checkout").evaluationTimeout(Duration.ofMillis(300)).build()` (Spring: `tally.evaluation.timeout=300ms`) on latency-sensitive paths: an evaluation slower than that returns the caller default (logged once at WARN as `TIMEOUT`, then DEBUG). Unset (default) means no bound and no overhead, which suits GrowthBook's local evaluation. A bounded runtime runs evaluations on at most 64 daemon worker threads; if a provider hangs and ignores interrupts until they are all busy, further evaluations return the default immediately. See [ADR 0009](../adr/0009-evaluation-timeout.md).

## Several runtimes

Each runtime has its own provider, domain and (for the providers) vendor client; closing one leaves the others working. Use a distinct `name` per runtime for readability; uniqueness is guaranteed by the random suffix.

## Structured values

`getObject` returns a `FeatureValue`. Convert with `toPlain()` (`null`, `String`, `Boolean`, `Double`, `Map`, `List`). All numbers are doubles. An OpenFeature `Instant` is mapped to its ISO-8601 string.

## Mapping notes

Context attribute types map to OpenFeature as: `Int`, `Long` within `Int` range -> integer; `Long` outside it -> double (precision above 2^53 is lost); `Float` -> double; `Instant`, `List`, `Map` -> OpenFeature instant, list, structure.

## Troubleshooting: what you will see in the logs

Tally logs through the **SLF4J API** only (ADR 0007); your application provides the implementation (Spring Boot already has Logback; plain Kotlin/Spring Framework apps add one, for example `runtimeOnly("org.slf4j:slf4j-simple:2.0.20")`). Without an implementation SLF4J prints a one-time "no providers" notice and nothing else.

Logger names are the class names under `io.github.kdanzoff.tally`, so one prefix controls everything. Spring Boot: `logging.level.io.github.kdanzoff.tally=DEBUG` (or just `...tally.openfeature=DEBUG`, `...tally.provider.posthog=DEBUG`).

| Logger | INFO / WARN / ERROR | DEBUG |
|---|---|---|
| `io.github.kdanzoff.tally.openfeature.OpenFeatureRuntime` | INFO `Tally runtime 'main' ready (provider posthog, openFeatureDomain main#...)`, INFO closed; ERROR with the cause when initialization fails or times out (also with `failFast = false`, then "continuing: every evaluation returns the caller default"); WARN when closing raised errors | binding and releasing steps |
| `io.github.kdanzoff.tally.openfeature.OpenFeatureAdapter` | WARN **once** per error code: `Feature 'x' could not be evaluated (FLAG_NOT_FOUND: <provider message>); returning the caller default. Repeats of this error are logged at DEBUG.` (the next success re-arms it) | repeats of that failure; every evaluation as `Feature 'x' evaluated by runtime 'main': PROVIDER_VALUE (...)` (the provider returned the flag's value) or `PROVIDER_FLAG_DEFAULT (...)` (the provider returned the flag's own default because no rule matched); neither is your caller default, which is only used after a WARN; evaluations while the runtime is not `READY` |
| `io.github.kdanzoff.tally.provider.posthog.*` | INFO `PostHog client created (host ...)`, INFO closed; WARN/ERROR when closing or creating the client fails | client creation and shutdown steps |
| `io.github.kdanzoff.tally.provider.growthbook.*` | INFO `GrowthBook features loaded`; ERROR with the cause when the first fetch fails; WARN on the first evaluation exception | client creation, each evaluation outcome |
| `io.github.kdanzoff.tally.core.FeatureToggleConfiguration` | | configuration built / rejected rule |

Never logged: API/client/decryption keys, targeting keys, attribute values, `FeatureContext.toString()`, flag values.

Example: PostHog answers 401 because the project key is wrong (the SDK reports it as a missing flag, so the runtime stays `READY` and the caller default is returned). PostHog's SDK hides the HTTP status and its provider only says "not found", so Tally cannot print `401` itself; you now see, once:

```
WARN  i.g.k.t.openfeature.OpenFeatureAdapter - Feature 'new-checkout' could not be evaluated (FLAG_NOT_FOUND: Flag 'new-checkout' not found.); returning the caller default. The flag may not exist, or the provider's backend rejected or did not answer the request (invalid API key, wrong host, network); the provider does not say which. Repeats of this error are logged at DEBUG.
```

Fix the key (and check the region: an EU project needs `tally.posthog.cloud.region=eu`, or `PostHogRegion.EU` in code), then raise the level to DEBUG if you want every evaluation traced.
