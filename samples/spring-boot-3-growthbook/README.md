# spring-boot-3-growthbook sample

Spring Boot 3 with `tallyff-spring-boot-3-starter` + `tallyff-provider-growthbook`. Everything is configured in
`src/main/resources/application.yml` under `tally.*`; `CheckoutService` uses `FeatureToggle` with a caller default.

```
JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 ./gradlew :samples:spring-boot-3-growthbook:run
```

Optional environment variables: `GROWTHBOOK_CLIENT_KEY`, `GROWTHBOOK_API_HOST` (real setup: `https://cdn.growthbook.io` or your
own host). Defaults are a placeholder key and an unreachable local host (no network needed; the caller default `false` is
printed). Never commit a real key.

The GrowthBook Java SDK is JitPack-only (ADR 0001): the application adds it next to the provider module; see `build.gradle.kts`.

## Logs

Spring Boot brings Logback, so Tally's logs appear in the console. The sample sets `tally.initialization.fail-fast: false`, so an
unreachable GrowthBook does not abort start-up: you see the SDK's own fetch errors, then Tally's ERROR with the cause
(`... failed to initialize ... failFast is false, continuing`), and every evaluation returns the caller default.
With `fail-fast: true` (the default) start-up fails with `FeatureToggleInitializationException`.
Set `logging.level.io.github.kdanzoff.tally=DEBUG` to trace every evaluation.
