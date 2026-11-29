# STATUS — read this first

Handoff file for any agent/model picking up the work. Keep it short and **update it in the same commit as the work**.
Tasks and acceptance criteria live in GitHub issues (`kdanzoff/tally-feature-flags`); this file only says where we are.

_Last updated: 2026-11-29_

## Where we are

- **Project name: Tally.** GitHub repo `kdanzoff/tally-feature-flags` (renamed from togglebox; `kdanzoff/tally` is an unrelated repo, never touch it). Maven artifacts `io.github.kdanzoff:tallyff-*`, packages `io.github.kdanzoff.tally`, config prefix `tally.*`. Local working dir is still `/data/teebo/Projects/Togglebox`.
- **Done & merged:** E1 (v0.1.0), E2 (v0.2.0), E3 core (v0.3.0), rename (v0.3.1). All tags are tag-only (no Central release; maintainer says when).
- **Current epic:** E5 — Providers & composition → `0.5.0` (issue #5), branch `integration-05-providers`; implemented (core 42, openfeature 66, provider-posthog 36, provider-growthbook 41 tests green on JDK 21), PR open for maintainer review. Do not merge/tag without the maintainer's go. Merged tags so far: v0.1.0–v0.4.0 (+v0.3.1), all tag-only.
- **E6 done and tagged `v0.6.0`** (tag only): module `spring`, Boot 3.5.16 / 4.2.0 autoconfigure + POM-only starters (no provider pulled), `tally.*` properties. Not done: `FailureAnalyzer`, real GrowthBook wiring test in Boot modules, Actuator.
- **Refactor (post-0.8.0, uncommitted on `develop`):** ADR 0005 removed the internal evaluation port and the decorators from `core` and the kotlin-result dependency; the single internal `OpenFeatureAdapter` (module `openfeature`) replaces `DefaultFeatureToggle`, `ReadyGuardedFeatureToggle` and `OpenFeatureEvaluationAdapter`; `RuntimeLifecycle` moved to `openfeature`. `core` is "Kotlin stdlib only" again. **Flat packages (ADR 0006, same uncommitted refactor):** public API in the module root package, `spi` sub-packages for extension contracts, ArchUnit rules at module level; renames: `FeatureToggle`/`FeatureToggleRuntime` (core, property `runtime.featureToggle`), `FeatureToggleConfiguration`, `OpenFeatureToggleRuntimeFactory`, `FeatureProviderConfiguration`, `OpenFeatureRuntime`, `OpenFeatureAdapter`, `PostHog*/GrowthBook*FeatureProvider*`.
- **Logging (uncommitted, ADR 0007):** all library modules log via the SLF4J API only (`slf4j-api` 2.0.20 as `implementation`; test-only Logback 1.5.38 in the `openfeature` test fixtures and module tests; samples `kotlin-standalone` and `spring-framework` get `slf4j-simple` as `runtimeOnly`). Evaluation failures: WARN once per error code then DEBUG; secrets/targeting keys/attributes never logged (tests). PostHog SDK has no logger hook (no-op logger), so 401s surface only through our adapter WARN. Guide: `docs/guide/usage.md` (Troubleshooting).
- **Rename (uncommitted):** `FeatureToggleConfiguration.domain` -> `name` (Spring `tally.domain` -> `tally.name`); `OpenFeatureRuntime.domain` -> `openFeatureDomain`. "domain" now only means the OpenFeature domain `"<name>#<UUID>"`.
- **0.8.0 stabilisation (#58) implemented** (branch `integration-08-stabilisation`, PR open → `develop`; tag-only `v0.8.0` after the maintainer's merge): Boot 4 aligned with Boot 3 (nullable `initialization.timeout`, `context.attributes` as `Map<String, Any>` with YAML lists restored, same beans/messages), OSV scan (Guava test dependency bumped to 33.8.0-jre; everything else clean), V1 checklist in `docs/v1-checklist.md` (only the Maven Central release is ❌). **Next:** real release only on the maintainer's go (see `docs/RELEASING.md` and the checklist's 'Other gates'): API freeze (apiDump), re-run CVE scan, re-enable CI, public repo, Central namespace/GPG, re-create tags on release commits → `1.0.0`.
- **Epic after E5:** E6 — Spring & Spring Boot 3/4 → `0.6.0` (issue #6), branch `integration-06-spring` from `develop` after E5 is merged. Design docs: `docs/design/e3-core.md`, `e4-openfeature.md`, `e5-providers.md`; ADRs 0001–0003.
- Usage today: `OpenFeatureToggleRuntimeFactory.builder().register(PostHogFeatureProviderFactory()).build().create(FeatureToggleConfiguration(...), PostHogFeatureProviderConfiguration(...))` then `runtime.initialize()`; GrowthBook users must add JitPack + `com.github.growthbook.growthbook-sdk-java:lib:0.13.0` themselves (compileOnly, ADR 0001).
- Throwaway `poc/` modules were removed in E5 (code at tag `v0.2.0`; evidence in `docs/poc/`).
- Accepted limits: one `domain -> NoOp` entry per closed runtime (ADR 0003); GrowthBook `requestTimeout` only bounds the initial fetch; PostHog has no request timeout setting; only the GrowthBook SDK is checksum-verified (`gradle/verification-metadata.xml`); providers tested only against mock servers.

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
