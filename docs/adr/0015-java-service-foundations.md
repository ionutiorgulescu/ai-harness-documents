# 0015. Java service: a framework-free core, Spring MVC on virtual threads, a limited database role

- **Status:** Accepted
- **Date:** 2026-12-14

## Context

The Java service ([0002](0002-stack-and-service-split.md)) will hold the case types, the rule
engine and the agent harness, and around them HTTP, Postgres, S3, SQS, Keycloak and email. Most
of its time is spent waiting on the model gateway, S3, the queue and the database. It holds
personal data, so its own access to the database should be as small as possible.

## Options considered

Module layout:

1. **`core` + `app`.** `core` is plain Java (no framework) for the harness and rules; `app` is
   Spring Boot around it. Good: the rules are unit-tested without Spring and survive framework
   upgrades. Bad: a boundary to respect and guard.
2. **One module, split by packages.** Good: faster to start. Bad: "the engine has no framework" is
   only a convention.
3. **`core` + `app` + a separate worker app.** Good: the worker deploys apart from the API. Bad:
   more setup before it's needed.

Runtime model:

1. **Spring MVC on virtual threads.** Plain blocking code; each request runs on a cheap virtual
   thread, so many concurrent waits still scale.
2. **Spring WebFlux.** Same throughput; every call returns `Mono`/`Flux` (like RxJS everywhere in
   NestJS), harder to read, debug and test.

## Decision

- **`core` + `app`** (option 1). Two guards keep `core` framework-free: a Gradle rule fails the
  build if any `org.springframework` library would reach `core`, even transitively, and an
  ArchUnit test checks that `core`'s classes use only the JDK, JSpecify and `core` itself.
- **Spring Boot 4.2, Spring MVC on virtual threads** (option 1).
- **Strict build**, as in `ai-harness-lab`: Gradle 9 (Kotlin DSL) with a convention plugin and one
  version catalog; compiler warnings fail the build; Error Prone; NullAway with JSpecify
  (non-null by default); Spotless with palantir-java-format; ArchUnit house rules (constructor
  injection, validated record configuration, no `System.out`).
- **Two database roles.** Flyway runs migrations as the schema owner; the app connects as
  `documents_app`, which may only read and write rows. Migrations grant it access to every
  table they create.
- **Health** at `/actuator/health` (with liveness and readiness), including the database; every
  other Actuator endpoint is closed.
- **Image:** multi-stage build, base images pinned by digest, a layered jar, a non-root user, a
  health check.

## Why

- `core` + `app`: the harness and rules can be unit-tested without Spring, and the separation is
  enforced by the build rather than by discipline; it also makes the architecture easy to show.
- MVC on virtual threads: plain blocking code that still scales, easier to read, test and debug.
- Two roles: if the app is compromised (e.g. SQL injection), it can't drop or alter tables, and it
  can't reach Keycloak's database ([0014](0014-keycloak-storage.md)).

## Trade-offs accepted

- Strict checks slow the first draft of new code: findings must be fixed before it compiles.
- Two database credentials to manage instead of one.
- The worker runs inside the API process until there is a reason to split it.

## Consequences

- Tests start a real Postgres (Testcontainers) with the **same setup scripts** as Docker Compose,
  so role and privilege tests check the real setup. They found one bug while building this step:
  a setup script without execute permission (see the Compose health check).
- The Postgres health check in Compose also checks that the app role exists, because a failed
  setup script still leaves Postgres running and looking healthy.

## Revisit when

The worker needs to scale apart from the API, or a library is truly needed in `core`.
