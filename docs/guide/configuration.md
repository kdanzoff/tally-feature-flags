# Configuration reference

## Programmatic (`core`)

`FeatureToggleConfiguration("name")` for the defaults, or `FeatureToggleConfiguration.builder("name").defaultContext(ctx).failFast(false).initializationTimeout(Duration.ofSeconds(5)).evaluationTimeout(Duration.ofMillis(300)).build()`. The configuration and provider-configuration types are final classes (not data classes) so options can be added without breaking binary compatibility: use `builder(...)` / `toBuilder()`; `initialization` and `evaluation` are read-only views

| Field | Default | Notes |
|---|---|---|
| `name` | required | `[A-Za-z0-9._-]`, 1 to 128 characters |
| `defaultContext` | empty | merged under every invocation context |
| `initialization.failFast` | `true` | `false`: failed start-up does not throw, defaults are returned |
| `initialization.timeout` | 10 s | must be positive |
| `evaluation.timeout` | none (unbounded) | optional, must be positive: a slower evaluation returns the caller default (see [usage](usage.md#evaluation-timeout)) |

Invalid values throw `FeatureToggleInitializationException`.

### `PostHogFeatureProviderConfiguration`

| Field | Default | Notes |
|---|---|---|
| `projectApiKey` | required | non-blank; redacted in `toString` |
| `host` | `https://us.i.posthog.com` | URL of **your self-hosted PostHog server** (absolute http/https, no credentials). Not for choosing a cloud region: for PostHog Cloud use `PostHogFeatureProviderConfiguration(key, PostHogRegion.EU)` or `builder(key).region(PostHogRegion.EU)` (`US`/`EU`) |
| `defaultDistinctId` | `null` | used when the context has no targeting key; `null` means such evaluations return the caller default |
| `sendFeatureFlagEvents` | `true` | PostHog captures a `$feature_flag_called` event per evaluation |

### `GrowthBookFeatureProviderConfiguration`

| Field | Default | Notes |
|---|---|---|
| `clientKey` | required | non-blank; redacted in `toString` |
| `apiHost` | `https://cdn.growthbook.io` | absolute http/https URL; features are fetched from `<apiHost>/api/features/<clientKey>` |
| `decryptionKey` | `null` | for encrypted payloads; non-blank when set; redacted |
| `refreshInterval` | 60 s | background refresh (stale-while-revalidate TTL); at least 1 s, fractions truncated |
| `requestTimeout` | 10 s | bounds only the **initial** fetch (including SDK retries); background refreshes are not bounded; must be positive |

## Spring Boot properties (`tally.*`)

Identical in the Boot 3 and Boot 4 modules (same names, types, defaults and failure messages), with hand-written configuration metadata for IDE completion. Only the selected provider's block is read and validated.

| Property | Default | Description |
|---|---|---|
| `tally.enabled` | `true` | Master switch; `false` registers nothing |
| `tally.provider` | none | `growthbook` or `posthog`. Required while enabled, unless you define your own `FeatureProviderConfiguration` (and runtime factory) beans |
| `tally.name` | none | Required. Unique runtime name (prefix of its OpenFeature domain), `[A-Za-z0-9._-]{1,128}` |
| `tally.initialization.fail-fast` | `true` | A failed initialization aborts context start-up |
| `tally.initialization.timeout` | 10 s | Duration (`10s`, `PT10S`) |
| `tally.evaluation.timeout` | unset | Duration; unset = evaluations are not bounded |
| `tally.context.attributes.<name>` | empty | Default attributes merged under every invocation context |
| `tally.posthog.project-api-key` | none | Required for `posthog`. Secret |
| `tally.posthog.cloud.region` | `us` | `us` or `eu`: **PostHog Cloud** region of your project. A project key only works on its own region. Exclusive with `self-hosted.url` |
| `tally.posthog.self-hosted.url` | none | URL of your **self-hosted** PostHog server (absolute http/https, no credentials). Exclusive with `cloud.region`. Neither set: PostHog US cloud |
| `tally.posthog.default-distinct-id` | none | Distinct id when the context has no targeting key |
| `tally.posthog.send-feature-flag-events` | `true` | |
| `tally.growthbook.client-key` | none | Required for `growthbook`. Secret |
| `tally.growthbook.api-host` | `https://cdn.growthbook.io` | |
| `tally.growthbook.decryption-key` | none | Secret |
| `tally.growthbook.refresh-interval` | 60 s | |
| `tally.growthbook.request-timeout` | 10 s | Initial fetch only |

Unset optional values fall back to the provider configuration classes' own defaults, so the table above is the single source of truth. Secrets are redacted in every `toString` and never appear in failure messages. Use environment placeholders (`${POSTHOG_API_KEY}`), never literal keys in committed files.

Example (`application.yml`):

```yaml
tally:
  provider: growthbook
  name: checkout
  initialization:
    fail-fast: true
    timeout: 10s
  context:
    attributes:
      region: eu
  growthbook:
    client-key: ${GROWTHBOOK_CLIENT_KEY}
    request-timeout: 5s
```

`tally.initialization.timeout` is nullable in both modules: unset means the core default (10 s). `tally.context.attributes` is a `Map<String, Any>` in both: strings, booleans, numbers, lists (`roles: [admin, dev]` or YAML sequences) and nested maps are accepted. An unsupported value type fails start-up with a message naming the attribute path (for example `outer.since`), never the value.

Logging: Tally uses the SLF4J API; control it with `logging.level.io.github.kdanzoff.tally=INFO|DEBUG` (see the troubleshooting section in [usage](usage.md)). No `tally.*` property is needed.

Failure messages: a missing or unknown `tally.provider`, a missing provider module on the classpath, a missing `tally.name`, or a blank key each fail context start-up with a message naming the property to fix.
