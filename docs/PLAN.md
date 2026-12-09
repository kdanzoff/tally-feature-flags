# Tally — Understanding & Delivery Plan

Source: `docs/specs/SPECS.md` (written with ChatGPT/Codex in mind; adapted here).

## 1. What the spec asks for

A Kotlin/JVM library (Java 21+, Maven Central) exposing **one feature-flag API** (`FeatureToggle`) whatever the backend:

- **Core** — pure Kotlin: `FeatureKey`, `FeatureContext`, `FeatureValue`, `FeatureToggle`, ports, application service, exceptions, runtime lifecycle. Zero SDK/framework dependency.
- **OpenFeature adapter** — anti-corruption layer translating Core ↔ OpenFeature Java; one OpenFeature *domain* per runtime so several runtimes coexist in one JVM.
- **Providers** — PostHog (official OpenFeature Java provider) and GrowthBook (OpenFeature-Java compatibility *unproven*). Exactly one provider per runtime.
- **Spring / Boot 3 / Boot 4** — lifecycle + auto-configuration, separate modules per Boot generation, starters that do not drag both SDKs.
- **Quality** — ArchUnit rules, contract tests shared by both providers, concurrency/no-leak tests, samples, docs.
- **Publication** — Maven Central via Central Publisher Portal, GPG, GitHub Actions, SemVer.

Key risk: **GrowthBook**. Its SDK is stateful (`setAttributes` then `feature`), the new official OpenFeature provider targets OpenFeature *Kotlin*, and the old Java provider may be unmaintained. Phase 0 is a hard gate: if per-invocation isolation under concurrency cannot be proven, stop and present alternatives.

## 2. Decisions & deviations from the spec

| # | Decision |
|---|---|
| D1 | Group `io.github.kdanzoff`, base package `io.github.kdanzoff.tally`, artifacts prefixed `tally-`. |
| D2 | Config prefix is `tally.*` (spec's `switchkit` is a placeholder name). |
| D3 | Spec §2.3 `FeatureEvaluationOptions.defaultOnError` overlaps §10 "caller default is authoritative". To be resolved in the Core epic; default position: drop it unless a real use case appears (spec: "no unnecessary abstractions"). |
| D4 | The spec lists publication last; the release pipeline is part of E1 since every `develop → main` merge is a release. |
| D5 | Spec §19 "wait for validation between phases" is honoured at epic boundaries (PR `integration-* → develop`). |

## 3. Git & release workflow

`main` (released, tagged) ← `develop` ← `integration-<nn>-<slug>` (one per epic). Conventional Commits. See `AGENTS.md`.

## 4. Epics, ordered

| Epic | Name | Release | Spec phase |
|---|---|---|---|
| E1 | Project bootstrap, tooling & release pipeline | 0.1.0 | 6 (pipeline) |
| E2 | Feasibility POC (**gate**) | 0.2.0 | 0 |
| E3 | Domain & Core | 0.3.0 | 1 |
| E4 | OpenFeature adapter | 0.4.0 | 2 |
| E5 | Providers & composition | 0.5.0 | 3 |
| E6 | Spring & Spring Boot 3/4 | 0.6.0 | 4 |
| E7 | Quality, samples & docs | 0.7.0 | 5 |
| — | V1 stabilisation (Definition of Done) | 0.8.0 (checklist, tag only) → 1.0.0 (real release) | 20 |

Rule: **one epic = one minor version**; merging `develop` into `main` after an epic is a release. Post-release fixes are patches.
E1 includes the Maven Central/GPG/release workflow so every later epic can ship. E2 de-risks everything: if GrowthBook fails the gate, E5 ships PostHog only and the GrowthBook tasks move to a later milestone.

Task-level breakdown lives in GitHub issues (one epic issue per epic with a checklist, tasks labelled `epic:Ex`, grouped by milestone).
