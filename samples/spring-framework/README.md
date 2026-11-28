# spring-framework sample

Spring Framework (no Boot) with `@EnableTally`: the application defines `FeatureToggleConfiguration`, a `FeatureProviderConfiguration`
and an `OpenFeatureToggleRuntimeFactory` with the PostHog factory registered; Tally contributes the runtime and `FeatureToggle`.

```
JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 ./gradlew :samples:spring-framework:run
```

Optional environment variables: `POSTHOG_PROJECT_API_KEY`, `POSTHOG_HOST`. Defaults are a placeholder key and an unreachable
local host (no network needed; the caller default `false` is returned). Never commit a real key.
