# Runtime wiring: from `FeatureToggle` to the OpenFeature `FeatureProvider`

This page shows how a call to `featureToggle.isEnabled(...)` reaches the vendor SDK (PostHog or GrowthBook), and where OpenFeature's
`dev.openfeature.sdk.FeatureProvider` sits relative to Tally's `FeatureToggleRuntime`.

In one sentence: **the `FeatureToggleRuntime` (implemented by `OpenFeatureRuntime`) holds an `OpenFeatureManagedProvider`, which itself
holds the OpenFeature `FeatureProvider`; the runtime binds that `FeatureProvider` to an OpenFeature domain of its own and evaluates
through an OpenFeature `Client` of that domain.** Application code only sees `FeatureToggle`.

The diagrams only describe what the code does (names checked against the sources). See also [Architecture](architecture.md).

## (a) Components and dependencies

Solid arrow with a triangle = "implements / extends"; filled diamond = "owns (creates and closes)"; plain arrow = "calls".
The modules are the hexagonal layers: `core` at the centre, `openfeature` (anti-corruption layer), the provider modules, then Spring
on the outside.

![runtime-wiring-components](diagrams/runtime-wiring-components.png)

PlantUML source: [`diagrams/runtime-wiring-components.puml`](diagrams/runtime-wiring-components.puml)

The plain Spring configuration (`@EnableTally` / `TallyConfiguration`) declares the same two beans, `tallyFeatureToggleRuntime` and
`tallyFeatureToggle`; the application supplies `OpenFeatureToggleRuntimeFactory`, `FeatureToggleConfiguration` and the
`FeatureProviderConfiguration`.

## (b) Sequence: creation, initialization, evaluation, close

GrowthBook example (all the code is in Tally); PostHog differences are in the `alt` blocks. With Spring Boot, steps 1 to 3 are done by
the beans `tallyGrowthBookRuntimeFactory`, `tallyGrowthBookProviderConfiguration` and `tallyFeatureToggleRuntime`
(init method `initialize`, destroy method `close`).

![runtime-wiring-sequence](diagrams/runtime-wiring-sequence.png)

PlantUML source: [`diagrams/runtime-wiring-sequence.puml`](diagrams/runtime-wiring-sequence.puml)

## (c) Who is who

- **`FeatureProvider`** (OpenFeature SDK): the real engine. It receives `(key, default, OpenFeature context)` and talks to the vendor SDK.
  PostHog ships one (`PostHogProvider`); for GrowthBook, Tally wrote `GrowthBookFeatureProvider`.
- **`ManagedFeatureProvider`** (core) / **`OpenFeatureManagedProvider`** (openfeature): the ownership wrapper. It carries the
  `FeatureProvider` (`featureProvider`), a `providerId` and a `close()` that releases what OpenFeature's `shutdown()` does not
  (the PostHog client, for example). A `FeatureProviderFactory` creates it from a `FeatureProviderConfiguration`.
- **`FeatureToggle`** (core primary port): what the application injects and calls. Its only implementation is the internal
  `OpenFeatureAdapter` (module `openfeature`, [ADR 0005](../adr/0005-single-feature-toggle-implementation.md)): it returns the
  caller default unless the runtime is `READY`, merges the default and invocation contexts, calls the OpenFeature `Client`
  (`get*Details`) and returns the caller default on any error. There is no evaluation port in `core`.
- **`FeatureToggleRuntime`** (core port, implemented by `OpenFeatureRuntime`): the lifecycle owner. It owns the managed provider,
  picks the unique OpenFeature domain, binds the `FeatureProvider` to that domain in `initialize()`, unbinds it and closes everything
  in `close()`, and exposes the `FeatureToggle` already wired to the `Client` of that domain. Its internal `RuntimeLifecycle` is the
  thread-safe state machine.
