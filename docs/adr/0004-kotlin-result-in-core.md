# ADR 0004 — kotlin-result allowed in `core`

Status: accepted (maintainer decision).

## Context
`core` was "Kotlin stdlib only". `FeatureEvaluationService` must fall back to the caller default on `FeatureProviderException`
while letting every other exception propagate; the stdlib `runCatching` cannot express this.

## Decision
`core` may depend on `com.michael-bull.kotlin-result:kotlin-result` (2.3.1, `implementation`, pure Kotlin, no transitive
dependency). It is used internally only (`runCatching` + `recoverIf` + `getOrThrow`); no `Result` type appears in the public API.
All other restrictions on `core` stand: no OpenFeature, vendor SDK, Spring, HTTP client or logging.

## Consequences
- `tallyff-core`'s POM lists one runtime dependency; the ArchUnit rule allows `com.github.michaelbull.result..`.
- Re-check this dependency in the CVE scan before 1.0.0.
