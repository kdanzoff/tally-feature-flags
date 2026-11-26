# ADR 0001 — Feasibility gate (Phase 0): GO with conditions

- Status: **Accepted** (maintainer decision on the GrowthBook distribution question, 2026-11-26)
- Evidence: `docs/poc/posthog.md`, `docs/poc/growthbook.md`, `docs/poc/dependencies.md`, code in `poc/` (throwaway, never published)

## Context

Spec §8/§18 makes Phase 0 a hard gate: GrowthBook must support safe per-invocation evaluation under concurrency through OpenFeature Java,
otherwise we stop. We verified both providers against real artifacts (mock HTTP servers, no live accounts).

## Decision

**GO**, with the conditions below. Core work (E3) may start.

### Verified versions to pin (catalog entries are added in the epic that uses them)

| Dependency | Version | Source |
|---|---|---|
| `dev.openfeature:sdk` | 1.23.0 | Maven Central |
| `com.posthog:posthog-server-openfeature` | 0.1.3 (pulls `posthog-server` 2.24.2; 2.28.0 also tested) | Maven Central |
| GrowthBook Java SDK `com.github.growthbook.growthbook-sdk-java:lib` | 0.13.0 | **JitPack only** |

### GrowthBook: use the stateless multi-user API with our own OpenFeature Java provider

- Evaluate only via `GrowthBookClient.evalFeature(key, type, UserContext)`: stateless per call, verified with 320 000 concurrent evaluations / 0 cross-talk.
- The legacy `GrowthBook.setAttributes` + `feature` pattern is **forbidden** (measured leak: 20 661 / 64 000 wrong results).
- Neither existing provider is used: the community Java provider is stale, JitPack-only and uses a static singleton; GrowthBook's own provider targets OpenFeature Kotlin and is stateful. We write `provider-growthbook` ourselves.

### JitPack exception (explicit approval, narrowly scoped)

The spec/AGENTS rule "no JitPack" is relaxed for **one artifact only**:

1. JitPack is declared with Gradle `exclusiveContent` restricted to group `com.github.growthbook.growthbook-sdk-java`; nothing else may resolve from it.
2. The SDK is a **`compileOnly`** dependency of `provider-growthbook` (and `testImplementation` for tests): it never appears in the published POM, so Central consumers never need JitPack to resolve *our* artifacts.
3. **Users who want GrowthBook add JitPack and the SDK themselves** (documented in E7 docs and the module README; `provider-growthbook` fails with a clear `FeatureToggleInitializationException` if the SDK is absent from the classpath).
4. The jar is checksum-pinned (sha256 verification, as in the POC) so a moved tag cannot silently change the build.
5. We ask upstream to publish the Java SDK on Maven Central; when they do, switch to a normal dependency and remove the exception.
6. PostHog is unaffected and stays Central-only. The `togglebox-provider-posthog` and core stay free of JitPack.

## Conditions carried into the next epics

| Epic | Condition |
|---|---|
| E3 Core | Run Gradle on JDK 21 (detekt 1.23.8 cannot parse JDK 25). Lifecycle must enforce its own CLOSED state: SDKs keep evaluating after `close()`. |
| E4 OpenFeature | One domain per runtime. OpenFeature Java 1.23.0 has no per-domain unbind; decide between `OpenFeatureAPI.createIsolated()` (experimental) and tolerating registered domains. Never global `shutdown()`. Override `initialize(ctx, domain)`, not the deprecated overload (warnings are errors). |
| E5 Providers | PostHog: Togglebox owns and closes the `PostHog` client (provider shutdown does not). Numbers readable only from variant keys; object payloads only object/array; transport failure surfaces as `FLAG_NOT_FOUND`. GrowthBook: numbers arrive as `Double` (convert), init has no timeout (use `initializeAsync().get(timeout)`), SDK documents concurrency as "still being refined" → keep the concurrency suite mandatory. |
| E5 contract tests | Document vendor deviations (types, error codes) instead of hiding them. |
| E7 Docs | Document the JitPack requirement for GrowthBook users and the numeric-flag caveat for PostHog. |

## Consequences

- Both providers remain in scope for `0.5.0`; GrowthBook ships with the JitPack caveat above.
- If upstream publishes to Central, the exception is removed (follow-up issue).
- If GrowthBook's SDK changes its concurrency guarantees, the concurrency suite fails the build.

## Not verified (accepted risk)

Live PostHog/GrowthBook backends, GrowthBook SSE / remote evaluation / sticky bucketing / encrypted payloads, PostHog local evaluation,
wrapper-with-lock and instance-per-evaluation throughput (fallbacks, not needed).
