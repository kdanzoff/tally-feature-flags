# spring-boot-3 sample

Spring Boot 3 with `tallyff-spring-boot-3-starter` + `tallyff-provider-posthog`. Everything is configured in
`src/main/resources/application.yml` under `tally.*`; `CheckoutService` uses `FeatureToggle` with a caller default.

```
JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 ./gradlew :samples:spring-boot-3:run
```

Optional environment variables: `POSTHOG_PROJECT_API_KEY`, `POSTHOG_HOST`. Defaults are a placeholder key and an unreachable
local host (no network needed; the caller default `false` is printed). Never commit a real key.
