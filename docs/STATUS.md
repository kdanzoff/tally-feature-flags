# STATUS — read this first

Handoff file for any agent/model picking up the work. Keep it short and **update it in the same commit as the work**.
Tasks and acceptance criteria live in GitHub issues (`kdanzoff/tally-feature-flags`); this file only says where we are.

_Last updated: 2026-12-09 (after the 1.0.0-rc.1 release)_

## Where we are

- **Project: Tally.** GitHub repo `kdanzoff/tally-feature-flags` (public; `kdanzoff/tally` is unrelated, never touch it). Artifacts `io.github.kdanzoff:tallyff-*`, packages `io.github.kdanzoff.tally`, config prefix `tally.*`. Java 21 minimum (ADR 0008).
- **`1.0.0-rc.1` was released on 2026-12-09.** PR #83 (`develop` -> `main`, merge 93ddfa5) ran the `Release` workflow successfully: build, upload to Central with `publishToMavenCentral`, tag `v1.0.0-rc.1`, GitHub pre-release. The old tag-only `v0.x` milestones were deleted (remote and local). `main` holds only released code; `develop` carries `gradle.properties` `version=1.0.0-rc.1` until the next-snapshot step below.
- **NEXT ACTIONS (in order), for the next agent:**
  1. **Maintainer publishes the Central deployment by hand** (https://central.sonatype.com/publishing/deployments, press Publish once VALIDATED). Ask whether that is done; only the maintainer has the Portal login. If validation failed, get the message and fix the cause (signing, POM, namespace).
  2. **Verify resolution:** wait for https://repo1.maven.org/maven2/io/github/kdanzoff/tallyff-core/1.0.0-rc.1/ to exist (sync can lag minutes), then resolve `tallyff-openfeature:1.0.0-rc.1` and `tallyff-provider-posthog:1.0.0-rc.1` from a clean scratch Gradle project (Maven Central only; GrowthBook still needs JitPack, ADR 0001) and run a smoke evaluation. Record the result here and in `docs/v1-checklist.md` item 13 (currently the last unmet item).
  3. **Start the next snapshot:** on a clean `develop`, `scripts/next-snapshot.sh 1.0.0` (creates `chore(release): start 1.0.0-SNAPSHOT`), push `develop`. Do not edit `version=` by hand.
  4. **rc feedback -> 1.0.0:** collect feedback, fix as patch-level changes on a `fix/...` or `integration-10-*` branch off `develop` (PR into `develop`), then `scripts/prepare-release.sh 1.0.0` and PR `develop` -> `main`, same flow as the rc. Candidates not done yet: Spring Boot `FailureAnalyzer`, an Actuator `HealthIndicator` on `FeatureToggleRuntime.health`, GrowthBook wiring test inside the Boot modules, compiled doc snippets, Dokka javadoc (jars are manifest-only), written report of the manual live smoke test of PostHog/GrowthBook (done by the maintainer, #73, not documented), automated live tests. #58 (V1 verification and release) stays open until 1.0.0.
  5. Any API change must update the dumps (`./gradlew apiDump`) and be called out in `CHANGELOG.md` (the API is frozen by `apiCheck`, see `docs/api-review.md`).
- **What rc.1 contains (merged via #80, #81, #82):** `FeatureToggleRuntime.health` (UP/DEGRADED/DOWN), opt-in `evaluation.timeout` (ADR 0009; bounded 64-thread bulkhead), binary-compatibility-validator, configuration types as final classes with builders (no data classes; `FeatureToggleConfiguration("name")`, `builder(...)`, `toBuilder()`), SECURITY.md, CHANGELOG.md, pre-release version support in `scripts/prepare-release.sh`/`release.yml`, comma-separated scopes allowed in commit lint, manual Central release (ADR-less, see `docs/RELEASING.md`).
- Usage: `OpenFeatureToggleRuntimeFactory.builder().register(PostHogFeatureProviderFactory()).build().create(FeatureToggleConfiguration("main"), PostHogFeatureProviderConfiguration("phc_..."))` then `runtime.initialize()`; GrowthBook users add JitPack + `com.github.growthbook.growthbook-sdk-java:lib:0.13.0` themselves (compileOnly, ADR 0001).
- Design docs: `docs/design/e3-core.md` to `e7-quality.md`; ADRs 0001 to 0009 in `docs/adr/`. Guides in `docs/guide/`.
- Accepted limits: one `domain -> NoOp` entry per closed runtime (ADR 0003); GrowthBook `requestTimeout` only bounds the initial fetch; PostHog has no request timeout (use `evaluation.timeout`); only the GrowthBook SDK is checksum-verified (`gradle/verification-metadata.xml`); CI provider tests use mock servers; javadoc jars are manifest-only.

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

- Publish the `1.0.0-rc.1` deployment in the Central Portal (see NEXT ACTIONS). Namespace `io.github.kdanzoff` works (shared with the `tgauth4j` project, same account and GPG key).
- Decide when to cut `1.0.0` after rc feedback.
- Optional: put `release` behind a GitHub environment with required reviewers (the workflow already names environment `release`; secrets are repository-level today).

## Release mechanics (as built)

- Flow: `scripts/prepare-release.sh X.Y.Z[-rc.N]` on clean `develop` -> push -> PR `develop` -> `main` (commit lint + release dry run + CI must pass) -> merge -> `release.yml` -> manual Publish in the Central Portal -> `scripts/next-snapshot.sh`. Details and troubleshooting: `docs/RELEASING.md`.
- Repository secrets (names only; values are write-only): `MAVEN_CENTRAL_USERNAME`, `MAVEN_CENTRAL_PASSWORD`, `SIGNING_KEY`, `SIGNING_PASSWORD` (same four as `tgauth4j`). Never generate a new Central token: it invalidates the one `tgauth4j` uses.
- `release.yml` refuses SNAPSHOT versions and existing tags, and creates the tag and GitHub Release after the upload (before the manual Publish): if a deployment is dropped, delete that tag and release and bump the version.
- Workflows are enabled again (CI on pushes to `develop`; commit lint and release dry run on PRs into `main`). Commit subjects may use comma-separated scopes (`feat(boot3,boot4): ...`).
- GitHub closes `Closes #n` only when a PR reaches the default branch (`main`), so issues merged into `develop` must be closed by hand.

## Environment gotchas

- `gh` CLI is not installed: use the GitHub REST API with `curl`/Python (the Claude Code auto-mode classifier may deny pushes/merges that the maintainer has not approved in that turn: ask, do not work around). Token is in `~/.gh-token` (path outside the repo). **Never write it to a file, a git remote URL or logs**; for git push use `git -c http.extraheader="Authorization: Basic <base64 user:token>"` built in memory.
- No system Gradle; the wrapper is generated from a downloaded, checksum-verified distribution (in the session scratchpad, not in the repo).
- Machine JDK is 25; project toolchain is 21. Pinned: Gradle 9.9.2, Kotlin 2.4.21, JUnit 5.14.4, detekt 1.23.8, ktlint-gradle 14.2.0 (plugin resolution also uses the Gradle plugin portal).
- Artifact ids: project names are `core`, `openfeature`...; the `tally-` prefix is applied by `tally.publish-conventions`.
- Spec says `switchkit` for config prefix: we use `tally`.
