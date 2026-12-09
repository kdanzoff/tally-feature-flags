# Architecture

Tally is a hexagonal library with a flat package structure ([ADR 0006](../adr/0006-flat-package-structure.md)). Dependencies point inward at module level; Tally adapts existing engines and never reimplements one.

## Modules and dependency direction

```
spring-boot-{3,4}-starter  (POM only)
        |
spring-boot-{3,4}-autoconfigure ----> spring ----> openfeature ----> core
                                                       ^
provider-posthog ---------------------------------------+
provider-growthbook ------------------------------------+   (providers never depend on each other)
```

| Module (artifact `tallyff-<name>`) | Depends on | Rule |
|---|---|---|
| `core` | Kotlin stdlib + SLF4J API | No OpenFeature, vendor SDK, Spring, HTTP client or logging implementation |
| `openfeature` | `core`, OpenFeature Java SDK (`api`), SLF4J API | Anti-corruption layer; the SDK is `api` because `OpenFeatureManagedProvider` and `OpenFeatureRuntime` expose OpenFeature types |
| `provider-posthog` | `openfeature`; PostHog client as `implementation` | No PostHog/OkHttp/Gson type in public signatures |
| `provider-growthbook` | `openfeature`; GrowthBook SDK `compileOnly` | SDK is not in the published POM |
| `spring` | `core`, `openfeature`; Spring `compileOnly` | Compiled against Spring 6.2; also exercised with Spring 7 |
| `spring-boot-3-autoconfigure` / `spring-boot-4-autoconfigure` | `spring`; Boot and providers `compileOnly` | Boot generations are never on one classpath |
| `spring-boot-{3,4}-starter` | POM only | Pull no provider and no vendor SDK |

Also: no Spring annotations in core or provider modules, no static mutable state, no global OpenFeature shutdown, never replacing OpenFeature's default provider. These rules are enforced with ArchUnit tests.

## Core model (`core`, package `io.github.kdanzoff.tally.core`)

The public API lives in the module root package; extension contracts live in the `spi` sub-package (`io.github.kdanzoff.tally.core.spi`). There are no `domain`, `application` or `configuration` sub-packages.

There is no `FeatureFlag` entity, no repository and no domain event: the flag definitions live in the vendor system.

- `FeatureKey` (value object): non-blank, no leading/trailing whitespace, no control characters, at most 256 characters. Invalid input throws `InvalidFeatureKeyException` at construction.
- `FeatureContext` (immutable): optional `targetingKey` plus attributes. Supported attribute values: `String`, `Boolean`, `Int`, `Long`, `Float`, `Double`, `Instant`, and `List` / `Map<String, ...>` of those, nested. `null` or other types throw `InvalidFeatureContextException` (naming the attribute path, never the value). The input is deep-copied. `toString()` prints no names or values.
- `FeatureValue` (sealed): `StringValue`, `BooleanValue`, `NumberValue` (double), `ObjectValue`, `ArrayValue`, `NullValue`; `FeatureValue.of(plain)` converts plain Kotlin values.
- `FeatureToggleConfiguration.builder(name)` with `defaultContext`, `failFast` (default true), `initializationTimeout` (10 s) and `evaluationTimeout` (none); read-only `InitializationSettings` / `EvaluationSettings` views.
- Exceptions (all unchecked, root `FeatureToggleException`): `InvalidFeatureKeyException`, `InvalidFeatureContextException`, `UnsupportedFeatureValueException`, `FeatureToggleInitializationException`, `FeatureProviderException`, `FeatureToggleStateException`.

## Ports and adapters

- Primary port: `FeatureToggle` (`isEnabled`, `getString`, `getInt`, `getLong`, `getDouble`, `getObject`) and `FeatureToggleRuntime` (lifecycle owner).
- Provider SPI: `FeatureProviderFactory<C : FeatureProviderConfiguration>` (package `core.spi`) creates a `ManagedFeatureProvider` (closable, with a `providerId`). Provider modules implement the OpenFeature-aware subtype `OpenFeatureManagedProvider`.
- Evaluation (`openfeature`): there is no evaluation port in `core` (ADR 0005). The internal `OpenFeatureAdapter` is the single `FeatureToggle` implementation: it returns the caller default unless the runtime is `READY`, merges the default and invocation contexts (invocation wins), evaluates through an OpenFeature `Client` using the `*Details` methods and returns the caller default on any error (including an `OpenFeatureError` escaping the SDK). `RuntimeLifecycle` (internal) is the thread-safe state machine; `ContextMapper` and `ValueMapper` translate between Tally and OpenFeature types, `OpenFeatureRuntime` owns the domain binding, `OpenFeatureToggleRuntimeFactory` is the composition root.

How these pieces connect to OpenFeature's `FeatureProvider` (component and sequence diagrams): [Runtime wiring](runtime-wiring.md).

## OpenFeature usage

Each runtime binds its provider to its own OpenFeature domain `"<configured name>#<random UUID>"` on `OpenFeatureAPI.getInstance()` and obtains a client for that domain only. The default provider and the global/client contexts are never set; the Tally context is passed as the invocation context only. On close, the domain is rebound to a `NoOpProvider` (OpenFeature 1.23.0 has no per-domain unbind) and the managed provider is closed to release vendor resources; a small `domain -> NoOpProvider` entry stays in the SDK for the life of the JVM (accepted limit, see [ADR 0003](../adr/0003-openfeature-domains.md)). `OpenFeatureAPI.createIsolated()` is experimental and not used.

`getLong` is evaluated as a double and converted exactly (integral and `|v| <= 2^53`); otherwise the default is returned with `TYPE_MISMATCH`.

## Further reading

[ADR 0001 feasibility](../adr/0001-feasibility.md), [ADR 0002 core API](../adr/0002-core-api.md), [ADR 0003 OpenFeature domains](../adr/0003-openfeature-domains.md), [ADR 0005 single FeatureToggle implementation](../adr/0005-single-feature-toggle-implementation.md), [design notes](../design/), [specification](../specs/SPECS.md).
