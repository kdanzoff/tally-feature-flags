# STATUS — read this first

Handoff file for any agent/model picking up the work. Keep it short and **update it in the same commit as the work**.
Tasks and acceptance criteria live in GitHub issues (`kdanzoff/tally-feature-flags`); this file only says where we are.

_Last updated: 2026-12-09_

## Where we are

- **Project: Tally.** GitHub repo `kdanzoff/tally-feature-flags` (`kdanzoff/tally` is unrelated, never touch it). Artifacts `io.github.kdanzoff:tallyff-*`, packages `io.github.kdanzoff.tally`, config prefix `tally.*`. Java 21 minimum (ADR 0008).
- **Tags:** `v0.1.0` to `v0.10.0` are tag-only milestones on `develop` (nothing published; `gradle.properties` is still `0.1.0-SNAPSHOT`). They must be re-created on release commits before a real release (`docs/RELEASING.md`). Epics E1 to E8 are done; issues #1 to #57 are closed.
- **Current work: 1.0.0-rc1 hardening**, branch `integration-09-rc1` (from `develop`, PR to `develop` when complete; the maintainer merges). Done there: #76 Java 21 docs + ADR 0008, #75 `FeatureToggleRuntime.health`, #74 opt-in evaluation timeout (ADR 0009), #72 API freeze (apiCheck, `docs/api-review.md`), #77 SECURITY.md/CHANGELOG/README/STATUS refresh. #73 live smoke test was done manually by the maintainer.
- **Open for rc1: #78** release pipeline readiness (publishToMavenLocal inspection incl. javadoc jars, Central namespace #16, GPG, public repo, re-enable CI, pre-release version handling in `scripts/prepare-release.sh`/`release.yml`). Then #58 (V1 verification and release).
- **Open decision (maintainer):** convert public configuration data classes to plain classes before the freeze (`docs/api-review.md` finding 1).
- Usage: `OpenFeatureToggleRuntimeFactory.builder().register(PostHogFeatureProviderFactory()).build().create(FeatureToggleConfiguration(...), PostHogFeatureProviderConfiguration(...))` then `runtime.initialize()`; GrowthBook users add JitPack + `com.github.growthbook.growthbook-sdk-java:lib:0.13.0` themselves (compileOnly, ADR 0001).
- Design docs: `docs/design/e3-core.md` to `e7-quality.md`; ADRs 0001 to 0009 in `docs/adr/`. Guides in `docs/guide/`.
- Accepted limits: one `domain -> NoOp` entry per closed runtime (ADR 0003); GrowthBook `requestTimeout` only bounds the initial fetch; PostHog has no request timeout (use `evaluation.timeout`); only the GrowthBook SDK is checksum-verified (`gradle/verification-metadata.xml`); CI providers tests use mock servers. Not done: Spring Boot `FailureAnalyzer`, GrowthBook wiring test inside the Boot modules, Actuator health indicator.

## GATE result

**GO with conditions** (ADR 0001). GrowthBook safe via `GrowthBookClient.evalFeature(..., UserContext)`. Maintainer approved a narrow JitPack exception: GrowthBook Java SDK only, `compileOnly` + `exclusiveContent`, users add JitPack themselves; ask upstream to publish on Central.

## E2 findings that impact later epics

- Run Gradle on **JDK 21** (`JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64`): detekt 1.23.8 cannot parse JDK 25's version string (hits as soon as a module has Kotlin sources).
- PostHog provider `posthog-server-openfeature:0.1.3` shutdown does NOT close the PostHog client; Tally must close it. Numbers are only readable from variant keys; payload must be object/array.
- OpenFeature Java 1.23.0: no per-domain unbind; `OpenFeatureAPI.createIsolated()` exists but is experimental → E4 decision.
- Override `FeatureProvider.initialize(ctx, domain)`, not the deprecated `initialize(ctx)` (warnings-as-errors).
- GrowthBook numbers arrive as `Double` (erased); provider converts. Init has no timeout option (use `initializeAsync().get(timeout)`).

Epics: E1 0.1.0 · E2 POC gate 0.2.0 · E3 Core 0.3.0 · E4 OpenFeature 0.4.0 · E5 Providers 0.5.0 · E6 Spring 0.6.0 · E7 Quality/docs 0.7.0 · 1.0.0 = V1 DoD. See `docs/PLAN.md`.

## Working agreements (from the maintainer)

- One epic = one minor version. Sub-tasks of an epic are **committed when the epic's sub-tasks are done** (one Conventional Commit per issue, `Refs/Closes #N`); when the epic is complete, **open the PR** `integration-NN-slug` → `develop`. `develop` → `main` = release.
- Subagents never run git commit; the lead reviews and commits.
- Model tiers: cheapest model for mechanical work, Sonnet for implementation from a plan, top model only for design/review (see `AGENTS.md`).

## Open decisions / blockers for the maintainer

- License chosen: Apache-2.0 (done).
- **Central Portal namespace** `io.github.kdanzoff` must be verified manually (#16).
- Repo is **private**; make it public before the first Central release if desired.
- Spec §2.3 `FeatureEvaluationOptions.defaultOnError` — decide in E3.
- GrowthBook feasibility is a hard gate in E2; if it fails E5 ships PostHog only.

## Tags vs releases

`v0.1.0` is a **tag only** on the E1 merge commit in `develop` (5efacb0; version there is still `0.1.0-SNAPSHOT`). Nothing is published to Maven Central yet.
The maintainer will say when to do a real release. At that point the tag must be **deleted and recreated** on the release commit first (`git tag -d v0.1.0 && git push origin :refs/tags/v0.1.0`), because `release.yml` refuses to run when the tag already exists. Do not release or tag further epics without the maintainer's go.

## CI / GitHub Actions policy (temporary)

GitHub Actions credits are exhausted, so **all workflows are disabled** (Actions tab → workflow → Disable, or API `PUT /repos/kdanzoff/tally-feature-flags/actions/workflows/{id}/disable`).
Triggers were reduced: `ci.yml` runs on push to `develop` (i.e. when an epic is merged) + manual; `commit-lint` and `release-dry-run` only on PRs into `main`; `release.yml` on push to `main`.
Until re-enabled, verify locally with `./gradlew build --no-daemon` before merging. **When credits are available: re-enable the workflows** (and consider making the repo public, where runners are free).

## Environment gotchas

- `gh` CLI is not installed: use the GitHub REST API with `curl`/Python. Token is in `~/.gh-token` (path outside the repo). **Never write it to a file, a git remote URL or logs**; for git push use `git -c http.extraheader="Authorization: Basic <base64 user:token>"` built in memory.
- No system Gradle; the wrapper is generated from a downloaded, checksum-verified distribution (in the session scratchpad, not in the repo).
- Machine JDK is 25; project toolchain is 21. Pinned: Gradle 9.9.2, Kotlin 2.4.21, JUnit 5.14.4, detekt 1.23.8, ktlint-gradle 14.2.0 (plugin resolution also uses the Gradle plugin portal).
- Artifact ids: project names are `core`, `openfeature`...; the `tally-` prefix is applied by `tally.publish-conventions`.
- Spec says `switchkit` for config prefix: we use `tally`.
