# Releasing

Each epic is one minor version (E1 = `0.1.0`, E2 = `0.2.0`, ...). `develop` carries `X.Y.0-SNAPSHOT`; every merge into `main` is a release.

## Flow

1. Epic done: open a PR `integration-NN-slug` -> `develop` and merge it.
2. On a clean, up-to-date `develop`: `scripts/prepare-release.sh X.Y.0`. It validates SemVer and the tree, sets `version=X.Y.0` in `gradle.properties` and creates the commit `chore(release): X.Y.0`. It does not push.
3. `git push origin develop`, then open a PR `develop` -> `main`. The `Release dry run` workflow checks the version is not a SNAPSHOT and runs `./gradlew publishToMavenLocal`.
4. Merge the PR. The `Release` workflow (environment `release`, may require approval) guards against SNAPSHOT versions and existing tags, runs `./gradlew build`, then `./gradlew publishToMavenCentral` (uploads and validates the deployment, like `tgauth4j`), creates the tag `vX.Y.Z` and a GitHub Release (pre-release when the version has a suffix) with generated notes, and prints a notice. **You then publish the deployment by hand** at https://central.sonatype.com/publishing/deployments (check it is VALIDATED, press Publish). If you drop it instead, delete the tag and GitHub Release and bump the version. To release automatically instead, switch the workflow step to `publishAndReleaseToMavenCentral`.
5. After success, on `develop` (merge `main` back first if needed): `scripts/next-snapshot.sh X.(Y+1).0` creates `chore(release): start X.(Y+1).0-SNAPSHOT`; push it.

Fixes after a release use patch versions (`X.Y.1`) via the same flow.

Maven Central sync can lag a few minutes after you press Publish: check https://repo1.maven.org/maven2/io/github/kdanzoff/ before assuming failure.

## Pre-releases (`1.0.0-rc.1`)

`scripts/prepare-release.sh 1.0.0-rc.1` accepts `X.Y.Z-(alpha|beta|rc).N`. The Release workflow marks such a version as a GitHub pre-release; Maven Central treats it as a normal version (Gradle and Maven order `1.0.0-rc.1` before `1.0.0`). After the rc, `scripts/next-snapshot.sh` takes a plain `X.Y.Z`.

## Verified locally (rc1 readiness, #78)

`./gradlew publishToMavenLocal -Dmaven.repo.local=<scratch dir>` publishes all nine modules with `.jar`, `-sources.jar`, `-javadoc.jar`, `.pom` and `.module`. Checked: POM name/description/URL/license/developer/scm are present; `provider-growthbook` has no GrowthBook SDK dependency; no `testFixtures`, Logback or other test artifact appears in any POM or module file; SLF4J is a runtime dependency only. Limitation: the javadoc jars contain only a manifest (no Dokka); Central accepts them. Not verifiable without the maintainer: Central namespace, Portal token, GPG signing, the `release` environment, workflows (disabled), tags.

## Required secrets

Create a GitHub environment named `release` (Settings -> Environments), optionally with required reviewers and restricted to branch `main`, and add these secrets (environment or repository level). They are the same four values `tgauth4j` uses (same `io.github.kdanzoff` namespace, same Central user token, same GPG key); secret values cannot be read back from GitHub, so set them again from your own copy. They are passed to Gradle only as `ORG_GRADLE_PROJECT_*` env vars.

| Secret | Env var | Content |
|---|---|---|
| `MAVEN_CENTRAL_USERNAME` | `ORG_GRADLE_PROJECT_mavenCentralUsername` | Central Portal user token username |
| `MAVEN_CENTRAL_PASSWORD` | `ORG_GRADLE_PROJECT_mavenCentralPassword` | Central Portal user token password |
| `SIGNING_KEY` | `ORG_GRADLE_PROJECT_signingInMemoryKey` | ASCII-armored GPG private key |
| `SIGNING_PASSWORD` | `ORG_GRADLE_PROJECT_signingInMemoryKeyPassword` | GPG key passphrase |

Signing is enabled only when `signingInMemoryKey` is set, so local builds and PR CI work without secrets.

### Central Portal token

Sign in at https://central.sonatype.com, open your account, "Generate User Token", and store the username/password pair. These are tokens, not your login credentials.

### Namespace verification (manual, maintainer)

In the Central Portal, "Namespaces" -> register `io.github.kdanzoff` and complete the verification (for `io.github.*` namespaces, create the temporary public GitHub repository the Portal asks for). Publishing fails until the namespace shows as verified. The repository must be public to be released.

### GPG key

```
gpg --full-generate-key                                  # RSA 4096, no expiry or a long one
gpg --list-secret-keys --keyid-format long                # note the key id
gpg --keyserver keyserver.ubuntu.com --send-keys <keyid>  # publish the public key
gpg --export-secret-keys --armor <keyid>                  # paste the full output into SIGNING_KEY
```

Never commit key material (`*.gpg` and `*.asc` are git-ignored).

## Local check

`./gradlew publishToMavenLocal` produces artifacts `io.github.kdanzoff:tally-<module>:<version>` in `~/.m2` without any secrets. Remove them from `~/.m2/repository/io/github/kdanzoff` afterwards if desired.

## Troubleshooting

- Release workflow fails on "refusing to release SNAPSHOT": `prepare-release.sh` was not run before merging to `main`.
- "tag vX.Y.Z already exists": the version was already released; bump the version.
- 401/403 from the Portal: wrong or expired user token, or namespace not verified.
- Signing errors: the key must be the full armored private key including header/footer lines; check the passphrase.
- Deployment stuck or rejected: open the deployment in the Central Portal for validation errors (missing POM fields, signatures, sources/javadoc jars).
- Published in the Portal but not visible yet: wait for Central sync and re-check https://repo1.maven.org/maven2/io/github/kdanzoff/.
- Tag creation failed after publishing: the artifacts are already public and immutable; create the tag/release manually and do not re-run the publish.
