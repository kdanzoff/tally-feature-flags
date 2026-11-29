# Dependency & security review (E7, issue #57)

Scope: repository at the end of E7 (tag-only releases up to `v0.6.0`). Method: repository greps and code reading; no live backends, no online vulnerability database was queried.

## Findings

| Area | Result |
|---|---|
| Secrets in repo | Scan for common token/key patterns (GitHub, AWS, PEM/PGP, PostHog `phc_`, GrowthBook `sdk-`) found nothing outside docs. Sample keys are obvious placeholders (`phc_sample_not_a_real_key`). The maintainer token lives outside the repo (`~/.gh-token`). |
| Logging | SLF4J API only (ADR 0007); no logging implementation in any published dependency, no `println` or standard-stream use in any `src/main` (ArchUnit in `quality-tests`). Secrets, targeting keys and attribute values are never logged (tests). |
| Secret redaction | `PostHogFeatureProviderConfiguration`, `GrowthBookFeatureProviderConfiguration`, Boot `TallyProperties` (3 and 4) redact keys in `toString`; failure messages never echo secrets (asserted by tests). `FeatureContext.toString` prints only the attribute count. |
| User data | Contexts are passed per invocation only and never logged by Tally (tests capture the log output and assert it). Data sent to vendors is whatever the application puts in the context (see `docs/guide/security.md`). |
| Global state | No global OpenFeature shutdown, no default provider, no non-final static fields (ArchUnit-enforced). |
| Published POMs | Spring/Boot/provider SDKs are `compileOnly` and absent from POMs; starters pull no provider; GrowthBook SDK / JitPack never appears in any POM (checked on `publishToMavenLocal` output in E5/E6). |
| JitPack | Restricted with `exclusiveContent` to one group; the jar, module and pom are sha256-pinned (`gradle/verification-metadata.xml`). **Limit:** all other dependencies are trusted unverified (documented in that file); signature verification is off. |
| Dependency vulnerabilities | Not scanned online here. Dependabot is configured (`.github/dependabot.yml`) but GitHub Actions are disabled until credits return. **Action before 1.0.0:** run an OSV/OWASP/Dependabot-alert pass and re-enable workflows. |
| Licences | Project Apache-2.0. Direct dependencies (OpenFeature SDK, PostHog, GrowthBook SDK, Spring, Kotlin) are permissively licensed; transitive licences were not audited automatically. |
| Release pipeline | Not exercised for real (tags are tag-only). Needs: Central namespace, Portal token, GPG key, `release` environment, shellcheck on scripts. |

## Known inconsistencies (not security issues)

- ~~Boot 3 vs Boot 4 property types differ (`tally.initialization.timeout` nullability, `tally.context.attributes` type).~~ Fixed in 1.0.0 stabilisation: the Boot 4 properties and auto-configuration are now identical to Boot 3 (same classes apart from the package), with binding tests for nested attribute maps in both modules.
- Boot properties file `spring-configuration-metadata.json` is hand-written (checked by a test).

## Verdict

No blocking findings. Residual risks: unverified Central dependencies, no online CVE scan yet, providers never tested against live vendors.
