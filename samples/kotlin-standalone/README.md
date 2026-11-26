# kotlin-standalone sample

Plain Kotlin, no Spring: builds a `FeatureToggleRuntime` with the PostHog provider and evaluates one flag.

```
JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 ./gradlew :samples:kotlin-standalone:run
```

Optional environment variables: `POSTHOG_PROJECT_API_KEY`, `POSTHOG_HOST`. Without them a placeholder key and an unreachable
local host are used, so no network is needed and the caller default (`false`) is printed. Never commit a real key.
