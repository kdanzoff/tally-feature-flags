# Public API review before the freeze (issue #72, 1.0.0-rc1)

The committed dumps (`<module>/api/<module>.api`) are the frozen surface; `apiCheck` runs in `./gradlew build`.
Reviewed on `integration-09-rc1` after adding `RuntimeHealth` (#75) and `EvaluationSettings` (#74).

## Findings

| # | Finding | Risk | Decision |
|---|---|---|---|
| 1 | Configuration types are Kotlin `data class`es (`FeatureToggleConfiguration`, `InitializationSettings`, `EvaluationSettings`, `PostHogFeatureProviderConfiguration`, `GrowthBookFeatureProviderConfiguration`, `FeatureKey`, `FeatureValue.*`; before this change). Their `copy`, `componentN` and the all-args constructor are public API, so **adding a property later is a binary-incompatible change** (it already happened once, with `evaluation`). | Medium for 1.x evolution | **Resolved (rc1):** `FeatureToggleConfiguration`, `InitializationSettings`, `EvaluationSettings` and both provider configurations are final classes with `equals`/`hashCode`/redacted `toString`, `builder(...)` / `toBuilder()`, and only required-argument constructors; their primary constructors are `internal` (hidden from the dump). `InitializationSettings`/`EvaluationSettings` are read-only views built by `FeatureToggleConfiguration.Builder`. New options are added to the builders only. `FeatureKey` and the `FeatureValue.*` variants stay data classes on purpose: single-value wrappers that will not gain fields. |
| 2 | `OpenFeatureRuntime`, `OpenFeatureToggleRuntimeFactory.Builder.openFeatureApi(OpenFeatureAPI)` and the `OpenFeatureRuntime` constructor expose OpenFeature SDK types. | Low | Accepted and documented (`openfeature` re-exports the SDK as `api`, ADR 0001/e4 design O1). |
| 3 | `FeatureToggle` has Kotlin default arguments on interface methods (generates `DefaultImpls`). Java callers must pass every argument. | Low | Accepted, documented in `docs/guide/usage.md`. |
| 4 | `PostHogManagedFeatureProvider` is public but only constructed internally by the factory. | Low | Kept public: it is the type of the SPI contract the factory returns. |
| 5 | `GrowthBookFeatureProviderFactory` exposes `SDK_CLIENT_CLASS`, `SDK_COORDINATES`, `SDK_GROUP` constants. | Low | Kept: used in error messages and by Spring conditions. |
| 6 | The `spring-boot-*-starter` modules have empty dumps (POM-only). | None | Expected. |
| 7 | New in rc1: `FeatureToggleRuntime.health` (abstract member added to an interface that only `OpenFeatureRuntime` implements) and `RuntimeHealth`. | Implementers of the interface break | Accepted pre-1.0; third parties are not expected to implement `FeatureToggleRuntime`. |

Everything else is `internal` (adapter, mappers, lifecycle, bounded evaluator, GrowthBook provider).
