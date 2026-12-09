# spring-boot-3 sample

Spring Boot 3 with `tallyff-spring-boot-3-starter` + `tallyff-provider-posthog`. Everything is configured in
`src/main/resources/application.yml` under `tally.*`; `CheckoutService` uses `FeatureToggle` with a caller default.

```
JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 ./gradlew :samples:spring-boot-3:run
```

Optional environment variables: `POSTHOG_PROJECT_API_KEY`, `POSTHOG_HOST`. Defaults are a placeholder key and an unreachable
local host (no network needed; the caller default `false` is printed). Never commit a real key.

## Logs

Spring Boot already brings Logback, so Tally's logs appear in the console.
With the placeholder key `phc_sample_not_a_real_key` PostHog answers HTTP 401 on a reachable host (the default host is an unreachable local address); either way the caller default is returned and you see one WARN, exactly:

```
Feature 'new-checkout' could not be evaluated (FLAG_NOT_FOUND: Flag 'new-checkout' not found.); returning the caller default. The flag may not exist, or the provider's backend rejected or did not answer the request (invalid API key, wrong host, network); the provider does not say which. Repeats of this error are logged at DEBUG.
```

(Set `logging.level.io.github.kdanzoff.tally=DEBUG` -- or the equivalent -- to trace every evaluation.) With a real key the WARN disappears.
