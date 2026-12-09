# ADR 0009 - Opt-in, bounded evaluation timeout

- Status: **Accepted** (issue #74)

## Context
PostHog evaluates remotely, so `FeatureToggle.isEnabled(...)` can block the calling thread on a network call, and the PostHog
SDK has no request-timeout setting. GrowthBook's `requestTimeout` only bounds the first fetch. On a request path this is a
latency and availability hazard and conflicts with "the caller default is authoritative on failure".

## Decision
- `FeatureToggleConfiguration.evaluation: EvaluationSettings(timeout: Duration? = null)`; Spring `tally.evaluation.timeout`.
- **Opt-in**: unset (default) evaluates on the caller's thread with no overhead, which is right for local evaluation
  (GrowthBook). When set, each evaluation runs on a worker of a per-runtime pool and the caller waits at most `timeout`.
- On timeout the worker is interrupted and the caller default is returned; failures are logged like other evaluation failures
  (error kinds `TIMEOUT`, `REJECTED`, `INTERRUPTED`, WARN once, then DEBUG).
- The pool is a **bulkhead**: at most 64 daemon threads, no queue. When all are busy (a hung provider that ignores
  interrupts) further evaluations are rejected immediately and return the caller default, so a caller is never blocked longer than
  the timeout and the runtime can never create unbounded threads. The pool is shut down when the runtime closes.

## Consequences
- With a timeout set, an evaluation costs one thread hand-off (microseconds); without it, nothing changes.
- A provider that ignores interrupts can keep up to 64 threads busy until its call returns; evaluations during that time
  return the default.
- Thread-bound provider state (e.g. thread locals) must not be assumed when a timeout is set.
- Not done: a default timeout (would add the hand-off for everybody), per-call timeouts, async API.
