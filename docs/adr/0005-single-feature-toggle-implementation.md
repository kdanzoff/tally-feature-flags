# ADR 0005 - Single FeatureToggle implementation in `openfeature`

- Status: **Accepted** (maintainer decision, "Option A")
- Supersedes: [ADR 0004](0004-kotlin-result-in-core.md). Amends: [ADR 0002](0002-core-api.md) (decision 2 and the two post-0.7.0 amendments). Amended by [ADR 0006](0006-flat-package-structure.md) (flat packages).

## Context
ADR 0002 gave `core` an internal evaluation port (`FeatureEvaluation`, with `EvaluationRequest`, `FeatureType`,
`EvaluationResult`, `EvaluationReason`, `EvaluationErrorCode`) and two decorators (`DefaultFeatureToggle`,
`ReadyGuardedFeatureToggle`) in front of `OpenFeatureEvaluationAdapter`. In practice:

- there is exactly one implementation of the port (OpenFeature), so it was an abstraction with a single user;
- the result metadata (reason, error code, message) was discarded by `DefaultFeatureToggle`, which returned only `result.value`;
- values made a double type round-trip (`T` -> `FeatureType`/`EvaluationRequest` -> `when` + unchecked cast -> `T`);
- the real extension point for new backends is OpenFeature's `FeatureProvider`, not a Tally-specific port;
- the port forced `core` to carry kotlin-result (ADR 0004) just to map one exception to the caller default.

## Decision
- Remove the port, its model types and both decorators from `core`.
- `openfeature` has one `internal class OpenFeatureAdapter(client, defaultContext, lifecycle) : FeatureToggle`
  (module root package, see ADR 0006). It returns the caller default when the runtime is not `READY`, merges the default and invocation contexts
  (invocation wins), uses the OpenFeature `*Details` methods, and returns the caller default on an error code, a missing value,
  reason `ERROR`, or an `OpenFeatureError` that escapes the SDK. Other exceptions propagate.
- `RuntimeLifecycle` moves to `openfeature` (module root package, `internal`); `RuntimeState` and `FeatureToggleRuntime` stay in `core`.
- Remove the kotlin-result dependency: `core` is "Kotlin stdlib only" again (ADR 0004 is superseded).
- `FeatureProviderException` stays in `core` as part of the exception hierarchy but no library code throws or catches it any more.

## Consequences
- Deviation from spec section 4 (which sketches an evaluation port in the application layer); `docs/specs/SPECS.md` is not edited.
- Fewer types and less indirection; no behaviour change for callers (same defaults, same `Long` exact conversion, same context merge).
- There is no non-OpenFeature backend and no "evaluation details" API (reason, error code) in `core`. Adding either requires a new ADR.
- New backends are added as OpenFeature `FeatureProvider`s through `FeatureProviderFactory` / `ManagedFeatureProvider`.
