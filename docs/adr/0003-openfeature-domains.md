# ADR 0003 — OpenFeature domain strategy (E4)

- Status: **Accepted** (design decisions O1–O9 in `docs/design/e4-openfeature.md`)
- Scope: module `openfeature`, package `io.github.kdanzoff.tally.openfeature`
- Verified against `dev.openfeature:sdk:1.23.0` (javap of the jar, real tests in `openfeature/src/test`).

## Context

OpenFeature Java exposes a process-wide `OpenFeatureAPI.getInstance()` singleton (providers per domain, default provider,
global context, hooks). Several Tally runtimes can live in one JVM next to other OpenFeature users, so a runtime must neither
disturb nor shut down anything it does not own (spec 7.1).

## Decision 1 — one unique domain per runtime on the global API

Each `OpenFeatureRuntime` binds its provider to the domain `"<configured domain>#<random UUID>"` on the injected
`OpenFeatureAPI` (default `getInstance()`). The default provider and the global evaluation context are never set;
`OpenFeatureAPI.shutdown()` is never called (it shuts down every provider in the JVM). The domain is an instance field,
so there is no static registry or other static mutable state.

## Decision 2 — `OpenFeatureAPI.createIsolated()` is not used

It exists and is public in 1.23.0 but is documented as experimental / subject to change. It is used only in tests. Revisit
once it is stable: it would remove the leftover entry described below.

## Decision 3 — releasing a domain

1.23.0 has no per-domain unbind. On close (and after a failed or timed-out initialization) the runtime
1. binds a fresh `NoOpProvider` to its own domain with `setProviderAndWait`; the SDK then shuts down the previous provider
   of that domain, which affects only this runtime because no other domain uses it, and
2. closes the `OpenFeatureManagedProvider`, because OpenFeature's `shutdown()` does not release vendor clients (PostHog's
   provider does not close its client).

A tiny `domain -> NoOpProvider` entry stays in the SDK for the life of the JVM. This is an accepted, bounded leak (one small
object per runtime ever created). Release runs exactly once per runtime; errors are collected and rethrown as one
`FeatureToggleException` with suppressed causes only after everything was released.

## Decision 4 — context

The Tally context is passed only as the OpenFeature invocation context (highest precedence). Client and global contexts stay
empty; a test proves invocation values override client and global values. No `ThreadLocal`.

## Consequences

- `dev.openfeature:sdk` is an `api` dependency of `tallyff-openfeature` because `OpenFeatureManagedProvider`,
  `OpenFeatureRuntime` exposes OpenFeature types (documented exception to spec 13.3).
- Consumers pull `slf4j-api` transitively through the SDK; Tally logs through the SLF4J API only ([ADR 0007](0007-logging.md)).
- Initialization runs `setProviderAndWait` on a short-lived daemon thread bounded by `initialization.timeout`; on timeout the
  thread is interrupted and the provider released. A provider whose `initialize` ignores interruption may keep its thread busy.
