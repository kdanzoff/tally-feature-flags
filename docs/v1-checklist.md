# V1 Definition of Done — status (spec §20), at 1.0.0-rc.1 (released, Central publish pending)

Legend: ✅ met and evidenced · ⚠️ met with a documented limit · ❌ not met.

| # | Criterion | Status | Evidence / limit |
|---|---|---|---|
| 1 | Core independent of frameworks and SDKs | ✅ | `core` depends on Kotlin stdlib only; ArchUnit in `core` and `quality-tests` (22 rules incl. negative fixtures). |
| 2 | Extension points are explicit ports (`core.spi`) | ✅ | `FeatureProviderFactory` and `ManagedFeatureProvider` in `core.spi`; evaluation has no port: a single internal `OpenFeatureAdapter` in `openfeature` (ADR 0005). |
| 3 | OpenFeature isolated in its adapter | ✅ | Module `openfeature`; no OpenFeature type in `core`; rule enforced in `quality-tests`. |
| 4 | GrowthBook and PostHog isolated adapters | ✅ | Separate modules, no dependency on each other (compiler + ArchUnit). |
| 5 | Both providers pass the shared contract tests | ⚠️ | 17-test contract suite on both; vendor deviations declared (`Deviation`), assertions not weakened. CI runs only against mock servers; the maintainer smoke-tested both providers manually against live PostHog and GrowthBook (#73; no written report). |
| 6 | Context isolation verified under concurrency | ✅ | Per-provider 32/64-thread tests + `quality-tests` 3 real runtimes × 64 threads; measured leak of the forbidden GrowthBook pattern documented (`docs/poc/growthbook.md`). |
| 7 | Standalone Kotlin usage works | ✅ | `samples/kotlin-standalone` + guide. |
| 8 | Spring Framework 6/7 integration works | ⚠️ | Module `spring` compiled and tested on 6.2.19; runs under Spring 7 through the Boot 4 tests (4.2.0). Framework 7 alone has no dedicated test. |
| 9 | Spring Boot 3/4 integrations work | ⚠️ | Boot 3.5.16 and 4.2.0 tested separately (property binding aligned in 0.8.0). Other 3.x / 4.x minors unverified; GrowthBook real wiring not tested inside Boot modules (SDK absent from their test classpath). |
| 10 | SDK resources closed correctly | ✅ | Idempotent close, PostHog client closed by Tally, GrowthBook polling stopped, tested incl. concurrent close; limit: one `domain→NoOp` entry stays in the OpenFeature registry per closed runtime (ADR 0003). |
| 11 | Architecture checks pass | ✅ | Per-module ArchUnit + `quality-tests`; run by `./gradlew build` (CI workflows disabled until credits return). |
| 12 | Documentation complete | ⚠️ | README + `docs/guide/*` + ADRs; `SECURITY.md` and `CHANGELOG.md` added in rc1; README/guide snippets are not compiled. |
| 13 | Artifacts available on Maven Central | ⚠️ | `1.0.0-rc.1` was uploaded by the release workflow on 2026-12-09 (namespace, token, GPG, public repo, workflows, tags all done). Pending: the maintainer's manual Publish in the Central Portal, then verification that the artifacts resolve from Maven Central (`docs/STATUS.md`, NEXT ACTIONS). ❌ until that is confirmed. |

## Logging (ADR 0007)
- Libraries log through the SLF4J API only (`core`, `openfeature`, both providers); no logging implementation in any published dependency (ArchUnit + build-script scan with negative fixtures); secrets, targeting keys and attribute values never logged (log-capture tests). PostHog's own SDK logger cannot be hooked (documented in the providers guide).

## Other gates before 1.0.0
- Public API freeze: ✅ explicit-API strict + binary-compatibility-validator (`apiCheck` in `build`, dumps in `*/api/`, review in `docs/api-review.md`). Open question there: data classes in the public configuration types.
- Dependency vulnerabilities (OSV, 0.8.0): all direct and key transitive dependencies clean except Guava 33.3.1-jre (GHSA-xxph-c9ww-hj94, test classpath only, never in a published POM) → bumped to 33.8.0-jre. Repeat before release.
- Providers smoke-tested manually against live PostHog/GrowthBook by the maintainer (#73); no automated live tests.
- Evaluation timeout is opt-in (ADR 0009); PostHog still has no HTTP-level timeout of its own.
- PostHog has no request timeout; GrowthBook `requestTimeout` bounds only the first fetch.
