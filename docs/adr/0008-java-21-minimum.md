# ADR 0008 - Java 21 is the minimum runtime

- Status: **Accepted** (maintainer decision, issue #76)

## Context
Every library module is compiled with toolchain 21 and `jvmTarget` 21 (`build-logic`). Spring Boot 3 supports Java 17, so
Boot 3 applications still on JDK 17 would fail with `UnsupportedClassVersionError`. A Java 17 build was considered during the
pre-1.0 audit.

## Decision
Tally requires **Java 21 or newer** at runtime, for all modules including the Boot 3 integration. No Java 17 bytecode is
produced. Spring Boot 3 applications must run on JDK 21.

## Consequences
- One toolchain and one bytecode level: no multi-release or dual-target build, no 17-only test matrix.
- Some Boot 3 users must upgrade their JVM before adopting Tally; this is stated in the README, the usage and Spring guides.
- Reconsider only if there is real demand for Java 17 (a `release = 17` build of `core`, `openfeature`, the providers and
  `spring` would be the first step, since none of them needs Java 21 APIs today). Lowering the target later is
  backwards compatible; raising it is not.
