# AGENTS.md — Togglebox

Instructions for AI coding agents (Claude Code, Codex, etc.) working in this repository.
Humans: see `README.md` and `docs/PLAN.md`. The authoritative spec is `docs/specs/SPECS.md`.

## Project

Kotlin/JVM library giving a unified API for feature-flag evaluation on top of
**OpenFeature Java**, with **GrowthBook** and **PostHog** providers and **Spring / Spring Boot 3 & 4** integration.
We never reimplement flag engines; we adapt them.

- Group: `io.github.kdanzoff` — base package: `io.github.kdanzoff.togglebox`
- Artifacts: `togglebox-core`, `togglebox-openfeature`, `togglebox-provider-growthbook`, `togglebox-provider-posthog`, `togglebox-spring`, `togglebox-spring-boot-{3,4}-{autoconfigure,starter}`
- Java/Kotlin toolchain 21, Gradle Kotlin DSL, version catalog `gradle/libs.versions.toml` (no dynamic versions, no JitPack)
- Config property prefix: `togglebox.*` (the spec's `switchkit` is a leftover placeholder name)

## Architecture rules (non-negotiable)

Pragmatic DDD + Hexagonal. Dependencies point inward.

- `core`: Kotlin stdlib only. No OpenFeature, vendor SDK, Spring, HTTP client or logging implementation.
- `openfeature`: core + OpenFeature Java SDK. Anti-corruption layer. Never merged into core.
- `provider-growthbook` / `provider-posthog`: core + openfeature + vendor SDK. They must not depend on each other.
- `spring*`: outermost layer. No Spring annotations in core, application code or provider modules.
- No `FeatureFlag` entity, no repositories, no domain events. No static mutable state. No global OpenFeature shutdown.
- One OpenFeature **domain per runtime instance**; never replace the default provider.
- Never `growthBook.setAttributes(...)` then `feature(...)` on a shared instance (see spec §8.1).
- The caller-supplied default value is authoritative on failed evaluation.
- Never log secrets or full user contexts.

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
First release: `0.1.0`. Semantic Versioning.

### Commits — Conventional Commits

`<type>(<scope>): <subject>` — types: `feat fix docs style refactor perf test build ci chore revert`.
Scopes: `core openfeature growthbook posthog spring boot3 boot4 samples build ci docs`.
Imperative, lowercase subject, no trailing period. Reference issues: `Refs #12` / `Closes #12` in the footer.
Breaking change: `feat(core)!:` plus a `BREAKING CHANGE:` footer. Document any public API change.

### Model usage (project-wide rule)

Purely mechanical tasks that need no reasoning (bulk file creation, renames, scripted API calls such as
creating issues/labels, formatting, boilerplate scaffolding, copying templates) are delegated to a
**Haiku subagent at medium effort**. Design, API shape, concurrency, provider analysis and review stay on the main model.

## Commands

```
./gradlew build            # compile + test + checks
./gradlew test
./gradlew :core:test
```

(The wrapper is added in epic 0.)

## Definition of done for any issue

Compiles, tests added and passing, architecture checks passing, docs updated, no new dependency in `core`.
