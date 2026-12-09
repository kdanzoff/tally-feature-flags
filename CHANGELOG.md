# Changelog

All notable changes are documented here. The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and the
project uses [Semantic Versioning](https://semver.org/). Nothing has been published to Maven Central yet.

## [Unreleased] - heading to 1.0.0-rc1

### Added
- `FeatureToggleRuntime.health` (`RuntimeHealth.UP`, `DEGRADED`, `DOWN`): detects a runtime that is READY but serves only
  caller defaults after a failed initialization with `failFast = false`.
- Opt-in evaluation timeout: `FeatureToggleConfiguration.evaluation = EvaluationSettings(timeout)` / `tally.evaluation.timeout`.
  A slow evaluation returns the caller default; evaluations run on a bounded per-runtime pool (ADR 0009).
- Public API freeze with binary-compatibility-validator (`apiCheck` in `build`; dumps in `*/api/`), see `docs/api-review.md`.
- `SECURITY.md`, this changelog, ADR 0008 (Java 21 minimum) and ADR 0009.

### Changed
- **Breaking (pre-1.0):** `FeatureToggleConfiguration`, `InitializationSettings`, `EvaluationSettings`, `PostHogFeatureProviderConfiguration` and `GrowthBookFeatureProviderConfiguration` are no longer data classes: no `copy`/`componentN`, no constructor default arguments. Use `FeatureToggleConfiguration("name")`, `builder(...)` and `toBuilder()`; `initialization`/`evaluation` are read-only. New options can now be added compatibly.
- Java 21 or newer is required at runtime for every module, including the Spring Boot 3 integration (ADR 0008).

## Pre-1.0 milestones (tag-only, never released)

- **0.10.0** PostHog `cloud.region` / `self-hosted.url` settings (breaking in Boot 3/4), evaluation outcome enum in debug logs.
- **0.9.0** Logging through the SLF4J API (ADR 0007); `domain` renamed to `name`; flat package structure (ADR 0006).
- **0.8.0** Stabilisation: Boot 4 aligned with Boot 3, dependency vulnerability pass, V1 checklist.
- **0.7.0** Architecture and concurrency test suites, samples, documentation.
- **0.6.0** Spring Framework module, Spring Boot 3 and 4 auto-configuration and starters.
- **0.5.0** PostHog and GrowthBook providers, shared provider contract suite, runtime factory.
- **0.4.0** OpenFeature adapter, domain management, idempotent shutdown.
- **0.3.0** Core model and ports (`FeatureToggle`, `FeatureContext`, `FeatureValue`, lifecycle).
- **0.2.0** Feasibility POC and go decision (ADR 0001).
- **0.1.0** Project bootstrap, tooling and release pipeline.
