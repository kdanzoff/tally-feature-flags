# AGENTS.md — Tally

Instructions for AI coding agents (Claude Code, Codex, etc.) working in this repository.

> **Start here: read `docs/STATUS.md`** (current epic, next action, blockers, gotchas). Update it in the same commit as your work.
Humans: see `README.md` and `docs/PLAN.md`. The authoritative spec is `docs/specs/SPECS.md`.

## Project

Kotlin/JVM library giving a unified API for feature-flag evaluation on top of
**OpenFeature Java**, with **GrowthBook** and **PostHog** providers and **Spring / Spring Boot 3 & 4** integration.
We never reimplement flag engines; we adapt them.

- Naming: project **Tally**; GitHub repo `kdanzoff/tally-feature-flags` (`kdanzoff/tally` is an unrelated repo — never touch it); Maven artifacts `tallyff-*`; packages `io.github.kdanzoff.tally`; config prefix `tally.*`
- Group: `io.github.kdanzoff` — base package: `io.github.kdanzoff.tally`
- Artifacts: `tallyff-core`, `tallyff-openfeature`, `tallyff-provider-growthbook`, `tallyff-provider-posthog`, `tallyff-spring`, `tallyff-spring-boot-{3,4}-{autoconfigure,starter}`
- Java/Kotlin toolchain 21, Gradle Kotlin DSL, version catalog `gradle/libs.versions.toml` (no dynamic versions; no JitPack, with ONE approved exception: the GrowthBook Java SDK, `compileOnly` + `exclusiveContent`, see `docs/adr/0001-feasibility.md`)
- Config property prefix: `tally.*` (the spec's `switchkit` is a leftover placeholder name)

## Architecture rules (non-negotiable)

Hexagonal with a **flat package structure** (ADR 0006). Dependencies point inward at **module level**; module boundaries,
enforced by ArchUnit, replace in-module layers.

Package layout: the public API sits in the module root package (`io.github.kdanzoff.tally.core`, `...openfeature`,
`...provider.posthog`, `...provider.growthbook`); extension contracts go in an `spi` sub-package (`core.spi`, `openfeature.spi`).
No `domain`, `application` or `configuration` layers or sub-packages; implementation classes are Kotlin `internal` in the root package.

Key types: `FeatureToggle` (primary port), `FeatureToggleRuntime` (lifecycle owner), `FeatureToggleConfiguration`, `FeatureKey`,
`FeatureContext`, `FeatureValue` (all `core`); `OpenFeatureToggleRuntimeFactory`, `OpenFeatureRuntime`, internal `OpenFeatureAdapter`
(`openfeature`); `FeatureProviderFactory`, `FeatureProviderConfiguration`, `ManagedFeatureProvider` (`core.spi`).

- `core`: Kotlin stdlib + SLF4J API only. No OpenFeature, vendor SDK, Spring, HTTP client or logging implementation.
- `openfeature`: core + OpenFeature Java SDK. Anti-corruption layer. Never merged into core.
- `provider-growthbook` / `provider-posthog`: core + openfeature + vendor SDK. They must not depend on each other.
- `spring*`: outermost layer. No Spring annotations in `core`, `openfeature` or provider modules.
- No `FeatureFlag` entity, no repositories, no domain events. No static mutable state. No global OpenFeature shutdown.
- One OpenFeature **domain per runtime instance**; never replace the default provider.
- Never `growthBook.setAttributes(...)` then `feature(...)` on a shared instance (see spec §8.1).
- The caller-supplied default value is authoritative on failed evaluation.
- Never log secrets or full user contexts. Logging is via the SLF4J API only (never a logging implementation in any main/published classpath); see `docs/adr/0007-logging.md`.

## Workflow

Work one epic at a time; do not implement beyond the epic/issue you were given.
Phase 0 (feasibility POC) is a **gate**: do not start core work until the go/no-go ADR is merged.
Do not invent vendor SDK APIs — verify against the real artifact/docs. Report compatibility problems; do not hide them.
Do not weaken tests to make the build pass.

### Branching

```
main                      released code only; every merge = a release (tag vX.Y.Z)
develop                   integration of finished epics
integration-<nn>-<slug>   one per epic, branched from develop (e.g. integration-02-core)
feat|fix|chore|docs/...   optional short-lived branches off an integration branch
```

Flow: issue branch/commits → `integration-*` → PR to `develop` (when the epic is done) → PR `develop` → `main` = release.
Semantic Versioning. **Each epic = one minor version**: E1 = `0.1.0`, E2 = `0.2.0`, … E7 = `0.7.0`; `1.0.0` = V1 Definition of Done.
Fixes after a release are patch versions (`0.2.1`).

### Commits — Conventional Commits

`<type>(<scope>): <subject>` — types: `feat fix docs style refactor perf test build ci chore revert`.
Scopes: `core openfeature growthbook posthog spring boot3 boot4 samples build ci docs`.
Imperative, lowercase subject, no trailing period. Reference issues: `Refs #12` / `Closes #12` in the footer.
Subagents never commit; the lead reviews then commits one commit per issue once the epic's sub-tasks are done.
When the epic is complete, push the `integration-*` branch and open the PR into `develop` (never merge it yourself).
Breaking change: `feat(core)!:` plus a `BREAKING CHANGE:` footer. Document any public API change.

### Model usage (project-wide rule)

Principle: **use the cheapest model (fewest tokens) that can do the job well. The more a task requires reasoning, the more capable the model.**

| Task type | Model |
|---|---|
| Mechanical, no reasoning: bulk file creation, renames, scripted API calls (issues/labels), formatting, boilerplate, copying templates, running builds and reporting output | **Haiku, medium effort** (lowest-cost tier) |
| Standard implementation from a clear plan: writing code/tests for a well-specified issue, mappers, config classes | **Sonnet** (base tier) |
| Deep reasoning: architecture, API shape, concurrency/isolation analysis, provider feasibility, security, reviews, resolving ambiguity | **Opus / the most capable model** |

A high-cost model is reserved for deep thinking: it **produces the plan** (design, steps, acceptance criteria, pitfalls) and then
**delegates implementation** to the lower-cost models above, then reviews the result. It does not write boilerplate itself.
When in doubt, start one tier lower and escalate only if the result is inadequate.

## Commands

```
./gradlew build            # compile + test + checks (run Gradle on JDK 21: JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64)
./gradlew test
./gradlew :core:test
```



## Definition of done for any issue

Compiles, tests added and passing, architecture checks passing, docs updated (including `docs/STATUS.md`), no new dependency in `core`.
