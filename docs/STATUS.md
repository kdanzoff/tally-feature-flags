# STATUS — read this first

Handoff file for any agent/model picking up the work. Keep it short and **update it in the same commit as the work**.
Tasks and acceptance criteria live in GitHub issues (`kdanzoff/togglebox`); this file only says where we are.

_Last updated: 2026-11-26_

## Where we are

- **Current epic:** E1 — Project bootstrap, tooling & release pipeline → release `0.1.0` (issue #1)
- **Branch:** `integration-01-bootstrap` (from `develop`)
- **Next action:** E1 PR `integration-01-bootstrap` → `develop` is open; after maintainer review/merge and the secrets setup, run `scripts/prepare-release.sh 0.1.0` on `develop`, PR `develop` → `main` (= release 0.1.0), then `scripts/next-snapshot.sh 0.2.0` and start E2 (POC gate, `integration-02-poc`).

## Epic E1 progress

| Issue | Task | State |
|---|---|---|
| #8 | Gradle multi-module skeleton | done (`./gradlew build` green) |
| #9 | Wrapper (Gradle 9.9.2, sha256 pinned) + version catalog | done |
| #10 | Convention plugin (`build-logic`) | done |
| #11 | ktlint + detekt | done |
| #12 | CI build workflow | done (committed) |
| #13 | CONTRIBUTING, PR template, commit lint | done (committed) |
| #14 | Dependabot | done (committed) |
| #15 | Maven Publish + POM (vanniktech plugin 0.37.0, Apache-2.0) | done |
| #16 | GPG signing + Central Portal | done in code; **maintainer must verify namespace, create token + GPG key + `release` env secrets** (docs/RELEASING.md) |
| #17 | Release workflow develop→main | done (not yet exercised on GitHub) |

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

GitHub Actions credits are exhausted, so **all workflows are disabled** (Actions tab → workflow → Disable, or API `PUT /repos/kdanzoff/togglebox/actions/workflows/{id}/disable`).
Triggers were reduced: `ci.yml` runs on push to `develop` (i.e. when an epic is merged) + manual; `commit-lint` and `release-dry-run` only on PRs into `main`; `release.yml` on push to `main`.
Until re-enabled, verify locally with `./gradlew build --no-daemon` before merging. **When credits are available: re-enable the workflows** (and consider making the repo public, where runners are free).

## Environment gotchas

- `gh` CLI is not installed: use the GitHub REST API with `curl`/Python. Token is in `~/.gh-token` (path outside the repo). **Never write it to a file, a git remote URL or logs**; for git push use `git -c http.extraheader="Authorization: Basic <base64 user:token>"` built in memory.
- No system Gradle; the wrapper is generated from a downloaded, checksum-verified distribution (in the session scratchpad, not in the repo).
- Machine JDK is 25; project toolchain is 21. Pinned: Gradle 9.9.2, Kotlin 2.4.21, JUnit 5.14.4, detekt 1.23.8, ktlint-gradle 14.2.0 (plugin resolution also uses the Gradle plugin portal).
- Artifact ids: project names are `core`, `openfeature`...; the `togglebox-` prefix is applied by `togglebox.publish-conventions`.
- Spec says `switchkit` for config prefix: we use `togglebox`.
