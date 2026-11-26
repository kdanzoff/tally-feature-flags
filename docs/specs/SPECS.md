# Technical Specification — Kotlin Feature Evaluation Library

**Project name:** TBD  
**Status:** Architecture approved — implementation pending feasibility POC  
**Target:** JVM / Kotlin / Java 21+  
**Distribution:** Maven Central  
**Build:** Gradle Kotlin DSL  
**Architecture:** Pragmatic DDD + Hexagonal Architecture + OpenFeature Java

---

# 1. Project vision

Build a reusable Kotlin/JVM library providing a unified API for feature flag evaluation.

The library integrates:
- GrowthBook.
- PostHog.
- OpenFeature Java.
- Spring Framework.
- Spring Boot.

The library must provide a consistent developer experience without reimplementing feature flag engines, targeting rules, experimentation engines or provider-specific functionality.

## 1.1 Architectural principles

Use the following principles:

1. Domain independence.
2. Separation of concerns.
3. Dependency Inversion Principle.
4. Hexagonal Architecture (Ports & Adapters).
5. Pragmatic Domain-Driven Design.
6. Explicit configuration and lifecycle.
7. Provider isolation.
8. Composition over inheritance.
9. Immutable evaluation contexts.
10. No unnecessary abstractions.

DDD must be applied where it brings value. Do not introduce entities, aggregates, repositories or domain events artificially.

The library does not own feature flag definitions or their persistence. These remain responsibilities of external providers.

# 2. Architectural approach: DDD + Hexagonal

## 2.1 Bounded contexts

Identify the following logical boundaries:

| Bounded context | Responsibility |
|---|---|
| Feature Evaluation | Public evaluation API, context and evaluation semantics |
| Provider Integration | Adaptation to GrowthBook and PostHog |
| OpenFeature Integration | Translation between the library and OpenFeature |
| Framework Integration | Spring lifecycle and dependency injection |
| Application Bootstrap | Configuration and component composition |

These are logical boundaries, not necessarily separate Gradle modules in every case.

## 2.2 Domain responsibilities

The Feature Evaluation domain owns:
- Feature evaluation requests.
- Feature evaluation context.
- Supported evaluation types.
- Default values.
- Library-level configuration contracts.
- Public errors and validation rules.
- Lifecycle contracts where they are part of the library API.

The domain does NOT own:
- GrowthBook SDK objects.
- PostHog SDK objects.
- OpenFeature Java SDK objects.
- Spring Beans.
- HTTP clients.
- SDK polling.
- Vendor-specific evaluation rules.

## 2.3 Domain model

Use simple Kotlin value objects and immutable data structures.

Suggested model:

```kotlin
data class FeatureKey(
    val value: String
) {
    init {
        require(value.isNotBlank())
    }
}
```

```kotlin
data class FeatureContext(
    val targetingKey: String? = null,
    val attributes: Map<String, Any> = emptyMap()
)
```

```kotlin
data class FeatureEvaluationOptions(
    val defaultOnError: Boolean = false
)
```

`FeatureKey` is a value object because it has validation and represents a meaningful identifier.

`FeatureContext` is an immutable evaluation value, not an aggregate.

Avoid introducing a `FeatureFlag` entity: the library does not own the lifecycle of feature flag definitions.

# 3. Hexagonal architecture

## 3.1 Dependency direction

All dependencies must point inward.

```text
                    CONSUMER APPLICATION
                             |
                 +-----------+-----------+
                 |                       |
             Standalone              Spring
                 |                       |
                 +-----------+-----------+
                             |
                       APPLICATION
                             |
                    FEATURE EVALUATION
                             |
                    DOMAIN / PORTS
                             |
                  +----------+----------+
                  |                     |
           OPENFEATURE ADAPTER      OTHER ADAPTERS
                  |
             OPENFEATURE JAVA
                  |
          +-------+-------+
          |               |
       GROWTHBOOK       POSTHOG
       ADAPTER           ADAPTER
```

The Core must not know which provider is selected.

The Core must not know whether the consumer uses Spring.

The OpenFeature implementation and vendor SDK integrations are infrastructure adapters.

## 3.2 Ports

Define ports in Core.

The primary port is the evaluation service:

```kotlin
interface FeatureToggle {

    fun isEnabled(
        key: FeatureKey,
        defaultValue: Boolean = false,
        context: FeatureContext? = null
    ): Boolean

    fun getString(
        key: FeatureKey,
        defaultValue: String = "",
        context: FeatureContext? = null
    ): String

    fun getInt(
        key: FeatureKey,
        defaultValue: Int = 0,
        context: FeatureContext? = null
    ): Int

    fun getLong(
        key: FeatureKey,
        defaultValue: Long = 0L,
        context: FeatureContext? = null
    ): Long

    fun getDouble(
        key: FeatureKey,
        defaultValue: Double = 0.0,
        context: FeatureContext? = null
    ): Double

    fun getObject(
        key: FeatureKey,
        defaultValue: FeatureValue,
        context: FeatureContext? = null
    ): FeatureValue
}
```

Define a library-owned `FeatureValue` representation for JSON-compatible values:

```kotlin
sealed interface FeatureValue {

    data class StringValue(val value: String) : FeatureValue

    data class BooleanValue(val value: Boolean) : FeatureValue

    data class NumberValue(val value: Double) : FeatureValue

    data class ObjectValue(
        val value: Map<String, FeatureValue>
    ) : FeatureValue

    data class ArrayValue(
        val value: List<FeatureValue>
    ) : FeatureValue

    data object NullValue : FeatureValue
}
```

Do not expose OpenFeature `Value` in the public Core API.

This keeps the domain independent from the selected technical abstraction and allows the implementation to evolve without breaking the public API.

The OpenFeature adapter is responsible for translating `FeatureValue` into OpenFeature `Value` and back.

If the final implementation requires additional OpenFeature types, expose them through an explicit advanced integration API rather than contaminating the main domain model.

## 3.3 Provider integration port

Define a provider integration contract that allows the composition layer to select one implementation.

```kotlin
interface FeatureProviderFactory<C : ProviderConfiguration> {

    fun create(
        configuration: C
    ): ManagedFeatureProvider
}
```

```kotlin
interface ProviderConfiguration
```

```kotlin
interface ManagedFeatureProvider : AutoCloseable {

    val providerId: String

    override fun close()
}
```

Provider-specific configuration and implementation details belong in their respective modules.

Do not expose GrowthBook or PostHog classes through these contracts.

The actual OpenFeature provider object must remain in the OpenFeature integration boundary.

# 4. Gradle module structure

Updated project structure:

```text
project-root/
│
├── core/
│   ├── src/main/kotlin/
│   │   ├── domain/
│   │   │   ├── model/
│   │   │   ├── value/
│   │   │   └── exception/
│   │   ├── application/
│   │   │   ├── api/
│   │   │   ├── port/
│   │   │   └── service/
│   │   └── configuration/
│   │
│   └── build.gradle.kts
│
├── openfeature/
│   ├── src/main/kotlin/
│   │   ├── adapter/
│   │   ├── mapper/
│   │   ├── lifecycle/
│   │   └── configuration/
│   │
│   └── build.gradle.kts
│
├── provider-growthbook/
│   ├── src/main/kotlin/
│   │   ├── adapter/
│   │   ├── configuration/
│   │   └── lifecycle/
│   │
│   └── build.gradle.kts
│
├── provider-posthog/
│   ├── src/main/kotlin/
│   │   ├── adapter/
│   │   ├── configuration/
│   │   └── lifecycle/
│   │
│   └── build.gradle.kts
│
├── spring/
│   ├── src/main/kotlin/
│   └── build.gradle.kts
│
├── spring-boot-3-autoconfigure/
├── spring-boot-3-starter/
├── spring-boot-4-autoconfigure/
├── spring-boot-4-starter/
│
├── samples/
│   ├── kotlin-standalone/
│   ├── spring-framework/
│   └── spring-boot/
│
├── gradle/
│   └── libs.versions.toml
│
├── build.gradle.kts
├── settings.gradle.kts
└── gradle.properties
```

## 4.1 Module responsibilities

| Module | Responsibility |
|---|---|
| `core` | Domain model, public API, ports, application services |
| `openfeature` | OpenFeature Java adapter and mapping |
| `provider-growthbook` | GrowthBook integration |
| `provider-posthog` | PostHog integration |
| `spring` | Spring Framework integration |
| `spring-boot-3-autoconfigure` | Boot 3 auto-configuration |
| `spring-boot-3-starter` | Boot 3 starter |
| `spring-boot-4-autoconfigure` | Boot 4 auto-configuration |
| `spring-boot-4-starter` | Boot 4 starter |

The `openfeature` module is a new architectural boundary and must not be merged into Core.

# 5. Dependency rules

Mandatory rules:

| Module | Allowed dependencies |
|---|---|
| Core | Kotlin/JVM, standard library |
| OpenFeature | Core + OpenFeature Java SDK |
| GrowthBook | Core + OpenFeature + GrowthBook SDK |
| PostHog | Core + OpenFeature + PostHog SDK |
| Spring | Core + OpenFeature integration + Spring Framework |
| Boot 3 auto-config | Spring + Boot 3 |
| Boot 4 auto-config | Spring + Boot 4 |
| Starters | Corresponding auto-config module and declared provider dependencies |

The provider modules may depend on the OpenFeature module if required for their composition.

Do not introduce circular dependencies.

Core must not depend on:
- OpenFeature.
- GrowthBook.
- PostHog.
- Spring.
- HTTP clients.
- Logging implementations.

# 6. Application services

The main application service is the implementation of `FeatureToggle`.

Suggested structure:

```text
core/
  application/
    api/
      FeatureToggle.kt

    service/
      FeatureEvaluationService.kt

    port/
      FeatureEvaluationPort.kt
      FeatureProviderFactory.kt
      ManagedFeatureProvider.kt
```

The application service should coordinate:
- Evaluation request validation.
- Default values.
- Context preparation.
- Delegation to the evaluation port.

It must not contain vendor-specific evaluation logic.

Use constructor injection for all dependencies.

Do not introduce a repository abstraction: feature flags are evaluated remotely or from provider-managed local state, not managed by our domain.

# 7. OpenFeature adapter

The OpenFeature module is an anti-corruption layer.

Its responsibilities:
- Implement the Core evaluation port.
- Map `FeatureContext` into OpenFeature `EvaluationContext`.
- Map `FeatureValue` into OpenFeature `Value`.
- Map OpenFeature results back into Core values.
- Handle provider registration.
- Manage OpenFeature domains.
- Manage runtime lifecycle.
- Translate technical errors into library-level errors where appropriate.

Use:
- `OpenFeatureAPI`
- `FeatureProvider`
- `Client`
- `EvaluationContext`
- `ImmutableContext`
- `Value`
- `Structure`

Do not expose these types in the Core public API.

## 7.1 Domain isolation

OpenFeature Java has a process-wide API singleton.

Use a unique domain per library runtime instance.

Requirements:
- No replacement of the default provider.
- No global shutdown.
- No closing resources owned by another runtime.
- No shared mutable user context.
- Idempotent shutdown.
- Tests with multiple simultaneous runtime instances.

## 7.2 Context precedence

Respect OpenFeature context precedence:

1. Global context.
2. Client context.
3. Invocation context.

The invocation context must take precedence over duplicated attributes.

Do not use `ThreadLocal` as the default context strategy.

# 8. Provider adapters

## 8.1 GrowthBook

Use the officially maintained GrowthBook SDK where possible.

The GrowthBook integration must implement the OpenFeature Java `FeatureProvider` contract or use a verified compatible adapter.

Mandatory feasibility POC:
- Verify SDK compatibility.
- Verify context isolation per invocation.
- Verify concurrent evaluations.
- Verify Boolean, String, Number and Object values.
- Verify initialization.
- Verify refresh.
- Verify shutdown.
- Verify Maven Central distribution.

The new official GrowthBook Kotlin OpenFeature provider uses OpenFeature Kotlin, not OpenFeature Java.

Do not silently substitute it.

The old Java provider must undergo a maintenance and compatibility audit before being accepted.

Never implement user evaluation through a shared mutable sequence such as:

```kotlin
growthBook.setAttributes(userAttributes)
growthBook.feature("flag")
```

unless the SDK explicitly guarantees isolation under concurrent evaluation.

If GrowthBook cannot satisfy safe per-invocation evaluation through OpenFeature Java, stop and present alternatives.

## 8.2 PostHog

Use the official OpenFeature Java provider:

```kotlin
implementation(
    "com.posthog:posthog-server-openfeature:<verified-version>"
)
```

The PostHog adapter must:
- Map targeting keys to distinct IDs.
- Preserve group-related reserved attributes.
- Support documented flag types.
- Manage the underlying PostHog client.
- Close the client explicitly.

Important: the official provider's shutdown does not automatically close the underlying PostHog client.

Do not expose PostHog SDK types in Core.

# 9. Lifecycle and composition

Introduce an explicit runtime abstraction.

```kotlin
interface FeatureToggleRuntime : AutoCloseable {

    val featureToggle: FeatureToggle

    fun initialize()

    override fun close()
}
```

Lifecycle:

```text
CREATED
   |
   v
INITIALIZING
   |
   v
READY
   |
   v
CLOSING
   |
   v
CLOSED
```

Initialization must be explicit and deterministic.

Use a composition factory to assemble:
- Provider configuration.
- Provider adapter.
- OpenFeature runtime.
- Evaluation service.

Do not make Core responsible for discovering vendor classes.

Prefer explicit factory registration over reflection or classpath scanning.

A consumer must configure exactly one provider per runtime instance.

Multiple runtime instances in the same JVM may use different providers if their OpenFeature domains and resources are isolated.

# 10. Error handling

Separate domain errors from infrastructure errors.

Suggested hierarchy:

```kotlin
open class FeatureToggleException(
    message: String,
    cause: Throwable? = null
) : RuntimeException(message, cause)

class InvalidFeatureKeyException(
    message: String
) : FeatureToggleException(message)

class FeatureToggleInitializationException(
    message: String,
    cause: Throwable? = null
) : FeatureToggleException(message, cause)

class FeatureProviderException(
    message: String,
    cause: Throwable? = null
) : FeatureToggleException(message, cause)
```

Rules:
- Invalid user input must be rejected.
- Configuration failures must fail fast by default.
- Provider failures must respect evaluation defaults.
- Do not catch every exception indiscriminately.
- Preserve technical error causes.
- Do not expose vendor exception classes in the Core API.

The caller-provided default value is authoritative for failed evaluations.

# 11. Spring integration

## 11.1 Spring Framework

The `spring` module adapts the application runtime to Spring lifecycle management.

Responsibilities:
- Bean configuration.
- Dependency injection.
- Runtime initialization.
- Destruction callbacks.
- Explicit configuration.

Do not put Spring annotations in Core.

The `FeatureToggle` instance should be a singleton per application context by default.

Allow users to provide their own implementation.

## 11.2 Spring Boot

Support Spring Boot 3 and 4 through separate modules:

```text
spring-boot-3-autoconfigure
spring-boot-3-starter

spring-boot-4-autoconfigure
spring-boot-4-starter
```

Use:
- `@ConfigurationProperties`.
- Conditional auto-configuration.
- `@ConditionalOnMissingBean`.
- Official `AutoConfiguration.imports` registration.
- Spring-managed runtime shutdown.

The starter must not automatically include both provider SDKs.

# 12. Configuration

Common configuration:

```yaml
switchkit:
  enabled: true
  provider: growthbook
  domain: billing-service

  initialization:
    fail-fast: true
    timeout: 10s

  context:
    attributes:
      environment: production
      application: billing-service

  growthbook:
    client-key: ${GROWTHBOOK_CLIENT_KEY}
    api-host: https://cdn.growthbook.io

  posthog:
    project-api-key: ${POSTHOG_PROJECT_API_KEY}
    host: https://eu.i.posthog.com
```

Provider configuration must remain outside Core.

Only the selected provider must be initialized.

Never log secrets or full user contexts.

# 13. Gradle and dependency management

Use:
- Gradle Kotlin DSL.
- Version Catalog.
- Java Toolchain 21.
- Kotlin JVM Toolchain 21.
- Maven Central.
- JUnit 5.
- MockK or equivalent.
- Spring Boot test dependencies only in relevant modules.
- Maven Publish.
- GPG signing.
- Central Publisher Portal publication.

## 13.1 settings.gradle.kts

```kotlin
rootProject.name = "project-name"

include(
    ":core",
    ":openfeature",
    ":provider-growthbook",
    ":provider-posthog",
    ":spring",
    ":spring-boot-3-autoconfigure",
    ":spring-boot-3-starter",
    ":spring-boot-4-autoconfigure",
    ":spring-boot-4-starter",
    ":samples:kotlin-standalone",
    ":samples:spring-framework",
    ":samples:spring-boot"
)
```

## 13.2 Core build.gradle.kts

```kotlin
plugins {
    alias(libs.plugins.kotlin.jvm)
    `java-library`
}

dependencies {
    testImplementation(kotlin("test"))
    testImplementation(libs.junit.jupiter)
}

kotlin {
    jvmToolchain(21)
}

tasks.test {
    useJUnitPlatform()
}
```

Core must not have a production dependency on OpenFeature.

## 13.3 OpenFeature build.gradle.kts

```kotlin
plugins {
    alias(libs.plugins.kotlin.jvm)
    `java-library`
}

dependencies {
    api(project(":core"))
    implementation(libs.openfeature.sdk)

    testImplementation(kotlin("test"))
    testImplementation(libs.junit.jupiter)
}

kotlin {
    jvmToolchain(21)
}
```

## 13.4 Provider modules

Each provider module must depend on Core and the relevant OpenFeature/provider SDK artifacts.

Use implementation dependencies unless a type is intentionally exposed in its public API.

All dependency versions must be pinned in:

```text
gradle/libs.versions.toml
```

Never use dynamic versions.

Do not add JitPack to the default repository configuration.

# 14. Testing strategy

## 14.1 Domain tests

Test:
- FeatureKey validation.
- FeatureContext behavior.
- Nested attributes.
- Immutable context handling.
- FeatureValue conversion.
- Unsupported attribute types.
- Default values.

These tests must not load OpenFeature or vendor SDKs.

## 14.2 Application tests

Test:
- Evaluation delegation.
- Default value propagation.
- Invocation context.
- Error mapping.
- Runtime lifecycle.

Use test doubles for ports.

## 14.3 Adapter tests

OpenFeature:
- Context mapping.
- Value mapping.
- Domain isolation.
- Provider registration.
- Concurrent evaluations.
- Shutdown.

GrowthBook:
- Initial loading.
- Boolean and multivariate flags.
- Context isolation.
- Concurrent evaluations.
- Refresh.
- Shutdown.

PostHog:
- Boolean and multivariate flags.
- Numeric and object payloads.
- Distinct ID mapping.
- Group mapping.
- Shutdown.

## 14.4 Shared provider contract

Create a reusable provider contract test suite.

Run identical behavioral tests against both providers.

Vendor-specific deviations must be documented rather than hidden.

## 14.5 Spring tests

Test Spring Framework independently.

Test Boot 3 and Boot 4 independently.

Cover:
- Auto-configuration.
- Conditional activation.
- Bean replacement.
- Missing provider dependency.
- Invalid configuration.
- Runtime initialization.
- Shutdown.
- Multiple application contexts.

## 14.6 Concurrency tests

Mandatory:
- Multiple users evaluated concurrently.
- Different targeting keys.
- Different attributes.
- No context leakage.
- Multiple runtime instances.
- Multiple OpenFeature domains.
- Closing one instance does not affect another.

# 15. DDD and architecture quality rules

Codex must enforce the following rules.

## Domain

- No framework dependencies.
- No vendor SDK dependencies.
- No OpenFeature SDK dependencies.
- No HTTP or persistence dependencies.
- Immutable models wherever practical.
- Explicit validation.
- No artificial entities or repositories.

## Application

- Depends on domain and ports.
- Coordinates evaluation.
- Does not know vendor implementations.
- Uses constructor injection.
- Does not perform infrastructure operations directly.

## Infrastructure

- Implements ports and adapters.
- Handles SDK initialization.
- Handles external communication.
- Maps external models to internal models.
- Manages external resources.

## Framework

- Spring is an outer integration layer.
- No Spring annotations in domain or application code.
- Lifecycle managed by Spring only at the integration boundary.

## General

- Avoid generic abstractions without a real use case.
- Avoid excessive interfaces.
- Avoid unnecessary inheritance.
- Avoid service locator patterns in domain/application code.
- Avoid static mutable state.
- Avoid global OpenFeature shutdown.
- Avoid circular dependencies.

# 16. Architecture verification

Introduce automated architecture checks where practical.

Recommended tools:
- ArchUnit for JVM dependency rules.
- Gradle dependency analysis.
- Dependency vulnerability scanning.
- Kotlin static analysis.

Examples of mandatory rules:
- Core cannot depend on Spring.
- Core cannot depend on OpenFeature.
- Core cannot depend on vendor SDKs.
- GrowthBook cannot depend on PostHog.
- PostHog cannot depend on GrowthBook.
- Spring cannot be referenced from provider implementations.
- Public Core API cannot expose infrastructure types.

Architecture checks must run in CI.

# 17. Documentation

The documentation must explain:
- Architecture and dependency direction.
- Domain model.
- Ports and adapters.
- Provider integration.
- OpenFeature usage.
- Context precedence.
- Lifecycle.
- Spring integration.
- Spring Boot 3/4 compatibility.
- Configuration.
- Provider-specific limitations.
- Security and data transmission.
- Installation and Maven Central coordinates.

Include standalone Kotlin, Spring Framework, Spring Boot 3 and Spring Boot 4 examples.

# 18. Implementation phases

## Phase 0 — Feasibility POC

Mandatory before Core implementation.

Verify:
- PostHog OpenFeature Java compatibility.
- GrowthBook SDK compatibility with OpenFeature Java.
- Per-invocation context.
- Concurrent evaluation safety.
- Supported value types.
- Refresh behavior.
- Lifecycle.
- Java 21 compatibility.
- Maven Central availability.

Stop if GrowthBook cannot safely support isolated concurrent evaluations.

## Phase 1 — Domain and Core

Implement:
- Domain value objects.
- FeatureContext.
- FeatureValue.
- FeatureToggle API.
- Ports.
- Application service.
- Domain and application tests.

Core must compile without OpenFeature, Spring or vendor SDKs.

## Phase 2 — OpenFeature adapter

Implement:
- OpenFeature evaluation adapter.
- Context mapper.
- Value mapper.
- Domain management.
- Runtime lifecycle.
- OpenFeature tests.

## Phase 3 — Providers

Implement:
- GrowthBook adapter.
- PostHog adapter.
- Provider contract tests.
- Provider lifecycle.

## Phase 4 — Spring

Implement:
- Spring Framework integration.
- Boot 3 auto-configuration and starter.
- Boot 4 auto-configuration and starter.

## Phase 5 — Quality

Implement:
- Architecture tests.
- Concurrency tests.
- Samples.
- Documentation.
- Dependency and security review.

## Phase 6 — Publication

Implement:
- Maven Central publishing.
- GPG signing.
- GitHub Actions.
- Semantic versioning.
- Release verification.

# 19. Mandatory Codex workflow

Work incrementally.

For each phase:

1. Inspect the repository.
2. Read the current specification.
3. Present an implementation plan.
4. Identify impacted modules.
5. Implement only the approved phase.
6. Run Gradle compilation and tests.
7. Run architecture checks.
8. Update documentation.
9. Report decisions, deviations and blockers.
10. Wait for validation before continuing.

Never:
- Implement the entire project in one operation.
- Invent vendor SDK APIs.
- Hide compatibility problems.
- Weaken tests to make the build pass.
- Introduce dependencies into Core for convenience.
- Bypass the GrowthBook feasibility gate.
- Introduce JitPack without approval.
- Change the public API without documenting the decision.

# 20. Definition of Done — V1

The library is ready when:

- Core is independent of all frameworks and SDKs.
- The application layer uses explicit ports.
- OpenFeature is isolated in its adapter module.
- GrowthBook and PostHog are isolated infrastructure adapters.
- Both providers pass the shared contract tests.
- Context isolation is verified under concurrency.
- Standalone Kotlin usage works.
- Spring Framework 6/7 integration works.
- Spring Boot 3/4 integrations work.
- SDK resources are closed correctly.
- Architecture checks pass.
- Documentation is complete.
- Artifacts are available on Maven Central.

**End of specification.**
