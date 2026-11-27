# ADR 0002 — Core API shape (E3)

- Status: **Accepted** (design decisions C1–C13 in `docs/design/e3-core.md`)
- Scope: module `core`, package `io.github.kdanzoff.tally.core`

## Decision 1 — `FeatureEvaluationOptions` is dropped (C1)

Spec §2.3 suggested `FeatureEvaluationOptions(defaultOnError: Boolean = false)`. It is **not** part of the core API (issue #28).

Reason: the caller-supplied default value is authoritative on any failed evaluation (spec §10). A separate `defaultOnError`
flag would either duplicate that rule or contradict it, and adds a parameter to every `FeatureToggle` method for no use case.
If per-call options are ever needed (e.g. evaluation details), they can be added later as a new method/overload without breaking callers.

## Decision 2 — Evaluation port and result shape (C7)

`FeatureEvaluation` (application/spi) has typed methods `evaluateBoolean/String/Int/Long/Double/Object(key, default, context)`
returning `EvaluationResult<T>(value, reason, errorCode?, errorMessage?)`.

- `EvaluationReason`: `RESOLVED`, `DEFAULTED`, `ERROR`.
- `EvaluationErrorCode`: `FLAG_NOT_FOUND`, `TYPE_MISMATCH`, `PARSE_ERROR`, `TARGETING_KEY_MISSING`, `PROVIDER_NOT_READY`, `GENERAL`.
- On failure the adapter puts the caller default into `value`; `FeatureEvaluationService` simply returns `result.value`.
- `errorMessage` must never contain context values.

Why a result object and not a bare value: the E2 feasibility work showed vendors report failures differently (e.g. PostHog reports a
transport failure as `FLAG_NOT_FOUND`). Adapters and their tests need the error code without leaking vendor or OpenFeature types into core.
An adapter may also throw `FeatureProviderException`; the service maps that to the caller default. Other exceptions propagate (no blanket catch).

## Other consequences

- `FeatureContext` validates and deep-copies attributes, rejects unsupported types by path (never value), and its `toString()` prints no attributes.
- `ObjectValue`/`ArrayValue` of `FeatureValue` are regular classes (not `data class`) so they can defensively copy their input; equality is by value.
- Evaluation outside `READY` returns caller defaults (`ReadyGuardedFeatureToggle`), because vendor SDKs keep evaluating after close (E2 finding).
- Architecture is enforced by ArchUnit tests in `core/src/test` (C13); `archunit-junit5` is a test-only dependency.

## Amendment (post-0.7.0) — naming

The evaluation interface `FeatureEvaluationPort` is renamed `FeatureEvaluation` and the package `application.port` becomes `application.spi` (maintainer preference: no `Port` suffix). Pure rename, no behaviour change; nothing was published to Central.
