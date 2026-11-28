# ADR 0006 - Flat package structure

- Status: **Accepted** (maintainer decision)
- Amends: [ADR 0002](0002-core-api.md) (package layout of `core`) and [ADR 0005](0005-single-feature-toggle-implementation.md) (package names of the single implementation).

## Context
ADR 0002 organised `core` as `domain` (model, value, exception), `application` (api, service, spi) and `configuration`,
and `openfeature` and the providers as `adapter`, `lifecycle`, `mapper`, `configuration` packages. After ADR 0005 removed the
evaluation port and the decorators, `core` is about seven public types. The in-module layers then separated one or two
classes each, forced long imports and added no protection that the module boundaries do not already give.

## Decision
- Public API lives in the module root package: `io.github.kdanzoff.tally.core`, `io.github.kdanzoff.tally.openfeature`,
  `io.github.kdanzoff.tally.provider.posthog`, `io.github.kdanzoff.tally.provider.growthbook`.
- Extension contracts live in an `spi` sub-package (`core.spi`: `FeatureProviderFactory`, `FeatureProviderConfiguration`,
  `ManagedFeatureProvider`; `openfeature.spi`: `OpenFeatureManagedProvider`). Nothing else is split into sub-packages.
- There are no `domain`, `application`, `configuration`, `adapter`, `lifecycle` or `mapper` packages. Implementation
  classes (`OpenFeatureAdapter`, `RuntimeLifecycle`) are Kotlin `internal` in the module root package.
- The dependency rules are module-level, enforced by ArchUnit: `core` depends on the Kotlin stdlib only; `openfeature` on
  `core` and the OpenFeature SDK; providers on `core`, `openfeature` and their vendor SDK, never on each other; `spring*`
  is the outermost layer. Inside a module the only package rule is that the root package does not depend on `spi`.

## Consequences
- ArchUnit rules that referenced `domain..`, `application..` and `configuration..` were rewritten at module and
  root/`spi` level (core, openfeature, providers, `quality-tests`); each rule keeps its negative fixture where it had one.
- Public packages and class FQNs changed (pre-1.0, no compatibility promise): imports, Spring auto-configuration class
  references, docs and diagrams were updated.
- No in-module layering is enforced any more; a reviewer must keep the module small and cohesive. Revisit if a module grows.
