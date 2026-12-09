# Spring integration

| Module | Spring | Notes |
|---|---|---|
| `tallyff-spring` | Spring Framework 6.2 line (compiled against 6.2.19), also exercised with Spring 7 | `@EnableTally` |
| `tallyff-spring-boot-3-autoconfigure` / `-starter` | Spring Boot 3.5.x (built against 3.5.16) | `tally.*` properties |
| `tallyff-spring-boot-4-autoconfigure` / `-starter` | Spring Boot 4.x (built against 4.2.0, Spring 7) | same properties |

**Java 21 or newer is required, also for Spring Boot 3** (Boot 3 itself runs on 17, but Tally is compiled for 21; [ADR 0008](../adr/0008-java-21-minimum.md)).

Boot 3 and Boot 4 modules are separate artifacts and never share a classpath. Spring is `compileOnly` everywhere: your application supplies it. Starters are POM-only and do **not** include a provider: add `tallyff-provider-posthog` or `tallyff-provider-growthbook` (plus the JitPack SDK, see [providers](providers.md#growthbook)) yourself.

## Spring Framework (no Boot)

`@EnableTally` imports `TallyConfiguration`. Framework has no conditions, so you provide three beans:

- `FeatureToggleConfiguration`
- one provider-specific `FeatureProviderConfiguration`
- a `OpenFeatureToggleRuntimeFactory` with the provider factory registered

```kotlin
@Configuration
@EnableTally
class AppConfig {
    @Bean fun featureToggleConfiguration() = FeatureToggleConfiguration(name = "checkout")
    @Bean fun providerConfiguration(): FeatureProviderConfiguration =
        PostHogFeatureProviderConfiguration(projectApiKey = System.getenv("POSTHOG_API_KEY"))
    @Bean fun runtimeFactory() = OpenFeatureToggleRuntimeFactory.builder().register(PostHogFeatureProviderFactory()).build()
}
```

Tally contributes `FeatureToggleRuntime` (bean init method `initialize`, destroy method `close`) and `FeatureToggle`. With `failFast = true` a failed initialization aborts the context refresh; the `FeatureToggleInitializationException` stays in the cause chain. Closing the context never touches the global OpenFeature API. Sample: [`samples/spring-framework`](../../samples/spring-framework).

## Spring Boot 3 and 4

Add the starter and a provider, then configure `tally.*` (see [configuration](configuration.md)):

```yaml
tally:
  provider: posthog
  name: checkout
  posthog:
    project-api-key: ${POSTHOG_API_KEY}
```

The auto-configuration (registered through `AutoConfiguration.imports`) is active unless `tally.enabled=false`. It creates `FeatureToggleConfiguration`, `OpenFeatureToggleRuntimeFactory`, `FeatureProviderConfiguration`, `FeatureToggleRuntime` and `FeatureToggle`; every bean backs off to an application-defined bean of the same type, so you can supply your own `FeatureProviderConfiguration` or `OpenFeatureToggleRuntimeFactory`. The runtime is initialized on bean creation and closed with the context. Inject `FeatureToggle` where you need it.

Provider selection is by `tally.provider`, and the provider's configuration is only wired when its module is on the classpath. If it is missing or `tally.provider` is unset or unknown, start-up fails with a message that says what to fix.

Not provided (planned or out of scope for now): a `FailureAnalyzer` (the exception messages carry the information), Actuator/metrics.

Samples: [`samples/spring-boot-3`](../../samples/spring-boot-3), [`samples/spring-boot-4`](../../samples/spring-boot-4).
