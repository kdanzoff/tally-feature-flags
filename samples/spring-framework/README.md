# spring-framework sample

Spring Framework (no Boot) with `@EnableTally`: the application defines `FeatureToggleConfiguration`, a `FeatureProviderConfiguration`
and an `OpenFeatureToggleRuntimeFactory` with the PostHog factory registered; Tally contributes the runtime and `FeatureToggle`.

```
JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 ./gradlew :samples:spring-framework:run
```

Optional environment variables: `POSTHOG_PROJECT_API_KEY`, `POSTHOG_HOST`. Defaults are a placeholder key and an unreachable
local host (no network needed; the caller default `false` is returned). Never commit a real key.

## Logs

This sample has no logging framework of its own: `slf4j-simple` (runtime only) prints Tally's SLF4J logs to stderr; raise the level with `-Dorg.slf4j.simple.defaultLogLevel=debug`.
With the placeholder key `phc_sample_not_a_real_key` PostHog answers HTTP 401 on a reachable host (the default host is an unreachable local address); either way the caller default is returned and you see one WARN, exactly:

```
Feature 'new-checkout' could not be evaluated (FLAG_NOT_FOUND: Flag 'new-checkout' not found.); returning the caller default. The flag may not exist, or the provider's backend rejected or did not answer the request (invalid API key, wrong host, network); the provider does not say which. Repeats of this error are logged at DEBUG.
```

(Set `logging.level.io.github.kdanzoff.tally=DEBUG` -- or the equivalent -- to trace every evaluation.) With a real key the WARN disappears.
