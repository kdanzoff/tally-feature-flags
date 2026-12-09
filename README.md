# Tally

Unified Kotlin/JVM API for feature-flag evaluation. Tally adapts [OpenFeature Java](https://openfeature.dev) and ships **GrowthBook** and **PostHog** providers plus **Spring Framework / Spring Boot 3 and 4** integration. It never reimplements a flag engine.

- One small API (`FeatureToggle`): boolean, string, int, long, double and structured flags.
- Evaluation never throws for provider or runtime problems; **your default value is always the fallback**.
- Several independent runtimes can live in one JVM (one OpenFeature domain each); Tally never touches the global default provider or calls the global OpenFeature shutdown.
- Requires **Java 21 or newer** at runtime (also with Spring Boot 3; see [ADR 0008](docs/adr/0008-java-21-minimum.md)).
- Licensed under Apache-2.0 (see [`LICENSE`](LICENSE)).

## Status

Feature-complete and heading to **1.0.0-rc1**. The `v0.x` git tags are internal milestones (tag-only), and **nothing is published to Maven Central yet**: the coordinates below are the *intended* ones and will resolve only after the first release. Until then, build from source (`./gradlew build`, JDK 21) or use `publishToMavenLocal`. Not yet verified: only the mock-server contract tests run in CI (the providers were smoke-tested manually against live PostHog and GrowthBook). See [`CHANGELOG.md`](CHANGELOG.md), [`docs/v1-checklist.md`](docs/v1-checklist.md), [`docs/PLAN.md`](docs/PLAN.md) and [`SECURITY.md`](SECURITY.md).

## Modules and coordinates

Group `io.github.kdanzoff`, version `<version>` (none available yet):

| Artifact | Purpose |
|---|---|
| `tallyff-core` | Domain model and ports (Kotlin stdlib only) |
| `tallyff-openfeature` | OpenFeature adapter and runtime factory (exposes the OpenFeature SDK as `api`) |
| `tallyff-provider-posthog` | PostHog provider |
| `tallyff-provider-growthbook` | GrowthBook provider (the GrowthBook SDK is *not* bundled, see [providers](docs/guide/providers.md)) |
| `tallyff-spring` | Spring Framework wiring (`@EnableTally`) |
| `tallyff-spring-boot-3-starter` / `-4-starter` | POM-only starters (auto-configuration + `tallyff-spring` + `tallyff-openfeature`); **no provider included** |
| `tallyff-spring-boot-3-autoconfigure` / `-4-autoconfigure` | Auto-configuration and `tally.*` properties |

Gradle (Kotlin DSL), standalone with PostHog:

```kotlin
dependencies {
    implementation("io.github.kdanzoff:tallyff-openfeature:<version>")
    implementation("io.github.kdanzoff:tallyff-provider-posthog:<version>")
}
```

Maven:

```xml
<dependency>
  <groupId>io.github.kdanzoff</groupId>
  <artifactId>tallyff-openfeature</artifactId>
  <version>VERSION</version>
</dependency>
<dependency>
  <groupId>io.github.kdanzoff</groupId>
  <artifactId>tallyff-provider-posthog</artifactId>
  <version>VERSION</version>
</dependency>
```

Spring Boot: replace `tallyff-openfeature` with `tallyff-spring-boot-3-starter` (Boot 3.x) or `tallyff-spring-boot-4-starter` (Boot 4.x) and add a provider artifact yourself. GrowthBook users additionally need JitPack, see [providers](docs/guide/providers.md#growthbook).

## 5-minute quick start: standalone

```kotlin
import io.github.kdanzoff.tally.core.FeatureToggleRuntime
import io.github.kdanzoff.tally.core.FeatureToggleConfiguration
import io.github.kdanzoff.tally.core.FeatureContext
import io.github.kdanzoff.tally.core.FeatureKey
import io.github.kdanzoff.tally.openfeature.OpenFeatureToggleRuntimeFactory
import io.github.kdanzoff.tally.provider.posthog.PostHogFeatureProviderConfiguration
import io.github.kdanzoff.tally.provider.posthog.PostHogFeatureProviderFactory

fun main() {
    val factory = OpenFeatureToggleRuntimeFactory.builder().register(PostHogFeatureProviderFactory()).build()

    factory
        .create(
            FeatureToggleConfiguration(name = "checkout"),
            PostHogFeatureProviderConfiguration(projectApiKey = System.getenv("POSTHOG_API_KEY")),
        ).use { runtime: FeatureToggleRuntime ->
            runtime.initialize() // explicit; throws FeatureToggleInitializationException on failure
            val enabled =
                runtime.featureToggle.isEnabled(
                    key = FeatureKey("new-checkout"),
                    defaultValue = false,
                    context = FeatureContext(targetingKey = "user-42", attributes = mapOf("plan" to "pro")),
                )
            println("new-checkout = $enabled")
        } // close() releases only this runtime's resources
}
```

Runnable version: [`samples/kotlin-standalone`](samples/kotlin-standalone).

## 5-minute quick start: Spring Boot

Dependencies (Boot 3 shown; use the `-4-` starter for Boot 4):

```kotlin
implementation("io.github.kdanzoff:tallyff-spring-boot-3-starter:<version>")
implementation("io.github.kdanzoff:tallyff-provider-posthog:<version>")
```

`application.yml`:

```yaml
tally:
  provider: posthog
  name: checkout
  posthog:
    project-api-key: ${POSTHOG_API_KEY}
```

Inject and use:

```kotlin
@Service
class CheckoutService(private val toggles: FeatureToggle) {
    fun useNewFlow(userId: String): Boolean =
        toggles.isEnabled(FeatureKey("new-checkout"), false, FeatureContext(targetingKey = userId))
}
```

Samples: [`samples/spring-boot-3`](samples/spring-boot-3), [`samples/spring-boot-4`](samples/spring-boot-4), and plain Spring Framework in [`samples/spring-framework`](samples/spring-framework).

## Documentation

- [Architecture](docs/guide/architecture.md): modules, dependency direction, core model, ports and adapters
- [Usage](docs/guide/usage.md): API, contexts and precedence, lifecycle, error handling
- [Configuration](docs/guide/configuration.md): full `tally.*` and provider configuration reference
- [Providers](docs/guide/providers.md): PostHog and GrowthBook behaviour and limitations
- [Spring](docs/guide/spring.md): Spring Framework, Boot 3 and Boot 4
- [Security](docs/guide/security.md): data transmission and secret handling
- Design records: [`docs/adr/`](docs/adr), [`docs/design/`](docs/design); specification: [`docs/specs/SPECS.md`](docs/specs/SPECS.md)
- Contributors and AI agents: [`AGENTS.md`](AGENTS.md), [`CONTRIBUTING.md`](CONTRIBUTING.md), [`docs/RELEASING.md`](docs/RELEASING.md)
