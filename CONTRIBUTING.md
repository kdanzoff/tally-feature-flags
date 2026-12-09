# Contributing to Tally

Thanks for contributing. Humans and AI agents alike should read [`AGENTS.md`](AGENTS.md) for the architecture rules and definition of done, and [`docs/PLAN.md`](docs/PLAN.md) for the delivery plan and epic order.

## Branch model

| Branch | Purpose |
|---|---|
| `main` | Released code only. Every merge into `main` is a release and is tagged `vX.Y.Z`. |
| `develop` | Integration of finished epics. |
| `integration-<nn>-<slug>` | One per epic, branched from `develop` (e.g. `integration-02-core`). |
| `feat/...`, `fix/...`, `chore/...`, `docs/...` | Optional short-lived branches off an integration branch. |

Flow: issue branch or commits → `integration-*` → PR into `develop` when the epic is done → PR `develop` → `main` to release.

Versioning follows SemVer with **one epic = one minor version** (E1 = `0.1.0`, E2 = `0.2.0`, …). `1.0.0` marks the V1 Definition of Done. Fixes after a release are patch versions (e.g. `0.2.1`).

## Commit messages (Conventional Commits)

```
<type>(<scope>): <subject>

<optional body>

Refs #12   or   Closes #12
```

- **Types:** `feat`, `fix`, `docs`, `style`, `refactor`, `perf`, `test`, `build`, `ci`, `chore`, `revert`
- **Scopes:** `core`, `openfeature`, `growthbook`, `posthog`, `spring`, `boot3`, `boot4`, `samples`, `build`, `ci`, `docs`
- Subject is imperative, lowercase, with no trailing period.
- Breaking change: add `!` after the type/scope (e.g. `feat(core)!: ...`) and a `BREAKING CHANGE:` footer describing the migration.

Every commit subject in a pull request is checked by the `Commit lint` workflow.

## Pull requests

- Use the pull request template; link issues with `Closes #n`.
- Definition of done: compiles, tests added and passing, architecture checks passing, docs updated, no new dependency in `core`.
- Public API changes must be documented.
- The public API is frozen by [binary-compatibility-validator](https://github.com/Kotlin/binary-compatibility-validator): `./gradlew build` runs `apiCheck` and fails on any difference from the committed `*/api/*.api` dumps. For an intentional change run `./gradlew apiDump`, commit the updated dumps with the change and explain it in the PR (a removal or signature change is breaking: `feat(scope)!:` + `BREAKING CHANGE:` footer). New public API must be `public` explicitly (explicit API mode) and documented.

## Running the build

Requires JDK 21. The Gradle wrapper is included, so no local Gradle install is needed.

```
./gradlew build          # compile + test + checks
./gradlew test           # all unit tests
./gradlew :core:test     # tests for a single module
```

CI runs `./gradlew build --no-daemon` on pull requests to `develop` and `main`, and on pushes to `integration-*` branches.
