# Architecture

Tally is a pragmatic DDD + hexagonal library. Dependencies point inward; Tally adapts existing engines and never reimplements one.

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
| `core` | Kotlin stdlib only | No OpenFeature, vendor SDK, Spring, HTTP client or logging implementation |
| `openfeature` | `core`, OpenFeature Java SDK (`api`) | Anti-corruption layer; the SDK is `api` because `OpenFeatureManagedProvider`, `OpenFeatureEvaluationAdapter` and `OpenFeatureRuntime` expose OpenFeature types |
| `provider-posthog` | `openfeature`; PostHog client as `implementation` | No PostHog/OkHttp/Gson type in public signatures |
| `provider-growthbook` | `openfeature`; GrowthBook SDK `compileOnly` | SDK is not in the published POM |
| `spring` | `core`, `openfeature`; Spring `compileOnly` | Compiled against Spring 6.2; also exercised with Spring 7 |
| `spring-boot-3-autoconfigure` / `spring-boot-4-autoconfigure` | `spring`; Boot and providers `compileOnly` | Boot generations are never on one classpath |
| `spring-boot-{3,4}-starter` | POM only | Pull no provider and no vendor SDK |

Also: no Spring annotations in core or provider modules, no static mutable state, no global OpenFeature shutdown, never replacing OpenFeature's default provider. These rules are enforced with ArchUnit tests.

## Domain model (`core`, package `io.github.kdanzoff.tally.core`)

There is no `FeatureFlag` entity, no repository and no domain event: the flag definitions live in the vendor system.

- `FeatureKey` (value object): non-blank, no leading/trailing whitespace, no control characters, at most 256 characters. Invalid input throws `InvalidFeatureKeyException` at construction.
- `FeatureContext` (immutable): optional `targetingKey` plus attributes. Supported attribute values: `String`, `Boolean`, `Int`, `Long`, `Float`, `Double`, `Instant`, and `List` / `Map<String, ...>` of those, nested. `null` or other types throw `InvalidFeatureContextException` (naming the attribute path, never the value). The input is deep-copied. `toString()` prints no names or values.
- `FeatureValue` (sealed): `StringValue`, `BooleanValue`, `NumberValue` (double), `ObjectValue`, `ArrayValue`, `NullValue`; `FeatureValue.of(plain)` converts plain Kotlin values.
- `FeatureToggleConfiguration(domain, defaultContext, initialization)` and `InitializationSettings(failFast = true, timeout = 10s)`.
- Exceptions (all unchecked, root `FeatureToggleException`): `InvalidFeatureKeyException`, `InvalidFeatureContextException`, `UnsupportedFeatureValueException`, `FeatureToggleInitializationException`, `FeatureProviderException`, `FeatureToggleStateException`.

## Ports and adapters

- Primary port: `FeatureToggle` (`isEnabled`, `getString`, `getInt`, `getLong`, `getDouble`, `getObject`) and `FeatureToggleRuntime` (lifecycle owner).
- Evaluation SPI: `FeatureEvaluation` has one method, `evaluate(EvaluationRequest(key, defaultValue, context, type))`, where `type` is a `FeatureType` (`BooleanType`, `StringType`, `IntType`, `LongType`, `DoubleType`, `ObjectType`); a Kotlin extension `evaluate(key, default, context)` infers the type. It returns `EvaluationResult(value, reason, errorCode, errorMessage)`; `EvaluationReason` is `RESOLVED`, `DEFAULTED` or `ERROR`; `EvaluationErrorCode` is `FLAG_NOT_FOUND`, `TYPE_MISMATCH`, `PARSE_ERROR`, `TARGETING_KEY_MISSING`, `PROVIDER_NOT_READY`, `GENERAL`.
- Provider SPI: `FeatureProviderFactory<C : ProviderConfiguration>` creates a `ManagedFeatureProvider` (closable, with a `providerId`). Provider modules implement the OpenFeature-aware subtype `OpenFeatureManagedProvider`.
- Application services (`core`): `FeatureEvaluationService` merges the default and invocation contexts and maps `FeatureProviderException` to the caller default; `ReadyGuardedFeatureToggle` returns the caller default unless the runtime is `READY`; `RuntimeLifecycle` is the thread-safe state machine.
- Adapter (`openfeature`): `OpenFeatureEvaluationAdapter` evaluates through an OpenFeature `Client` using the `*Details` methods, `ContextMapper` and `ValueMapper` translate between Tally and OpenFeature types, `OpenFeatureRuntime` owns the domain binding, `FeatureToggleRuntimeFactory` is the composition root.

## OpenFeature usage

Each runtime binds its provider to its own OpenFeature domain `"<configured domain>#<random UUID>"` on `OpenFeatureAPI.getInstance()` and obtains a client for that domain only. The default provider and the global/client contexts are never set; the Tally context is passed as the invocation context only. On close, the domain is rebound to a `NoOpProvider` (OpenFeature 1.23.0 has no per-domain unbind) and the managed provider is closed to release vendor resources; a small `domain -> NoOpProvider` entry stays in the SDK for the life of the JVM (accepted limit, see [ADR 0003](../adr/0003-openfeature-domains.md)). `OpenFeatureAPI.createIsolated()` is experimental and not used.

`getLong` is evaluated as a double and converted exactly (integral and `|v| <= 2^53`); otherwise the default is returned with `TYPE_MISMATCH`.

## Further reading

[ADR 0001 feasibility](../adr/0001-feasibility.md), [ADR 0002 core API](../adr/0002-core-api.md), [ADR 0003 OpenFeature domains](../adr/0003-openfeature-domains.md), [design notes](../design/), [specification](../specs/SPECS.md).
