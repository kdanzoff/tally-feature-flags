# kotlin-standalone-growthbook sample

Plain Kotlin, no Spring: builds a `FeatureToggleRuntime` with the GrowthBook provider and evaluates one flag.

```
JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 ./gradlew :samples:kotlin-standalone-growthbook:run
```

Optional environment variables: `GROWTHBOOK_CLIENT_KEY`, `GROWTHBOOK_API_HOST` (default for a real setup: `https://cdn.growthbook.io`).
Without them a placeholder key and an unreachable local host are used, so no network is needed and the caller default (`false`) is
printed. Never commit a real key.

The GrowthBook Java SDK is published on JitPack only (ADR 0001), so an application adds it itself next to `tallyff-provider-growthbook`;
see this sample's `build.gradle.kts` for the SDK and the runtime libraries it needs.

## Logs

`slf4j-simple` (runtime only) prints Tally's SLF4J logs to stderr; raise the level with `-Dorg.slf4j.simple.defaultLogLevel=debug`.
The sample uses `failFast = false`, so an unreachable GrowthBook does not abort start-up: you see the GrowthBook SDK's own fetch errors/retries, then Tally's ERROR
with the cause (`GrowthBook initialization failed ...`, then `Tally runtime ... failed to initialize ... failFast is false, continuing`),
and every evaluation returns the caller default.
With `failFast = true` (the default) `initialize()` would throw `FeatureToggleInitializationException` instead.
