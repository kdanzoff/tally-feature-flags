# ADR 0007 - Logging through the SLF4J API

- Status: **Accepted** (maintainer decision)
- Amends: the earlier statements "Tally itself never logs" ([ADR 0003](0003-openfeature-domains.md), `docs/guide/security.md`,
  `docs/security-review.md`) and "`core`: Kotlin stdlib only" ([ADR 0004](0004-kotlin-result-in-core.md), AGENTS.md,
  `docs/guide/architecture.md`).

## Context
Running the PostHog sample with a rejected project key (HTTP 401) printed nothing: the library swallows provider problems
by contract (the caller default is authoritative) and the PostHog SDK reports a transport or auth failure as an OpenFeature
`FLAG_NOT_FOUND`. Users could not tell "flag missing" from "PostHog rejects my key". The PostHog SDK's own logger is a no-op and
`PostHogConfig` offers no hook for it (see the providers guide), so the library has to explain what it sees itself.

## Decision
- All library modules (`core`, `openfeature`, `provider-posthog`, `provider-growthbook`) log through the **SLF4J API only**
  (`implementation(libs.slf4j.api)`, not `api`). No module ever puts a logging implementation (Logback, Log4j, slf4j-simple,
  jul bridge) on a main or published classpath; the application brings one. Samples without a framework of their own use
  `slf4j-simple` as `runtimeOnly`; Spring Boot applications already have Logback.
- Loggers are obtained per class (`LoggerFactory.getLogger(X::class.java)`), so the logger name is the class FQN under
  `io.github.kdanzoff.tally`. No static mutable state, no global state.
- Levels: DEBUG traces each lifecycle step and each evaluation (flag key, runtime name, outcome; guarded by `isDebugEnabled`);
  INFO milestones (runtime ready/closed, client created); WARN degraded situations (evaluation failed, closing raised errors);
  ERROR initialization failures, also with `failFast = false`.
- **Evaluation failures are deduplicated**: the first failure with a given error code since the last successful evaluation is
  logged at WARN (flag key, OpenFeature error code, the provider's error message, and the throwable if one escaped); repeats at
  DEBUG. An evaluation requested while the runtime is not READY is DEBUG only (documented behaviour). Limitation: when
  failing and succeeding evaluations alternate, every new failure after a success is a WARN again.
- Evaluation still never throws for provider problems and the caller default stays authoritative; logging does not change that,
  and no log-and-throw duplicates are emitted (an exception that is thrown is not also logged at ERROR, except that a
  failed initialization is logged once by the runtime because it may be swallowed with `failFast = false`).

## Never logged
Project API keys, client keys, decryption keys, authorization values, `FeatureContext` attributes, targeting keys (user ids),
the `toString()` of a context, flag values. Flag keys, error codes, runtime names, provider ids, hosts and timeouts are fine.
Provider-supplied error messages are allowed in logs (never in exception messages).

## Enforcement
Tests capture the log events (test-only Logback `ListAppender`, in the `openfeature` test fixtures) and assert the WARN-then-DEBUG
dedup, the ERROR with throwable on initialization failure, and that a secret-looking key, targeting key and attribute value never
appear in any message, argument or throwable. ArchUnit: `core`, `openfeature` and the providers may depend on `org.slf4j..` and
on no logging implementation; `quality-tests` also scans the published modules' build scripts for logging implementations
(with a negative fixture).

## Consequences
- `core` is "Kotlin stdlib + SLF4J API". Its logs are few (configuration built/rejected at DEBUG) because it has little runtime behaviour.
- Users see the reason for degraded evaluations without changing any code; the logger name prefix
  `io.github.kdanzoff.tally` controls everything.
